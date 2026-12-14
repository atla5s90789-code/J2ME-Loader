// J2ME engine: a small CLDC bytecode VM whose entire mutable state lives in one
// arena plus a few POD tables, so a snapshot is a memory copy (save state / rewind).
#pragma once
#include <cstdint>
#include <cstring>
#include <functional>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

namespace jvm {

typedef uint8_t u1;
typedef uint16_t u2;
typedef uint32_t u4;
typedef int32_t i4;
typedef int64_t i8;
typedef uint64_t u8;
typedef u4 Ref;  // byte offset into the arena; 0 == null

// ---- access flags / constant pool tags -------------------------------------------------
enum {
	ACC_PUBLIC = 1, ACC_PRIVATE = 2, ACC_PROTECTED = 4, ACC_STATIC = 8, ACC_FINAL = 0x10,
	ACC_SYNCHRONIZED = 0x20, ACC_NATIVE = 0x100, ACC_INTERFACE = 0x200, ACC_ABSTRACT = 0x400
};
enum {
	CP_UTF8 = 1, CP_INT = 3, CP_FLOAT = 4, CP_LONG = 5, CP_DOUBLE = 6, CP_CLASS = 7, CP_STRING = 8,
	CP_FIELD = 9, CP_METHOD = 10, CP_IMETHOD = 11, CP_NAMETYPE = 12
};

// array element kinds == JVM newarray atype; 12 = reference array
enum { AT_BOOL = 4, AT_CHAR = 5, AT_FLOAT = 6, AT_DOUBLE = 7, AT_BYTE = 8, AT_SHORT = 9, AT_INT = 10, AT_LONG = 11, AT_REF = 12 };
inline int atypeSize(int k) {
	switch (k) {
		case AT_BOOL: case AT_BYTE: return 1;
		case AT_CHAR: case AT_SHORT: return 2;
		case AT_LONG: case AT_DOUBLE: return 8;
		default: return 4;
	}
}

// ---- heap block header (8 bytes) ---------------------------------------------------------
struct ObjHdr {
	u2 cls;     // class id (array class id for arrays)
	u1 flags;   // bit0 = mark
	u1 kind;    // 0 = object, AT_* = array, 0xFF = free block
	u4 size;    // total block size in bytes (multiple of 8)
};
static const u1 KIND_FREE = 0xFF;
static const u4 ARR_LEN_OFF = 8;    // u4 length
static const u4 ARR_DATA_OFF = 16;  // element data (8-aligned)
static const u4 OBJ_FIELD_OFF = 8;

// ---- host-side (immutable after load) class model ------------------------------------------
struct Class;
struct VM;
struct Thread;
typedef void (*NativeFn)(VM&, Thread&, u4* a);

struct ExcEntry { u2 start, end, handler, catchCp; };

struct Method {
	Class* cls = nullptr;
	u4 id = 0;
	std::string name, desc;
	u2 access = 0;
	u2 maxStack = 0, maxLocals = 0;
	std::vector<u1> code;
	std::vector<ExcEntry> exc;
	u2 argSlots = 0;   // including 'this'
	u1 retSlots = 0;   // 0,1,2
	u4 sigId = 0;
	NativeFn native = nullptr;
	bool isStatic() const { return access & ACC_STATIC; }
};

struct Field {
	std::string name, desc;
	u2 access = 0;
	u4 slot = 0;       // instance slot index or static word index
	bool isRef = false, isWide = false;
	u2 constIdx = 0;   // ConstantValue
};

struct CpEntry {
	u1 tag = 0;
	u2 a = 0, b = 0;
	u4 w0 = 0, w1 = 0;
	std::string str;
	// resolution cache
	Class* rcls = nullptr;
	Method* rmeth = nullptr;
	Field* rfield = nullptr;
	Class* fieldOwner = nullptr;
	Ref internRef = 0;
	u4 icClass = 0xFFFFFFFF;  // inline cache
	Method* icMeth = nullptr;
};

struct Class {
	u2 id = 0;
	std::string name;
	u2 access = 0;
	Class* super = nullptr;
	std::vector<Class*> interfaces;
	std::vector<CpEntry> cp;
	std::vector<Field> fields;
	std::vector<Method*> methods;
	std::vector<u4> refSlots;  // instance slots that hold references (incl. super)
	u4 instSlots = 0;
	u4 staticBase = 0, staticCount = 0;
	bool isArray = false;
	u1 elemKind = 0;           // for arrays
	Class* elemClass = nullptr;
	bool isLibrary = false;
	std::unordered_map<u4, Method*> vcache;
	std::unordered_set<u2> ancestors;  // incl. self
	bool isInterface() const { return access & ACC_INTERFACE; }
};

// ---- green threads (POD, snapshotted) -----------------------------------------------------
enum ThreadState : u1 { TS_FREE = 0, TS_NEW, TS_RUNNABLE, TS_SLEEPING, TS_BLOCKED, TS_WAITING, TS_DEAD };

struct Frame {
	u4 method;
	u4 pc;
	u4 base;     // index of local 0 in thread stack
	u4 opBase;   // index of operand stack bottom
	Ref syncRef; // monitor held by synchronized method
};

static const int MAX_FRAMES = 384;
static const int STACK_SLOTS = 16384;
static const int MAX_THREADS = 24;

struct Thread {
	u1 state;
	u1 interrupted;
	u1 reacq;       // after wait(): must re-acquire monitor on waitObj
	u1 retry;       // native asks the interpreter to re-execute the invoke (after pushing <clinit>)
	u2 id;
	u4 wake;        // virtual ms
	Ref obj;        // java.lang.Thread
	Ref waitObj;    // blocked-on / waiting-on monitor object
	Ref exc;        // pending exception
	u4 nframes;
	u4 sp;          // operand stack top (index into stack)
	u4 waitCount;   // monitor recursion count to restore after wait()
	Frame frames[MAX_FRAMES];
	u4 stack[STACK_SLOTS];
};

struct Monitor { Ref obj; u2 owner; u2 count; };
static const Ref MON_TOMB = 0xFFFFFFFFu;
static const int MAX_MONITORS = 2048;

struct Glyph { int w = 0, h = 0, bx = 0, by = 0, adv = 0; std::vector<u1> a; };  // 8-bit alpha, by = baseline offset from top

struct HostCallbacks {
	std::function<bool(u2 ch, int px, bool bold, Glyph& g)> glyph;
	std::function<bool(int* ev)> pollEvent;                       // ev[3] = type,a,b
	std::function<void(const u4* argb, int w, int h)> onFlush;
	std::function<int(int which)> screenProp;                     // 0 width, 1 height
	std::function<bool(const std::string& name, std::vector<u1>& out)> rmsLoad;
	std::function<void(const std::string& name, const std::vector<u1>& data)> rmsSave;
	std::function<void(const std::string& name)> rmsDelete;
	std::function<std::vector<std::string>()> rmsList;
	std::function<int(const std::vector<u1>& data, const std::string& type)> audioOpen;
	std::function<void(int h, int loops)> audioPlay;
	std::function<void(int h)> audioStop, audioClose;
	std::function<void(int h, int level)> audioVolume;
	std::function<bool(int h)> audioPlaying;
	std::function<bool(const u1* d, int n, int& w, int& h, std::vector<u4>& argb)> decodeImage;  // non-PNG fallback
	std::function<void(int level, const std::string&)> log;
	std::function<bool(const std::string& name, std::vector<u1>& out, bool& isLib)> loadClassBytes;
	std::function<bool(const std::string& path, std::vector<u1>& out)> loadResource;
	std::function<std::string(const std::string& key, bool& found)> getProperty;
	std::function<bool(const std::string& enc, const u1* d, int n, std::vector<u2>& out)> decode;
	std::function<bool(const std::string& enc, const u2* c, int n, std::vector<u1>& out)> encode;
	std::function<void(int code)> onExit;
	std::function<bool(const std::string& title, const std::string& init, int max, int cons, std::string& out)> prompt;
};

// Text dump / translation: every string the game draws is captured (after the game decoded or decompressed it) and may be
// replaced by a user translation. Lives outside the arena; guarded by a mutex because the UI thread reads/writes it.
struct TextHook {
	std::mutex mu;
	std::unordered_map<std::u16string, std::u16string> map;
	std::unordered_set<std::u16string> seen;
	std::unordered_map<std::u16string, int> skeletons;   // digit-normalised text -> how many variants were captured
	std::vector<std::u16string> log;
	size_t taken = 0;
	bool capture = false, apply = false;

	// cheap shape test: does this look like text meant for a person (not a resource name, class name, number...)?
	static bool looksLikeText(const char16_t* s, size_t n) {
		if (n < 2 || n > 400) return false;
		int letters = 0; bool space = false, wide = false;
		for (size_t i = 0; i < n; i++) {
			char16_t c = s[i];
			if (c >= 0x80) { letters++; wide = true; }
			else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) letters++;
			else if (c == ' ' || c == '\n') space = true;
			else if (c == '/' && !space && i == 0) return false;
		}
		if (letters < 2 && !wide) return false;
		if (!space) {
			// resource names, class names, MIME types, thread names
			size_t dot = n; for (size_t i = n; i-- > 0;) if (s[i] == '.') { dot = i; break; }
			if (dot != n && n - dot >= 3 && n - dot <= 5) { bool ext = true; for (size_t i = dot + 1; i < n; i++) if (!((s[i] >= 'a' && s[i] <= 'z') || (s[i] >= '0' && s[i] <= '9'))) ext = false; if (ext) return false; }
			for (size_t i = 0; i < n; i++) if (s[i] == '/' || s[i] == '_' || s[i] == '$' || s[i] == '=' ) return false;
			if (n > 7 && s[0] == 'T' && s[1] == 'h' && s[2] == 'r' && s[3] == 'e' && s[4] == 'a' && s[5] == 'd' && s[6] == '-') return false;
			if (n == 4 && ((s[0] == 'n' && s[1] == 'u') || (s[0] == 't' && s[1] == 'r'))) return false;   // null / true
			if (n == 5 && s[0] == 'f' && s[1] == 'a' && s[2] == 'l') return false;                         // false
		}
		return true;
	}

	// Called for every candidate string. Records new texts (when capturing) and returns true with the user's replacement
	// when there is one.
	bool process(const char16_t* s, size_t n, bool cap, std::u16string& rep) {
		if (!apply && !(cap && capture)) return false;
		if (!looksLikeText(s, n)) return false;
		std::u16string k(s, n);
		std::lock_guard<std::mutex> lk(mu);
		if (cap && capture && log.size() < 40000 && !seen.count(k)) {
			std::u16string sk = k; for (auto& c : sk) if (c >= '0' && c <= '9') c = '#';
			int& cnt = skeletons[sk];
			if (cnt < 3) { cnt++; seen.insert(k); log.push_back(k); }
		}
		if (apply) { auto it = map.find(k); if (it != map.end()) { rep = it->second; return true; } }
		return false;
	}
};

// ---- the VM -------------------------------------------------------------------------------------
struct VM {
	// arena
	u1* mem = nullptr;
	u4 memSize = 0;
	static const u4 STATIC_BYTES = 512 * 1024;
	u4 staticTop = 16;      // byte offset, grows up to STATIC_BYTES
	u4 heapStart = 0, heapTop = 0;
	std::vector<u1> startBits;       // 1 bit per 8 bytes
	static const int NBINS = 65;     // bins for sizes 16..512 step 8, then large
	u4 bins[NBINS];                  // head of free lists (block offsets, 0 = empty)
	u4 usedBytes = 0;
	u4 bytesSinceGc = 0;             // allocation volume since the last collection

	// threads/monitors
	Thread* threads = nullptr;       // MAX_THREADS
	Monitor monitors[MAX_MONITORS];
	u4 now = 0;                      // virtual ms
	u8 epochBase = 1700000000000ULL; // currentTimeMillis offset
	u2 curThread = 0;
	u4 nextThreadId = 1;
	u8 instrCount = 0;

	// classes (host side; classId order is part of the snapshot)
	std::vector<Class*> classes;     // index = class id (0 unused)
	std::unordered_map<std::string, Class*> classByName;
	std::vector<Method*> methodsById;
	std::unordered_map<std::string, u4> sigIds;
	std::vector<u1> classInit;       // per class id: 0 none, 1 running, 2 done  (snapshotted)
	std::vector<Ref> mirrors;        // per class id java.lang.Class object (snapshotted)
	std::vector<Ref> internRoots;    // interned strings (snapshotted)
	std::unordered_map<std::string, Ref> internMap;
	std::unordered_map<std::string, NativeFn> natives;
	HostCallbacks host;
	TextHook text;

	// well-known classes / slots
	Class *cObject = nullptr, *cString = nullptr, *cClass = nullptr, *cThread = nullptr, *cThrowable = nullptr;
	u4 strValueSlot = 0, strCountSlot = 1, thrMsgSlot = 0, thrTraceSlot = 0, thrTidSlot = 0, thrTargetSlot = 1, clsIdSlot = 0;

	bool oomFlag = false;
	bool yieldNow = false;
	bool exitRequested = false;
	int rmsGen = 0;   // bumped on every snapshot restore (host side, not in the arena)
	u4 frames = 0;                   // number of frames flushed to the screen
	std::vector<Ref> pins;           // temporary GC roots held by native code

	VM();
	~VM();
	bool init(u4 arenaBytes);

	// logging
	void log(int level, const char* fmt, ...);
	void logThrown(Thread& t, Ref e);

	// classes
	Class* findClass(const std::string& name);       // loads on demand, null if missing
	Class* arrayClassOf(const std::string& name);
	Class* arrayClassFor(Class* elem, int kind);
	Method* findMethod(Class* c, const std::string& name, const std::string& desc);
	Method* findMethodSig(Class* c, u4 sigId);
	u4 sigId(const std::string& name, const std::string& desc);
	bool isSubclass(Class* c, Class* target) const { return c == target || c->ancestors.count(target->id); }
	void registerNative(const std::string& key, NativeFn fn);
	Class* defineClass(const std::vector<u1>& data, bool isLib);
	void linkClass(Class* c);

	// heap
	Ref allocObject(Class* c);
	Ref allocArray(Class* arrCls, i4 len);
	Ref allocRaw(u4 payloadBytes, u2 cls, u1 kind);
	void gc();
	bool isObj(u4 v) const;
	ObjHdr* hdr(Ref r) { return (ObjHdr*)(mem + r); }
	u4* fieldPtr(Ref r, u4 slot) { return (u4*)(mem + r + OBJ_FIELD_OFF + slot * 4); }
	i4 arrLen(Ref r) { return *(i4*)(mem + r + ARR_LEN_OFF); }
	u1* arrData(Ref r) { return mem + r + ARR_DATA_OFF; }
	u4* staticPtr(u4 idx) { return (u4*)(mem + 16 + idx * 4); }

	// strings
	Ref newString(const std::string& utf8);
	Ref newStringUtf16(const u2* chars, int n);
	Ref intern(const std::string& utf8);
	std::string stringToUtf8(Ref s);
	Ref mirrorOf(Class* c);

	// exceptions
	void throwNew(Thread& t, const char* cls, const char* msg = nullptr);
	std::string traceOf(Thread& t, bool skipInit);

	// threads / scheduling
	Thread* spawn(Ref threadObj, Method* m, const u4* args, int nargs);
	Thread* threadByObj(Ref obj);
	void run(u4 maxInstr);          // run scheduler for up to maxInstr bytecodes
	bool hasRunnable() const;
	bool nextWake(u4& t) const;     // earliest sleeper wake time
	void tickTimers();
	bool execute(Thread& t, u4 budget);
	bool pushFrame(Thread& t, Method* m, u4 argBase);
	bool initClass(Thread& t, Class* c);   // returns true if already initialized; else pushed <clinit>
	Ref handoffObj = 0; u4 handoffTid = 0;
	bool monitorEnter(Thread& t, Ref obj);
	bool assignable(Class* from, Class* to);
	Class* resolveClass(Class* c, u2 idx);
	void monitorExit(Thread& t, Ref obj);
	Monitor* findMonitor(Ref obj, bool create);

	// snapshot
	void captureRaw(std::vector<u1>& out);       // uncompressed snapshot (used by rewind)
	bool restoreRaw(const std::vector<u1>& in);
	void saveState(std::vector<u1>& out);
	bool loadState(const std::vector<u1>& in);
	u4 stateHash();
};



void registerCoreNatives(VM& vm);
void registerArmNatives(VM& vm);
void registerMidpNatives(VM& vm);
bool decodePng(const u1* d, size_t n, int& w, int& h, std::vector<u4>& argb);

}  // namespace jvm

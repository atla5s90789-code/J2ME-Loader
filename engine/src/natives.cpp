#include "vm.h"
#include <cmath>
#include <cstdio>
#include <cstdlib>

namespace jvm {

#define NAT(key, ...) vm.registerNative(key, [](VM& vm, Thread& t, u4* a) { (void)vm; (void)t; (void)a; __VA_ARGS__ });
static inline float u2f(u4 v) { float f; memcpy(&f, &v, 4); return f; }
static inline u4 f2u(float f) { u4 v; memcpy(&v, &f, 4); return v; }
static inline double d2(u4* a) { u8 v = (u8)a[0] | ((u8)a[1] << 32); double d; memcpy(&d, &v, 8); return d; }
static inline void setD(u4* a, double d) { u8 v; memcpy(&v, &d, 8); a[0] = (u4)v; a[1] = (u4)(v >> 32); }
static inline i8 l2(u4* a) { return (i8)((u8)a[0] | ((u8)a[1] << 32)); }
static inline void setL(u4* a, i8 l) { a[0] = (u4)(u8)l; a[1] = (u4)((u8)l >> 32); }

static Class* classOfMirror(VM& vm, Ref m) { return vm.classes[*vm.fieldPtr(m, vm.clsIdSlot)]; }

static std::string fmtDouble(double d) {
	if (d != d) return "NaN";
	if (std::isinf(d)) return d > 0 ? "Infinity" : "-Infinity";
	if (d == 0) return std::signbit(d) ? "-0.0" : "0.0";
	char buf[40]; int prec = 1;
	for (; prec <= 17; prec++) { snprintf(buf, sizeof buf, "%.*e", prec - 1, d); if (strtod(buf, nullptr) == d) break; }
	// buf = d.ddde[+-]XX
	std::string s(buf); bool neg = s[0] == '-'; if (neg) s = s.substr(1);
	size_t e = s.find('e'); int ex = atoi(s.c_str() + e + 1);
	std::string digits; for (size_t i = 0; i < e; i++) if (s[i] != '.') digits += s[i];
	while (digits.size() > 1 && digits.back() == '0') digits.pop_back();
	std::string r;
	double ad = fabs(d);
	if (ad >= 1e-3 && ad < 1e7) {
		if (ex >= 0) {
			std::string ip = digits.substr(0, std::min<size_t>(digits.size(), ex + 1));
			while ((int)ip.size() < ex + 1) ip += '0';
			std::string fp = digits.size() > (size_t)ex + 1 ? digits.substr(ex + 1) : "0";
			r = ip + "." + fp;
		} else r = "0." + std::string(-ex - 1, '0') + digits;
	} else {
		r = digits.substr(0, 1) + "." + (digits.size() > 1 ? digits.substr(1) : "0") + "E" + std::to_string(ex);
	}
	return neg ? "-" + r : r;
}

static void defaultDecode(const std::string& enc, const u1* d, int n, std::vector<u2>& out) {
	std::string e; for (char c : enc) e += (char)tolower(c);
	if (e.empty() || e == "utf-8" || e == "utf8") {
		for (int i = 0; i < n;) {
			u1 c = d[i++];
			if (c < 0x80) out.push_back(c);
			else if ((c >> 5) == 6 && i < n) out.push_back(((c & 0x1f) << 6) | (d[i++] & 0x3f));
			else if ((c >> 4) == 14 && i + 1 < n) { out.push_back(((c & 0xf) << 12) | ((d[i] & 0x3f) << 6) | (d[i + 1] & 0x3f)); i += 2; }
			else out.push_back(0xFFFD);
		}
	} else for (int i = 0; i < n; i++) out.push_back(d[i]);
}

static void wakeWaiters(VM& vm, Ref obj, bool all) {
	for (int i = 1; i < MAX_THREADS; i++) {
		Thread& w = vm.threads[i];
		if (w.state == TS_WAITING && w.waitObj == obj) { w.state = TS_BLOCKED; w.reacq = 1; w.wake = 0; if (!all) return; }
	}
}

void registerCoreNatives(VM& vm) {
	// ---- Object
	NAT("java/lang/Object.getClass()Ljava/lang/Class;", { a[0] = vm.mirrorOf(vm.classes[vm.hdr(a[0])->cls]); })
	NAT("java/lang/Object.clone()Ljava/lang/Object;", {
		Ref o = a[0]; Class* c = vm.classes[vm.hdr(o)->cls];
		if (!c->isArray) { vm.throwNew(t, "java/lang/CloneNotSupportedException"); return; }
		i4 n = vm.arrLen(o); Ref r = vm.allocArray(c, n);
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		memcpy(vm.arrData(r), vm.arrData(o), (size_t)n * atypeSize(c->elemKind));
		a[0] = r; })
	NAT("java/lang/Object.hashCode()I", { a[0] = (a[0] >> 3) * 2654435761u >> 1; })
	NAT("java/lang/Object.notify()V", {
		Monitor* m = vm.findMonitor(a[0], false);
		if (!m || m->owner != t.id) { vm.throwNew(t, "java/lang/IllegalMonitorStateException", "current thread not owner"); return; }
		wakeWaiters(vm, a[0], false); })
	NAT("java/lang/Object.notifyAll()V", {
		Monitor* m = vm.findMonitor(a[0], false);
		if (!m || m->owner != t.id) { vm.throwNew(t, "java/lang/IllegalMonitorStateException", "current thread not owner"); return; }
		wakeWaiters(vm, a[0], true); })
	NAT("java/lang/Object.wait(J)V", {
		Ref o = a[0]; i8 ms = l2(a + 1);
		Monitor* m = vm.findMonitor(o, false);
		if (!m || m->owner != t.id) { vm.throwNew(t, "java/lang/IllegalMonitorStateException", "current thread not owner"); return; }
		if (ms < 0) { vm.throwNew(t, "java/lang/IllegalArgumentException", "timeout value is negative"); return; }
		if (t.interrupted) { t.interrupted = 0; vm.throwNew(t, "java/lang/InterruptedException"); return; }
		t.waitCount = m->count; m->owner = 0; m->count = 0; m->obj = MON_TOMB;
		t.state = TS_WAITING; t.waitObj = o;
		t.wake = ms > 0 ? (vm.now + (u4)ms) | 1 : 0; })
	// ---- Class
	NAT("java/lang/Class.getName()Ljava/lang/String;", {
		std::string n = classOfMirror(vm, a[0])->name; for (char& c : n) if (c == '/') c = '.';
		a[0] = vm.newString(n); })
	NAT("java/lang/Class.forName(Ljava/lang/String;)Ljava/lang/Class;", {
		if (!a[0]) { vm.throwNew(t, "java/lang/NullPointerException"); return; }
		std::string n = vm.stringToUtf8(a[0]); for (char& c : n) if (c == '.') c = '/';
		Class* c = vm.findClass(n);
		if (!c) { vm.throwNew(t, "java/lang/ClassNotFoundException", n.c_str()); return; }
		a[0] = vm.mirrorOf(c); })
	NAT("java/lang/Class.newInstance()Ljava/lang/Object;", {
		Class* c = classOfMirror(vm, a[0]);
		if (c->isInterface() || c->isArray || (c->access & ACC_ABSTRACT)) { vm.throwNew(t, "java/lang/InstantiationException", c->name.c_str()); return; }
		if (vm.classInit[c->id] == 0 && !vm.initClass(t, c)) { if (!t.exc) t.retry = 1; return; }
		Method* init = vm.findMethod(c, "<init>", "()V");
		if (!init || init->cls != c) { vm.throwNew(t, "java/lang/InstantiationException", c->name.c_str()); return; }
		Ref o = vm.allocObject(c);
		if (!o) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		u4 base = (u4)(a - t.stack);
		t.stack[base] = o; t.stack[base + 1] = o; t.sp = base + 1;
		vm.pushFrame(t, init, base + 1); })
	NAT("java/lang/Class.isInstance(Ljava/lang/Object;)Z", {
		Class* c = classOfMirror(vm, a[0]); a[0] = a[1] && vm.assignable(vm.classes[vm.hdr(a[1])->cls], c); })
	NAT("java/lang/Class.isAssignableFrom(Ljava/lang/Class;)Z", {
		a[0] = vm.assignable(classOfMirror(vm, a[1]), classOfMirror(vm, a[0])); })
	NAT("java/lang/Class.isInterface()Z", { a[0] = classOfMirror(vm, a[0])->isInterface(); })
	NAT("java/lang/Class.isArray()Z", { a[0] = classOfMirror(vm, a[0])->isArray; })
	NAT("java/lang/Class.resource(Ljava/lang/String;)[B", {
		std::vector<u1> d; std::string p = vm.stringToUtf8(a[0]);
		if (!vm.host.loadResource || !vm.host.loadResource(p, d)) { a[0] = 0; return; }
		if (vm.text.capture || vm.text.apply) {
			if (vm.text.apply && !vm.text.layoutBuilt) {   // dry run over the other tables to learn the new section sizes
				vm.text.layoutBuilt = true;
				if (vm.host.listResources) for (auto& nm : vm.host.listResources()) {
					if (nm.find('.') != std::string::npos || nm.find('/') != std::string::npos) continue;
					std::vector<u1> c;
					if (vm.host.loadResource("/" + nm, c) && c.size() >= 40 && c.size() <= 800000) vm.text.processTable(c, true);
				}
			}
			vm.text.processTable(d);
			if (getenv("TEXT_DEBUG")) fprintf(stderr, "res %s size=%zu table=%d layout=%zu\n", p.c_str(), d.size(), (int)vm.text.tableHit, vm.text.layout.size());
			if (!vm.text.tableHit) { vm.text.processIndex(d); vm.text.processRuns(d); }
		}
		Ref r = vm.allocArray(vm.arrayClassFor(nullptr, AT_BYTE), (i4)d.size());
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		memcpy(vm.arrData(r), d.data(), d.size()); a[0] = r; })
	// ---- String
	NAT("java/lang/String.intern()Ljava/lang/String;", { a[0] = vm.intern(vm.stringToUtf8(a[0])); })
	NAT("java/lang/String.decode([BIILjava/lang/String;)[C", {
		Ref b = a[0]; int off = a[1], n = a[2]; std::string enc = a[3] ? vm.stringToUtf8(a[3]) : "";
		std::vector<u2> out; const u1* d = vm.arrData(b) + off;
		if (!vm.host.decode || !vm.host.decode(enc, d, n, out)) { out.clear(); defaultDecode(enc, d, n, out); }
		Ref r = vm.allocArray(vm.arrayClassFor(nullptr, AT_CHAR), (i4)out.size());
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		if (!out.empty()) memcpy(vm.arrData(r), out.data(), out.size() * 2); a[0] = r; })
	NAT("java/lang/String.encode([CILjava/lang/String;)[B", {
		Ref c = a[0]; int n = a[1]; std::string enc = a[2] ? vm.stringToUtf8(a[2]) : "";
		std::vector<u1> out; const u2* ch = (const u2*)vm.arrData(c);
		if (!vm.host.encode || !vm.host.encode(enc, ch, n, out)) {
			out.clear();
			std::string e; for (char x : enc) e += (char)tolower(x);
			bool utf = e.empty() || e == "utf-8" || e == "utf8";
			for (int i = 0; i < n; i++) {
				u2 x = ch[i];
				if (!utf) out.push_back(x < 256 ? (u1)x : '?');
				else if (x < 0x80) out.push_back((u1)x);
				else if (x < 0x800) { out.push_back(0xc0 | (x >> 6)); out.push_back(0x80 | (x & 0x3f)); }
				else { out.push_back(0xe0 | (x >> 12)); out.push_back(0x80 | ((x >> 6) & 0x3f)); out.push_back(0x80 | (x & 0x3f)); }
			}
		}
		Ref r = vm.allocArray(vm.arrayClassFor(nullptr, AT_BYTE), (i4)out.size());
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		if (!out.empty()) memcpy(vm.arrData(r), out.data(), out.size()); a[0] = r; })
	// ---- Float / Double
	NAT("java/lang/Float.floatToIntBits(F)I", { })
	NAT("java/lang/Float.intBitsToFloat(I)F", { })
	NAT("java/lang/Double.doubleToLongBits(D)J", { double d = d2(a); if (d != d) { a[0] = 0; a[1] = 0x7ff80000; } })
	NAT("java/lang/Double.longBitsToDouble(J)D", { })
	NAT("java/lang/Double.toString(D)Ljava/lang/String;", { a[0] = vm.newString(fmtDouble(d2(a))); })
	NAT("java/lang/Double.parseDouble(Ljava/lang/String;)D", {
		if (!a[0]) { vm.throwNew(t, "java/lang/NullPointerException"); return; }
		std::string s = vm.stringToUtf8(a[0]);
		size_t b = s.find_first_not_of(" \t\r\n"), e = s.find_last_not_of(" \t\r\n");
		s = b == std::string::npos ? "" : s.substr(b, e - b + 1);
		char* end = nullptr; double d = strtod(s.c_str(), &end);
		if (s.empty() || *end) { vm.throwNew(t, "java/lang/NumberFormatException", s.c_str()); return; }
		setD(a, d); })
	// ---- Math
#define M1(n, fn) NAT("java/lang/Math." n "(D)D", { setD(a, fn(d2(a))); })
	M1("sin", sin) M1("cos", cos) M1("tan", tan) M1("sqrt", sqrt) M1("ceil", ceil) M1("floor", floor)
	M1("atan", atan) M1("asin", asin) M1("acos", acos) M1("exp", exp) M1("log", log)
	NAT("java/lang/Math.atan2(DD)D", { setD(a, atan2(d2(a), d2(a + 2))); })
	NAT("java/lang/Math.pow(DD)D", { setD(a, pow(d2(a), d2(a + 2))); })
	// ---- System
	NAT("java/lang/System.currentTimeMillis()J", { setL(a, (i8)(vm.epochBase + vm.now)); })
	NAT("java/lang/System.identityHashCode(Ljava/lang/Object;)I", { a[0] = a[0] ? (a[0] >> 3) * 2654435761u >> 1 : 0; })
	NAT("java/lang/System.getProperty(Ljava/lang/String;)Ljava/lang/String;", {
		if (!a[0]) { vm.throwNew(t, "java/lang/NullPointerException"); return; }
		bool f = false; std::string v;
		if (vm.host.getProperty) v = vm.host.getProperty(vm.stringToUtf8(a[0]), f);
		a[0] = f ? vm.newString(v) : 0; })
	NAT("java/lang/System.arraycopy(Ljava/lang/Object;ILjava/lang/Object;II)V", {
		Ref s = a[0], d = a[2]; i4 sp = a[1], dp = a[3], n = a[4];
		if (!s || !d) { vm.throwNew(t, "java/lang/NullPointerException"); return; }
		Class* sc = vm.classes[vm.hdr(s)->cls]; Class* dc = vm.classes[vm.hdr(d)->cls];
		if (!sc->isArray || !dc->isArray || sc->elemKind != dc->elemKind) { vm.throwNew(t, "java/lang/ArrayStoreException"); return; }
		if (sp < 0 || dp < 0 || n < 0 || (i8)sp + n > vm.arrLen(s) || (i8)dp + n > vm.arrLen(d)) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException"); return; }
		int es = atypeSize(sc->elemKind);
		if (sc->elemKind == AT_REF && !vm.assignable(sc->elemClass, dc->elemClass)) {
			for (i4 i = 0; i < n; i++) {
				Ref v = ((u4*)vm.arrData(s))[sp + i];
				if (v && !vm.assignable(vm.classes[vm.hdr(v)->cls], dc->elemClass)) { vm.throwNew(t, "java/lang/ArrayStoreException"); return; }
				((u4*)vm.arrData(d))[dp + i] = v;
			}
			return;
		}
		memmove(vm.arrData(d) + (size_t)dp * es, vm.arrData(s) + (size_t)sp * es, (size_t)n * es); })
	// ---- Runtime
	NAT("java/lang/Runtime.exit(I)V", { if (vm.host.onExit) vm.host.onExit((int)a[1]); for (int i = 1; i < MAX_THREADS; i++) vm.threads[i].state = TS_DEAD; })
	NAT("java/lang/Runtime.gc()V", { vm.gc(); })
	NAT("java/lang/Runtime.freeMemory()J", { setL(a, (i8)(vm.memSize - vm.usedBytes)); })
	NAT("java/lang/Runtime.totalMemory()J", { setL(a, (i8)vm.memSize); })
	// ---- Thread
	NAT("java/lang/Thread.start0()V", {
		Ref o = a[0]; Class* c = vm.classes[vm.hdr(o)->cls];
		Method* run = vm.findMethod(c, "run", "()V");
		u4 args[1] = {o};
		if (!run || !vm.spawn(o, run, args, 1)) vm.throwNew(t, "java/lang/OutOfMemoryError", "no free thread"); })
	NAT("java/lang/Thread.currentThread()Ljava/lang/Thread;", { a[0] = t.obj; })
	NAT("java/lang/Thread.sleep(J)V", {
		i8 ms = l2(a);
		if (ms < 0) { vm.throwNew(t, "java/lang/IllegalArgumentException", "timeout value is negative"); return; }
		if (t.interrupted) { t.interrupted = 0; vm.throwNew(t, "java/lang/InterruptedException"); return; }
		if (ms == 0) { vm.yieldNow = true; return; }
		t.state = TS_SLEEPING; t.wake = vm.now + (u4)ms; })
	NAT("java/lang/Thread.yield()V", { vm.yieldNow = true; })
	NAT("java/lang/Thread.isAlive()Z", { a[0] = vm.threadByObj(a[0]) != nullptr; })
	NAT("java/lang/Thread.interrupt()V", { Thread* x = vm.threadByObj(a[0]); if (x) x->interrupted = 1; })
	// ---- PrintStream
	NAT("java/io/PrintStream.log0(ILjava/lang/String;)V", { vm.log(a[0] == 2 ? 3 : 1, "[stdout] %s", vm.stringToUtf8(a[1]).c_str()); })
	registerMidpNatives(vm);
}

}  // namespace jvm

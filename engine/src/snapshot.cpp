// Whole-VM snapshots: save state, load state, rewind.
#include "vm.h"
#include <zlib.h>

namespace jvm {

namespace {
struct W {
	std::vector<u1>& o;
	void raw(const void* p, size_t n) { const u1* b = (const u1*)p; o.insert(o.end(), b, b + n); }
	template <class T> void put(T v) { raw(&v, sizeof v); }
};
struct R {
	const u1* p; const u1* e; bool bad = false;
	bool raw(void* d, size_t n) { if ((size_t)(e - p) < n) { bad = true; return false; } memcpy(d, p, n); p += n; return true; }
	template <class T> T get() { T v{}; raw(&v, sizeof v); return v; }
};
const u4 MAGIC = 0x4A325353;  // "J2SS"
const u4 VERSION = 1;
}  // namespace

void VM::captureRaw(std::vector<u1>& out) {
	out.clear();
	out.reserve(heapTop + 1024 * 1024);
	W w{out};
	w.put(MAGIC); w.put(VERSION);
	w.put(staticTop); w.put(heapTop); w.put(usedBytes); w.put(now); w.put((u4)curThread); w.put(nextThreadId);
	w.put(instrCount); w.put(epochBase);
	w.raw(bins, sizeof bins);
	w.raw(monitors, sizeof monitors);
	w.put((u4)classes.size());
	for (size_t i = 1; i < classes.size(); i++) { const std::string& n = classes[i]->name; w.put((u2)n.size()); w.raw(n.data(), n.size()); }
	w.raw(classInit.data(), classInit.size());
	w.raw(mirrors.data(), mirrors.size() * 4);
	w.put((u4)internRoots.size());
	w.raw(internRoots.data(), internRoots.size() * 4);
	for (int i = 0; i < MAX_THREADS; i++) {
		Thread& t = threads[i];
		w.raw(&t, offsetof(Thread, frames));
		if (t.state == TS_FREE || t.state == TS_DEAD) continue;
		w.raw(t.frames, t.nframes * sizeof(Frame));
		w.raw(t.stack, t.sp * 4);
	}
	w.raw(mem, staticTop);
	w.raw(mem + heapStart, heapTop - heapStart);
	u4 b0 = heapStart / 64, b1 = (heapTop + 63) / 64 + 1;
	w.raw(startBits.data() + b0, b1 - b0);
}

bool VM::restoreRaw(const std::vector<u1>& in) {
	R r{in.data(), in.data() + in.size()};
	if (r.get<u4>() != MAGIC || r.get<u4>() != VERSION) return false;
	u4 sTop = r.get<u4>(), hTop = r.get<u4>(), used = r.get<u4>(), nowv = r.get<u4>(), cur = r.get<u4>(), nextId = r.get<u4>();
	u8 instr = r.get<u8>(), epoch = r.get<u8>();
	u4 snapBins[NBINS]; r.raw(snapBins, sizeof snapBins);
	static Monitor snapMon[MAX_MONITORS]; r.raw(snapMon, sizeof snapMon);
	u4 nClasses = r.get<u4>();
	if (r.bad || hTop > memSize || sTop > STATIC_BYTES) return false;
	// make sure the same classes exist with the same ids
	for (u4 i = 1; i < nClasses; i++) {
		u2 len = r.get<u2>(); std::string n(len, 0);
		if (!r.raw(&n[0], len)) return false;
		if (i >= classes.size()) {
			if (!findClass(n)) { log(3, "snapshot: cannot load class %s", n.c_str()); return false; }
		}
		if (i >= classes.size() || classes[i]->name != n) { log(3, "snapshot: class id mismatch at %u (%s)", i, n.c_str()); return false; }
	}
	std::vector<u1> sInit(nClasses); r.raw(sInit.data(), nClasses);
	std::vector<Ref> sMir(nClasses); r.raw(sMir.data(), nClasses * 4);
	u4 nIntern = r.get<u4>();
	std::vector<Ref> sIntern(nIntern); r.raw(sIntern.data(), nIntern * 4);
	if (r.bad) return false;
	static Thread* tmpHdr = nullptr; (void)tmpHdr;
	for (int i = 0; i < MAX_THREADS; i++) {
		Thread& t = threads[i];
		if (!r.raw(&t, offsetof(Thread, frames))) return false;
		if (t.state == TS_FREE || t.state == TS_DEAD) { t.nframes = 0; t.sp = 0; continue; }
		if (!r.raw(t.frames, t.nframes * sizeof(Frame)) || !r.raw(t.stack, t.sp * 4)) return false;
	}
	// arena
	if (staticTop > sTop) memset(mem + sTop, 0, staticTop - sTop);
	if (!r.raw(mem, sTop)) return false;
	if (heapTop > hTop) {
		memset(mem + hTop, 0, heapTop - hTop);
		u4 z0 = hTop / 64 + 1, z1 = std::min<u4>((heapTop + 63) / 64 + 1, (u4)startBits.size());
		if (z1 > z0) memset(startBits.data() + z0, 0, z1 - z0);
	}
	if (!r.raw(mem + heapStart, hTop - heapStart)) return false;
	u4 b0 = heapStart / 64, b1 = (hTop + 63) / 64 + 1;
	if (!r.raw(startBits.data() + b0, b1 - b0)) return false;
	// host-side bookkeeping
	staticTop = sTop; heapTop = hTop; usedBytes = used; now = nowv; curThread = (u2)cur; nextThreadId = nextId;
	instrCount = instr; epochBase = epoch;
	memcpy(bins, snapBins, sizeof bins);
	memcpy(monitors, snapMon, sizeof monitors);
	for (size_t i = 1; i < classes.size(); i++) {
		if (i < nClasses) { classInit[i] = sInit[i]; mirrors[i] = sMir[i]; }
		else { classInit[i] = classes[i]->isArray ? 2 : 0; mirrors[i] = 0; }
	}
	// zero statics of classes loaded after the snapshot (their slots lie above sTop) - done via memset above
	internRoots = sIntern; internMap.clear();
	for (Ref s : internRoots) internMap[stringToUtf8(s)] = s;
	for (size_t i = 1; i < classes.size(); i++) for (CpEntry& e : classes[i]->cp) e.internRef = 0;
	pins.clear(); yieldNow = false;
	return true;
}

void VM::saveState(std::vector<u1>& out) {
	std::vector<u1> raw; captureRaw(raw);
	uLongf cap = compressBound(raw.size());
	out.resize(cap + 8);
	u4 n = (u4)raw.size(); memcpy(out.data(), &n, 4);
	compress2(out.data() + 4, &cap, raw.data(), raw.size(), 1);
	out.resize(cap + 4);
}

bool VM::loadState(const std::vector<u1>& in) {
	if (in.size() < 8) return false;
	u4 n; memcpy(&n, in.data(), 4);
	if (n > (1u << 30)) return false;
	std::vector<u1> raw(n); uLongf len = n;
	if (uncompress(raw.data(), &len, in.data() + 4, in.size() - 4) != Z_OK || len != n) return false;
	return restoreRaw(raw);
}

u4 VM::stateHash() {
	std::vector<u1> raw; captureRaw(raw);
	u4 h = 2166136261u;
	for (u1 b : raw) { h ^= b; h *= 16777619u; }
	return h;
}

}  // namespace jvm

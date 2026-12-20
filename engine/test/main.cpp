#include <dirent.h>
// Headless test runner: runs <MainClass>.main() with lib classes + extra class dirs.
#include "vm.h"
#include "extras.h"
#include <cstdio>
#include <fstream>
#include <sstream>
#include <map>
#include <deque>
#include <array>
#include <chrono>
using namespace jvm;

static bool readFile(const std::string& p, std::vector<u1>& out) {
	std::ifstream f(p, std::ios::binary);
	if (!f) return false;
	out.assign(std::istreambuf_iterator<char>(f), {});
	return true;
}

int main(int argc, char** argv) {
	if (argc < 3) { fprintf(stderr, "usage: %s libdir mainclass [appdir...]\n", argv[0]); return 2; }
	std::string lib = argv[1], mainCls = argv[2];
	std::vector<std::string> dirs;
	for (int i = 3; i < argc; i++) dirs.push_back(argv[i]);
	VM* vm = new VM();
	std::string outLog;
	vm->host.log = [&](int lv, const std::string& s) { fprintf(stderr, "[%d] %s\n", lv, s.c_str()); outLog += s + "\n"; };
	static ZipArchive zlibj, zapp;
	bool useZip = getenv("LIBJAR") != nullptr;
	if (useZip) { if (!zlibj.open(getenv("LIBJAR"))) { fprintf(stderr, "cannot open LIBJAR\n"); return 1; } if (getenv("APPJAR")) zapp.open(getenv("APPJAR")); }
	vm->host.loadClassBytes = [&](const std::string& n, std::vector<u1>& out, bool& isLib) {
		if (useZip) { isLib = true; if (zlibj.read(n + ".class", out)) return true; isLib = false; return zapp.read(n + ".class", out); }
		isLib = true;
		if (readFile(lib + "/" + n + ".class", out)) return true;
		isLib = false;
		for (auto& d : dirs) if (readFile(d + "/" + n + ".class", out)) return true;
		return false;
	};
	vm->host.loadResource = [&](const std::string& p, std::vector<u1>& out) {
		for (auto& d : dirs) if (readFile(d + p, out)) return true;
		return false;
	};
	vm->host.listResources = [&]() { std::vector<std::string> r; for (auto& d : dirs) { DIR* dp = opendir(d.c_str()); if (!dp) continue; while (dirent* en = readdir(dp)) if (en->d_type == DT_REG) r.push_back(en->d_name); closedir(dp); } return r; };
	vm->host.getProperty = [&](const std::string& k, bool& f) -> std::string {
		f = true;
		if (k == "engine.textfit") { const char* r = getenv("TEXTFIT"); return r ? r : "1"; }
		if (k == "engine.render3d") { const char* r = getenv("RENDER3D"); return r ? r : "0"; }
		if (k.compare(0, 4, "app:") == 0) {
			std::vector<u1> mf;
			for (auto& d : dirs) if (readFile(d + "/META-INF/MANIFEST.MF", mf)) break;
			std::string m(mf.begin(), mf.end()), key = k.substr(4) + ": ";
			if (const char* xp = getenv("PROPS")) m += std::string("\n") + xp + "\n";   // PROPS="k: v\nk2: v2" (JAD-only attributes)
			size_t p = m.find("\n" + key);
			if (p == std::string::npos && m.compare(0, key.size(), key) == 0) p = (size_t)-1;
			if (p != std::string::npos) { size_t b = p + 1 + (p == (size_t)-1 ? 0 : key.size()); if (p == (size_t)-1) b = key.size(); size_t e = m.find_first_of("\r\n", b); return m.substr(b, e - b); }
			if (k == "app:DevCredit") return "0";
			if (k.compare(4, 11, "URL-ORANGE") == 0 || k.compare(4, 11, "IGP-VERSION") == 0 || k.compare(4, 6, "IGP-BS") == 0) return "0";
			if (k.compare(4, 4, "URL-") == 0 || k.compare(4, 4, "IGP-") == 0) return "";
			f = false; return "";
		}
		if (k == "microedition.platform") return "Nokia6233/05.10";
		if (k == "os.name") return "Linux (Android)";
		f = false; return "";
	};
	std::vector<u4> lastFrame; int fw = 0, fh = 0;
	std::map<std::string, std::vector<u1>> rms;
	std::deque<std::array<int, 3>> events;
	vm->host.onFlush = [&](const u4* p, int w, int h) { lastFrame.assign(p, p + (size_t)w * h); fw = w; fh = h; };
	vm->host.screenProp = [](int which) { if (which == 2) { const char* h = getenv("HD"); return h ? atoi(h) : 1; } return which == 0 ? 240 : 320; };
	vm->host.pollEvent = [&](int* ev) { if (events.empty()) return false; for (int i = 0; i < 3; i++) ev[i] = events.front()[i]; events.pop_front(); return true; };
	vm->host.rmsLoad = [&](const std::string& n, std::vector<u1>& o) { auto it = rms.find(n); if (it == rms.end()) return false; o = it->second; return true; };
	// tiny fake of the Android platform bridge: in-memory files, enough to exercise the Java side of JSR-75
	static std::map<std::string, std::vector<u1>> memfs;
	vm->host.hostCall = [&](const std::string& op, const std::vector<u1>& in, std::vector<u1>& out) -> bool {
		size_t p = 0;
		auto rdU = [&]() { int n = (in[p] << 8) | in[p + 1]; p += 2; std::string r(in.begin() + p, in.begin() + p + n); p += n; return r; };
		auto rdL = [&]() { long long v = 0; for (int i = 0; i < 8; i++) v = (v << 8) | in[p++]; return v; };
		auto rdI = [&]() { int v = 0; for (int i = 0; i < 4; i++) v = (v << 8) | in[p++]; return v; };
		out.clear(); out.push_back(0);
		auto wI = [&](int v) { for (int i = 3; i >= 0; i--) out.push_back((v >> (8 * i)) & 255); };
		auto wL = [&](long long v) { for (int i = 7; i >= 0; i--) out.push_back((v >> (8 * i)) & 255); };
		if (op == "ping") return true;
		if (op == "file.stat") { std::string f = rdU(); bool ex = memfs.count(f) || f.back() == '/'; out.push_back(ex); if (ex) { out.push_back(f.back() == '/'); wL(memfs.count(f) ? (long long)memfs[f].size() : 0); wL(0); } return true; }
		if (op == "file.create") { std::string f = rdU(); memfs[f]; return true; }
		if (op == "file.read") { std::string f = rdU(); long long off = rdL(); int len = rdI(); auto& d = memfs[f]; for (long long i = off; i < (long long)d.size() && i < off + len; i++) out.push_back(d[i]); return true; }
		if (op == "file.write") { std::string f = rdU(); long long off = rdL(); int len = rdI(); auto& d = memfs[f]; if ((long long)d.size() < off + len) d.resize(off + len); for (int i = 0; i < len; i++) d[off + i] = in[p + i]; return true; }
		if (op == "file.list") { rdU(); wI((int)memfs.size()); for (auto& k : memfs) { std::string n = k.first.substr(k.first.rfind('/') + 1); out.push_back(0); out.push_back((u1)n.size()); out.insert(out.end(), n.begin(), n.end()); } return true; }
		out.assign(1, 1); out.push_back('x'); return true;
	};
	vm->host.rmsSave = [&](const std::string& n, const std::vector<u1>& d) { rms[n] = d; };
	vm->host.rmsDelete = [&](const std::string& n) { rms.erase(n); };
	vm->host.rmsList = [&]() { std::vector<std::string> l; for (auto& k : rms) l.push_back(k.first); return l; };
	if (!vm->init(32 * 1024 * 1024)) { fprintf(stderr, "init failed\n"); return 1; }
	// make sure core classes are linked in the right order
	for (const char* c : {"java/lang/Object", "java/lang/Class", "java/lang/String", "java/lang/Throwable", "java/lang/Thread", "java/lang/System"})
		if (!vm->findClass(c)) { fprintf(stderr, "missing core class %s\n", c); return 1; }
	Class* mc = vm->findClass(getenv("MIDLET") ? "jvm/Boot" : mainCls);
	if (!mc) { fprintf(stderr, "main class not found\n"); return 1; }
	const char* midlet = getenv("MIDLET");
	if (midlet) { mc = vm->findClass("jvm/Boot"); mainCls = "jvm/Boot"; }
	Method* mm = vm->findMethod(mc, "main", "([Ljava/lang/String;)V");
	if (!mm) { fprintf(stderr, "no main\n"); return 1; }
	Ref tobj = vm->allocObject(vm->cThread);
	vm->pins.push_back(tobj);
	u4 args[1] = {vm->allocArray(vm->arrayClassOf("[Ljava/lang/String;"), midlet ? 1 : 0)};
	if (midlet) { vm->pins.push_back(args[0]); Ref s = vm->newString(midlet); ((u4*)vm->arrData(args[0]))[0] = s; }
	Thread* t = vm->spawn(tobj, mm, args, 1);
	// run <clinit> of main class first by pushing it before main
	if (vm->classInit[mc->id] == 0) vm->initClass(*t, mc);
	if (getenv("TEXT_DUMP")) vm->text.capture = true;
	if (getenv("TEXT_KEEP")) vm->text.keepSize = true;
	if (getenv("TEXT_NORUNS")) vm->text.noRuns = true;
	if (const char* tm = getenv("TEXT_MAP")) {   // lines "orig<TAB>translation" (UTF-8, plain)
		FILE* f = fopen(tm, "rb"); char buf[4096];
		auto u16 = [](const std::string& x) { std::u16string o; for (size_t i = 0; i < x.size();) { unsigned c = (u1)x[i]; if (c < 0x80) { o += (char16_t)c; i++; } else if ((c >> 5) == 6) { o += (char16_t)(((c & 0x1F) << 6) | ((u1)x[i + 1] & 0x3F)); i += 2; } else { o += (char16_t)(((c & 0xF) << 12) | (((u1)x[i + 1] & 0x3F) << 6) | ((u1)x[i + 2] & 0x3F)); i += 3; } } return o; };
		while (f && fgets(buf, sizeof buf, f)) { std::string l = buf; while (!l.empty() && (l.back() == '\n' || l.back() == '\r')) l.pop_back(); size_t tb = l.find('\t'); if (tb != std::string::npos) vm->text.map[u16(l.substr(0, tb))] = u16(l.substr(tb + 1)); }
		if (f) fclose(f);
		vm->text.apply = true;
	}
	int maxMs = getenv("RUN_MS") ? atoi(getenv("RUN_MS")) : 1000000000;
	std::string keyScript = getenv("KEYS") ? getenv("KEYS") : "";  // "ms:type:code,..."
	size_t keyPos = 0;
	auto feedKeys = [&]() {
		while (keyPos < keyScript.size()) {
			int ms = 0, ty = 0, cd = 0; size_t e = keyScript.find(',', keyPos); std::string tok = keyScript.substr(keyPos, e == std::string::npos ? e : e - keyPos);
			if (sscanf(tok.c_str(), "%d:%d:%d", &ms, &ty, &cd) != 3 || (u4)ms > vm->now) break;
			events.push_back({ty, cd, 0}); keyPos = e == std::string::npos ? keyScript.size() : e + 1;
		}
	};
	std::map<int, std::map<std::string, int>> prof;
	bool findDone = false, liveDone = false;
	auto runAll = [&](int from) {
		for (int step = from; step < 100000; step++) {
			feedKeys();
			if (getenv("FIND_AT") && !findDone && (int)vm->now >= atoi(getenv("FIND_AT"))) {   // where does the heap hold this text?
				findDone = true; std::string f = getenv("FIND_TEXT"); std::u16string f16(f.begin(), f.end());
				for (u4 p = vm->heapStart; p < vm->heapTop;) {
					ObjHdr* h = vm->hdr(p); u4 sz = h->size; if (sz < 16) break;
					if (vm->isObj(p) && h->kind != 0) {
						int len = vm->arrLen(p); const u1* d = vm->arrData(p);
						if (h->kind == 8 && len >= (int)f.size() && memmem(d, len, f.data(), f.size())) fprintf(stderr, "FIND byte[%d] at %u\n", len, p);
						if (h->kind == 5 && len >= (int)f16.size() && memmem(d, (size_t)len * 2, f16.data(), f16.size() * 2)) fprintf(stderr, "FIND char[%d] at %u\n", len, p);
					}
					p += sz;
				}
			}
			if (getenv("LIVE_AT") && !liveDone && (int)vm->now >= atoi(getenv("LIVE_AT"))) {   // LIVE_FROM / LIVE_TO: change strings already in memory
				liveDone = true; std::string f = getenv("LIVE_FROM"), t2 = getenv("LIVE_TO");
				std::vector<std::pair<std::u16string, std::u16string>> pr{{std::u16string(f.begin(), f.end()), std::u16string(t2.begin(), t2.end())}}; std::vector<int> cn; vm->replaceStrings(pr, cn); std::unordered_map<std::u16string, std::u16string> wn; wn[pr[0].first] = pr[0].second; std::unordered_set<std::u16string> tok; vm->liveTables(wn, tok); fprintf(stderr, "live replaced %d strings, tables %d\n", cn[0], (int)tok.size());
			}
			if ((int)vm->now >= maxMs) break;
			vm->run(getenv("BUDGET") ? atoi(getenv("BUDGET")) : 200000);
			if (getenv("PROFILE")) for (int ti = 0; ti < MAX_THREADS; ti++) { Thread& th = vm->threads[ti]; if (th.state == 0 || th.nframes == 0) continue; Method* m = vm->methodsById[th.frames[th.nframes - 1].method]; prof[ti][m->cls->name + "." + m->name + m->desc + " pc=" + std::to_string(th.frames[th.nframes - 1].pc / 16 * 16)]++; }
			if (!vm->hasRunnable()) {
				u4 w;
				if (vm->nextWake(w)) { vm->now = std::max(w, vm->now + 1); continue; }
				break;
			}
			vm->now += 10;
		}
	};
	if (getenv("REWIND")) {
		Rewind rw(20, 4); std::vector<u4> hashes;
		for (int step = 0; step < 120; step++) {
			feedKeys(); vm->run(getenv("BUDGET") ? atoi(getenv("BUDGET")) : 200000); vm->now += 10;
			if (step % 10 == 9) { rw.push(*vm); hashes.push_back(vm->stateHash()); }
		}
		size_t sz = rw.size(); int bad = 0;
		for (int back = 1; back <= 6 && rw.size() > 0; back++) {
			if (!rw.pop(*vm, 1)) { fprintf(stderr, "pop failed\n"); bad++; break; }
			u4 h = vm->stateHash(); u4 exp = hashes.back(); hashes.pop_back();
			fprintf(stderr, "rewind back=%d: hash=%08x expected=%08x %s\n", back, h, exp, h == exp ? "OK" : "MISMATCH");
			if (h != exp) bad++;
		}
		fprintf(stderr, "rewind entries=%zu result=%s\n", sz, bad ? "FAIL" : "PASS");
		return bad;
	}
	int snapAt = getenv("SNAP_AT") ? atoi(getenv("SNAP_AT")) : -1;
	if (snapAt >= 0) {
		for (int step = 0; step < snapAt; step++) { vm->run(getenv("BUDGET") ? atoi(getenv("BUDGET")) : 200000); vm->now += 10; }
		std::vector<u1> st; vm->saveState(st);
		fprintf(stderr, "snapshot: %zu bytes compressed, hash=%08x\n", st.size(), vm->stateHash());
		size_t mark = outLog.size();
		runAll(snapAt);
		u4 h1 = vm->stateHash(); std::string o1 = outLog.substr(mark);
		if (!vm->loadState(st)) { fprintf(stderr, "LOAD FAILED\n"); return 1; }
		fprintf(stderr, "restored, hash=%08x\n", vm->stateHash());
		mark = outLog.size();
		runAll(snapAt);
		u4 h2 = vm->stateHash(); std::string o2 = outLog.substr(mark);
		fprintf(stderr, "run1 hash=%08x run2 hash=%08x output %s (%zu bytes)\n", h1, h2, o1 == o2 ? "IDENTICAL" : "DIFFERENT", o1.size());
		return h1 == h2 && o1 == o2 ? 0 : 1;
	}
	runAll(0);
	if (const char* td = getenv("TEXT_DUMP")) {
		FILE* f = fopen(td, "wb");
		for (auto& k : vm->text.log) { std::string o; for (char16_t c : k) { if (c < 0x80) o += (char)c; else if (c < 0x800) { o += (char)(0xC0 | (c >> 6)); o += (char)(0x80 | (c & 0x3F)); } else { o += (char)(0xE0 | (c >> 12)); o += (char)(0x80 | ((c >> 6) & 0x3F)); o += (char)(0x80 | (c & 0x3F)); } } if (f) fprintf(f, "%s\n", o.c_str()); }
		if (f) fclose(f);
	}
	if (const char* so = getenv("SCREEN_OUT")) {
		FILE* f = fopen(so, "wb");
		if (f && fw) { fprintf(f, "P6\n%d %d\n255\n", fw, fh); for (u4 px : lastFrame) { u1 c[3] = {(u1)(px >> 16), (u1)(px >> 8), (u1)px}; fwrite(c, 1, 3, f); } }
		if (f) fclose(f);
		fprintf(stderr, "frames=%u\n", vm->frames);
	}
	{ auto t0 = std::chrono::steady_clock::now(); std::vector<u1> raw; vm->captureRaw(raw); auto t1 = std::chrono::steady_clock::now(); Rewind rw; rw.push(*vm); auto t2 = std::chrono::steady_clock::now();
	  fprintf(stderr, "heapTop=%u used=%u raw=%zu capture=%lldus rewindPush=%lldus\n", vm->heapTop, vm->usedBytes, raw.size(), (long long)std::chrono::duration_cast<std::chrono::microseconds>(t1 - t0).count(), (long long)std::chrono::duration_cast<std::chrono::microseconds>(t2 - t1).count()); }
	if (getenv("PROFILE")) for (int ti = 0; ti < MAX_THREADS; ti++) { Thread& th = vm->threads[ti]; if (th.state == 0) continue; fprintf(stderr, "thread %d state=%d frames=%d\n", ti, (int)th.state, (int)th.nframes); for (int f = (int)th.nframes - 1; f >= 0 && f > (int)th.nframes - 6; f--) { Method* m = vm->methodsById[th.frames[f].method]; fprintf(stderr, "    %s.%s%s pc=%d\n", m->cls->name.c_str(), m->name.c_str(), m->desc.c_str(), (int)th.frames[f].pc); } }
	for (auto& tp : prof) { std::vector<std::pair<int, std::string>> v; for (auto& kv : tp.second) v.push_back({kv.second, kv.first}); std::sort(v.rbegin(), v.rend()); fprintf(stderr, "thread %d top:\n", tp.first); for (size_t i = 0; i < v.size() && i < 8; i++) fprintf(stderr, "  %5d %s\n", v[i].first, v[i].second.c_str()); }
	fprintf(stderr, "done: instr=%llu now=%u used=%u\n", (unsigned long long)vm->instrCount, vm->now, vm->usedBytes);
	return 0;
}

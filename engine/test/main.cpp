// Headless test runner: runs <MainClass>.main() with lib classes + extra class dirs.
#include "vm.h"
#include <cstdio>
#include <fstream>
#include <sstream>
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
	vm->host.loadClassBytes = [&](const std::string& n, std::vector<u1>& out, bool& isLib) {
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
	vm->host.getProperty = [](const std::string& k, bool& f) -> std::string {
		f = true;
		if (k == "microedition.platform") return "Nokia6233/05.10";
		if (k == "os.name") return "Linux (Android)";
		f = false; return "";
	};
	if (!vm->init(32 * 1024 * 1024)) { fprintf(stderr, "init failed\n"); return 1; }
	// make sure core classes are linked in the right order
	for (const char* c : {"java/lang/Object", "java/lang/Class", "java/lang/String", "java/lang/Throwable", "java/lang/Thread", "java/lang/System"})
		if (!vm->findClass(c)) { fprintf(stderr, "missing core class %s\n", c); return 1; }
	Class* mc = vm->findClass(mainCls);
	if (!mc) { fprintf(stderr, "main class not found\n"); return 1; }
	Method* mm = vm->findMethod(mc, "main", "([Ljava/lang/String;)V");
	if (!mm) { fprintf(stderr, "no main\n"); return 1; }
	Ref tobj = vm->allocObject(vm->cThread);
	vm->pins.push_back(tobj);
	u4 args[1] = {vm->allocArray(vm->arrayClassOf("[Ljava/lang/String;"), 0)};
	Thread* t = vm->spawn(tobj, mm, args, 1);
	// run <clinit> of main class first by pushing it before main
	if (vm->classInit[mc->id] == 0) vm->initClass(*t, mc);
	auto runAll = [&](int from) {
		for (int step = from; step < 100000; step++) {
			vm->run(200000);
			if (!vm->hasRunnable()) {
				u4 w;
				if (vm->nextWake(w)) { vm->now = w; continue; }
				break;
			}
			vm->now += 10;
		}
	};
	int snapAt = getenv("SNAP_AT") ? atoi(getenv("SNAP_AT")) : -1;
	if (snapAt >= 0) {
		for (int step = 0; step < snapAt; step++) { vm->run(200000); vm->now += 10; }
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
	fprintf(stderr, "done: instr=%llu now=%u used=%u\n", (unsigned long long)vm->instrCount, vm->now, vm->usedBytes);
	return 0;
}

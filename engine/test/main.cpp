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
	vm->host.log = [](int lv, const std::string& s) { fprintf(stderr, "[%d] %s\n", lv, s.c_str()); };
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
	for (int step = 0; step < 100000; step++) {
		vm->run(200000);
		if (!vm->hasRunnable()) {
			u4 w;
			if (vm->nextWake(w)) { vm->now = w; continue; }
			break;
		}
		vm->now += 10;
	}
	fprintf(stderr, "done: instr=%llu now=%u used=%u\n", (unsigned long long)vm->instrCount, vm->now, vm->usedBytes);
	return 0;
}

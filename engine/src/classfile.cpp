#include "vm.h"
#include <cstdarg>
#include <cstdio>

namespace jvm {

struct Rd {
	const u1* p; size_t n, i = 0; bool bad = false;
	Rd(const u1* d, size_t len) : p(d), n(len) {}
	u1 r1() { if (i + 1 > n) { bad = true; return 0; } return p[i++]; }
	u2 r2() { u2 a = r1(); return (u2)((a << 8) | r1()); }
	u4 r4() { u4 a = r2(); return (a << 16) | r2(); }
	void skip(size_t k) { if (i + k > n) { bad = true; i = n; } else i += k; }
};

void VM::log(int level, const char* fmt, ...) {
	char buf[1024];
	va_list ap; va_start(ap, fmt); vsnprintf(buf, sizeof buf, fmt, ap); va_end(ap);
	if (host.log) host.log(level, buf); else fprintf(stderr, "[%d] %s\n", level, buf);
}

u4 VM::sigId(const std::string& name, const std::string& desc) {
	std::string k = name + desc;
	auto it = sigIds.find(k);
	if (it != sigIds.end()) return it->second;
	u4 id = (u4)sigIds.size() + 1;
	sigIds[k] = id;
	return id;
}

static void descSlots(const std::string& d, int& args, int& ret) {
	args = 0; ret = 0;
	size_t i = 1;
	while (i < d.size() && d[i] != ')') {
		char c = d[i];
		if (c == 'J' || c == 'D') { args += 2; i++; }
		else if (c == 'L') { args++; i = d.find(';', i) + 1; }
		else if (c == '[') { while (d[i] == '[') i++; if (d[i] == 'L') i = d.find(';', i) + 1; else i++; args++; }
		else { args++; i++; }
	}
	char r = d[i + 1];
	ret = (r == 'V') ? 0 : (r == 'J' || r == 'D') ? 2 : 1;
}

static void rewriteLib(std::string& s) {
	size_t pos = 0;
	while ((pos = s.find("cldc/java", pos)) != std::string::npos) s.erase(pos, 5);
}

Class* VM::defineClass(const std::vector<u1>& data, bool isLib) {
	Rd r(data.data(), data.size());
	if (r.r4() != 0xCAFEBABE) return nullptr;
	r.r2(); r.r2();
	u2 cpn = r.r2();
	std::vector<CpEntry> cp(cpn);
	for (u2 i = 1; i < cpn; i++) {
		CpEntry& e = cp[i];
		e.tag = r.r1();
		switch (e.tag) {
			case CP_UTF8: {
				u2 len = r.r2();
				if (r.i + len > r.n) return nullptr;
				e.str.assign((const char*)r.p + r.i, len);
				r.skip(len);
				if (isLib) rewriteLib(e.str);
				break;
			}
			case CP_INT: case CP_FLOAT: e.w0 = r.r4(); break;
			case CP_LONG: case CP_DOUBLE: e.w1 = r.r4(); e.w0 = r.r4(); i++; break;
			case CP_CLASS: case CP_STRING: e.a = r.r2(); break;
			case CP_FIELD: case CP_METHOD: case CP_IMETHOD: case CP_NAMETYPE: e.a = r.r2(); e.b = r.r2(); break;
			default: return nullptr;
		}
	}
	u2 access = r.r2();
	u2 thisIdx = r.r2(), superIdx = r.r2();
	auto cname = [&](u2 idx) -> std::string { return cp[cp[idx].a].str; };
	std::string name = cname(thisIdx);
	std::string superName = superIdx ? cname(superIdx) : "";
	std::vector<std::string> ifaceNames;
	u2 ni = r.r2();
	for (u2 i = 0; i < ni; i++) ifaceNames.push_back(cname(r.r2()));
	if (r.bad) return nullptr;

	Class* c = new Class();
	c->name = name; c->access = access; c->isLibrary = isLib;
	c->cp = std::move(cp);
	if (!superName.empty() && superName != name) {
		c->super = findClass(superName);
		if (!c->super) { log(3, "missing superclass %s of %s", superName.c_str(), name.c_str()); delete c; return nullptr; }
	}
	for (auto& in : ifaceNames) {
		Class* ic = findClass(in);
		if (!ic) { log(3, "missing interface %s of %s", in.c_str(), name.c_str()); delete c; return nullptr; }
		c->interfaces.push_back(ic);
	}
	auto parseAttrsSkip = [&](u2 count, auto&& onAttr) {
		for (u2 i = 0; i < count; i++) {
			u2 ni2 = r.r2(); u4 len = r.r4();
			size_t end = r.i + len;
			onAttr(c->cp[ni2].str, len);
			r.i = end;
		}
	};
	u2 nf = r.r2();
	for (u2 i = 0; i < nf; i++) {
		Field f;
		f.access = r.r2();
		f.name = c->cp[r.r2()].str;
		f.desc = c->cp[r.r2()].str;
		f.isRef = f.desc[0] == 'L' || f.desc[0] == '[';
		f.isWide = f.desc[0] == 'J' || f.desc[0] == 'D';
		u2 na = r.r2();
		parseAttrsSkip(na, [&](const std::string& an, u4) { if (an == "ConstantValue") f.constIdx = r.r2(); });
		c->fields.push_back(f);
	}
	u2 nm = r.r2();
	for (u2 i = 0; i < nm; i++) {
		Method* m = new Method();
		m->cls = c;
		m->access = r.r2();
		m->name = c->cp[r.r2()].str;
		m->desc = c->cp[r.r2()].str;
		u2 na = r.r2();
		parseAttrsSkip(na, [&](const std::string& an, u4 len) {
			if (an == "Code") {
				m->maxStack = r.r2(); m->maxLocals = r.r2();
				u4 cl = r.r4();
				m->code.assign(r.p + r.i, r.p + r.i + cl);
				r.skip(cl);
				u2 ne = r.r2();
				for (u2 k = 0; k < ne; k++) { ExcEntry e; e.start = r.r2(); e.end = r.r2(); e.handler = r.r2(); e.catchCp = r.r2(); m->exc.push_back(e); }
			}
		});
		int a, rt; descSlots(m->desc, a, rt);
		m->argSlots = (u2)(a + (m->isStatic() ? 0 : 1));
		m->retSlots = (u1)rt;
		m->sigId = sigId(m->name, m->desc);
		c->methods.push_back(m);
	}
	if (r.bad) { delete c; return nullptr; }
	// register
	if (classes.empty()) { classes.push_back(nullptr); classInit.push_back(2); mirrors.push_back(0); }
	c->id = (u2)classes.size();
	classes.push_back(c);
	classByName[name] = c;
	classInit.push_back(0);
	mirrors.push_back(0);
	linkClass(c);
	return c;
}

void VM::linkClass(Class* c) {
	c->ancestors.insert(c->id);
	if (c->super) { c->instSlots = c->super->instSlots; c->refSlots = c->super->refSlots; for (u2 a : c->super->ancestors) c->ancestors.insert(a); }
	for (Class* i : c->interfaces) for (u2 a : i->ancestors) c->ancestors.insert(a);
	for (Field& f : c->fields) {
		if (f.access & ACC_STATIC) {
			f.slot = (staticTop - 16) / 4;
			u4 w = f.isWide ? 2 : 1;
			staticTop += w * 4;
			if (staticTop > STATIC_BYTES) { log(3, "static area exhausted"); staticTop = STATIC_BYTES; }
			c->staticCount += w;
		} else {
			f.slot = c->instSlots;
			if (f.isRef) c->refSlots.push_back(f.slot);
			c->instSlots += f.isWide ? 2 : 1;
		}
	}
	for (Method* m : c->methods) {
		m->id = (u4)methodsById.size();
		methodsById.push_back(m);
		std::string key = c->name + "." + m->name + m->desc;
		auto it = natives.find(key);
		if (it != natives.end()) m->native = it->second;
		else if (m->access & ACC_NATIVE) log(2, "unbound native %s", key.c_str());
	}
	auto slotOf = [&](const char* n) { for (Field& f : c->fields) if (f.name == n) return f.slot; return 0u; };
	if (c->name == "java/lang/String") { strValueSlot = slotOf("value"); strCountSlot = slotOf("count"); }
	else if (c->name == "java/lang/Throwable") { thrMsgSlot = slotOf("message"); thrTraceSlot = slotOf("trace"); }
	else if (c->name == "java/lang/Class") clsIdSlot = slotOf("id");
	else if (c->name == "java/lang/Thread") thrTargetSlot = slotOf("target");
	if (c->name == "java/lang/Object") cObject = c;
	else if (c->name == "java/lang/String") cString = c;
	else if (c->name == "java/lang/Class") cClass = c;
	else if (c->name == "java/lang/Thread") cThread = c;
	else if (c->name == "java/lang/Throwable") cThrowable = c;
}

Class* VM::arrayClassFor(Class* elem, int kind) {
	std::string n;
	switch (kind) {
		case AT_BOOL: n = "[Z"; break; case AT_CHAR: n = "[C"; break; case AT_FLOAT: n = "[F"; break;
		case AT_DOUBLE: n = "[D"; break; case AT_BYTE: n = "[B"; break; case AT_SHORT: n = "[S"; break;
		case AT_INT: n = "[I"; break; case AT_LONG: n = "[J"; break;
		default: n = elem->isArray ? "[" + elem->name : "[L" + elem->name + ";";
	}
	return arrayClassOf(n);
}

Class* VM::arrayClassOf(const std::string& name) {
	auto it = classByName.find(name);
	if (it != classByName.end()) return it->second;
	Class* c = new Class();
	c->name = name; c->isArray = true; c->access = ACC_PUBLIC | ACC_FINAL;
	char e = name[1];
	switch (e) {
		case 'Z': c->elemKind = AT_BOOL; break; case 'C': c->elemKind = AT_CHAR; break; case 'F': c->elemKind = AT_FLOAT; break;
		case 'D': c->elemKind = AT_DOUBLE; break; case 'B': c->elemKind = AT_BYTE; break; case 'S': c->elemKind = AT_SHORT; break;
		case 'I': c->elemKind = AT_INT; break; case 'J': c->elemKind = AT_LONG; break;
		default: {
			c->elemKind = AT_REF;
			if (e == 'L') c->elemClass = findClass(name.substr(2, name.size() - 3));
			else c->elemClass = arrayClassOf(name.substr(1));
			if (!c->elemClass) { delete c; return nullptr; }
		}
	}
	c->super = cObject ? cObject : findClass("java/lang/Object");
	if (classes.empty()) { classes.push_back(nullptr); classInit.push_back(2); mirrors.push_back(0); }
	c->id = (u2)classes.size();
	classes.push_back(c);
	classByName[name] = c;
	classInit.push_back(2);
	mirrors.push_back(0);
	c->ancestors.insert(c->id);
	if (c->super) for (u2 a : c->super->ancestors) c->ancestors.insert(a);
	return c;
}

Class* VM::findClass(const std::string& name) {
	auto it = classByName.find(name);
	if (it != classByName.end()) return it->second;
	if (!name.empty() && name[0] == '[') return arrayClassOf(name);
	std::vector<u1> bytes; bool isLib = false;
	if (!host.loadClassBytes || !host.loadClassBytes(name, bytes, isLib)) return nullptr;
	return defineClass(bytes, isLib);
}

Method* VM::findMethod(Class* c, const std::string& name, const std::string& desc) {
	return findMethodSig(c, sigId(name, desc));
}

Method* VM::findMethodSig(Class* c, u4 sig) {
	auto it = c->vcache.find(sig);
	if (it != c->vcache.end()) return it->second;
	Method* found = nullptr;
	for (Class* k = c; k && !found; k = k->super)
		for (Method* m : k->methods) if (m->sigId == sig && !(m->access & ACC_ABSTRACT && k != c && false)) { found = m; break; }
	if (!found) {  // interface methods
		for (u2 a : c->ancestors) {
			Class* k = classes[a];
			if (!k->isInterface()) continue;
			for (Method* m : k->methods) if (m->sigId == sig) { found = m; break; }
			if (found) break;
		}
	}
	c->vcache[sig] = found;
	return found;
}

void VM::registerNative(const std::string& key, NativeFn fn) { natives[key] = fn; }

}  // namespace jvm

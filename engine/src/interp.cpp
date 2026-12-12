#include "vm.h"
#include <cmath>
#include <climits>

namespace jvm {

static inline float u2f(u4 v) { float f; memcpy(&f, &v, 4); return f; }
static inline u4 f2u(float f) { u4 v; memcpy(&v, &f, 4); return v; }
static inline double u2d(u8 v) { double f; memcpy(&f, &v, 8); return f; }
static inline u8 d2u(double f) { u8 v; memcpy(&v, &f, 8); return v; }
static inline i4 f2i(double d) { if (d != d) return 0; if (d >= 2147483647.0) return INT_MAX; if (d <= -2147483648.0) return INT_MIN; return (i4)d; }
static inline i8 d2l(double d) { if (d != d) return 0; if (d >= 9223372036854775807.0) return INT64_MAX; if (d <= -9223372036854775808.0) return INT64_MIN; return (i8)d; }

bool VM::assignable(Class* from, Class* to) {
	if (from == to || to == cObject) return true;
	if (!from->isArray && !to->isArray) return isSubclass(from, to);
	if (from->isArray && to->isArray) {
		if (from->elemKind != AT_REF || to->elemKind != AT_REF) return false;
		return assignable(from->elemClass, to->elemClass);
	}
	return false;
}

Class* VM::resolveClass(Class* c, u2 idx) {
	CpEntry& e = c->cp[idx];
	if (!e.rcls) {
		e.rcls = findClass(c->cp[e.a].str);
		if (!e.rcls) log(3, "class not found: %s (referenced from %s)", c->cp[e.a].str.c_str(), c->name.c_str());
	}
	return e.rcls;
}

static Field* lookupField(VM& vm, Class* c, const std::string& name, const std::string& desc, Class** owner) {
	for (Class* k = c; k; k = k->super) {
		for (Field& f : k->fields) if (f.name == name && f.desc == desc) { *owner = k; return &f; }
		for (Class* i : k->interfaces) { Field* r = lookupField(vm, i, name, desc, owner); if (r) return r; }
	}
	return nullptr;
}

static CpEntry* resolveFieldRef(VM& vm, Class* c, u2 idx) {
	CpEntry& e = c->cp[idx];
	if (!e.rfield) {
		Class* rc = vm.resolveClass(c, e.a);
		if (!rc) return nullptr;
		CpEntry& nt = c->cp[e.b];
		e.rfield = lookupField(vm, rc, c->cp[nt.a].str, c->cp[nt.b].str, &e.fieldOwner);
		if (!e.rfield) return nullptr;
	}
	return &e;
}

static CpEntry* resolveMethodRef(VM& vm, Class* c, u2 idx) {
	CpEntry& e = c->cp[idx];
	if (!e.rmeth) {
		Class* rc = vm.resolveClass(c, e.a);
		if (!rc) return nullptr;
		CpEntry& nt = c->cp[e.b];
		const std::string& name = c->cp[nt.a].str;
		const std::string& desc = c->cp[nt.b].str;
		e.rmeth = vm.findMethod(rc, name, desc);
		if (!e.rmeth) return nullptr;
		e.w0 = e.rmeth->sigId;
	}
	return &e;
}


static std::string describeRef(Class* c, u2 idx) {
	CpEntry& e = c->cp[idx];
	if (e.tag != CP_FIELD && e.tag != CP_METHOD && e.tag != CP_IMETHOD) return "?";
	const std::string& cn = c->cp[c->cp[e.a].a].str;
	CpEntry& nt = c->cp[e.b];
	return cn + "." + c->cp[nt.a].str + c->cp[nt.b].str;
}

bool VM::pushFrame(Thread& t, Method* m, u4 argBase) {
	if (t.nframes >= MAX_FRAMES || argBase + m->maxLocals + m->maxStack + 4 >= STACK_SLOTS) return false;
	Frame& f = t.frames[t.nframes++];
	f.method = m->id; f.pc = 0; f.base = argBase; f.opBase = argBase + m->maxLocals; f.syncRef = 0;
	for (u4 i = m->argSlots; i < m->maxLocals; i++) t.stack[argBase + i] = 0;
	t.sp = f.opBase;
	return true;
}

bool VM::initClass(Thread& t, Class* c) {
	if (classInit[c->id] != 0) return true;
	classInit[c->id] = 1;
	for (Field& f : c->fields) {
		if ((f.access & ACC_STATIC) && f.constIdx) {
			CpEntry& e = c->cp[f.constIdx];
			u4* p = staticPtr(f.slot);
			if (e.tag == CP_STRING) { Ref s = intern(c->cp[e.a].str); *p = s; }
			else { p[0] = e.w0; if (f.isWide) p[1] = e.w1; }
		}
	}
	Method* clinit = nullptr;
	for (Method* m : c->methods) if (m->name == "<clinit>") { clinit = m; break; }
	bool pushed = false;
	if (clinit && !clinit->code.empty()) {
		if (!pushFrame(t, clinit, t.sp)) { throwNew(t, "java/lang/StackOverflowError"); classInit[c->id] = 2; return true; }
		pushed = true;
	} else classInit[c->id] = 2;
	if (c->super && !c->isInterface() && classInit[c->super->id] == 0) {
		if (!initClass(t, c->super)) pushed = true;
	}
	return !pushed;
}

Monitor* VM::findMonitor(Ref obj, bool create) {
	u4 h = (obj >> 3) * 2654435761u % MAX_MONITORS;
	long firstFree = -1;
	for (int i = 0; i < MAX_MONITORS; i++) {
		u4 idx = (h + i) % MAX_MONITORS;
		Monitor& m = monitors[idx];
		if (m.obj == obj) return &m;
		if (m.obj == 0) {
			if (!create) return nullptr;
			Monitor& d = monitors[firstFree >= 0 ? (u4)firstFree : idx];
			d.obj = obj; d.owner = 0; d.count = 0;
			return &d;
		}
		if (m.obj == MON_TOMB && firstFree < 0) firstFree = idx;
	}
	if (create && firstFree >= 0) { Monitor& d = monitors[firstFree]; d.obj = obj; d.owner = 0; d.count = 0; return &d; }
	return nullptr;
}

bool VM::monitorEnter(Thread& t, Ref obj) {
	Monitor* m = findMonitor(obj, true);
	if (!m) return true;
	if (m->count == 0) {
		if (handoffObj == obj && handoffTid != t.id) {
			Thread& w = threads[handoffTid];
			if ((w.state == TS_BLOCKED || w.state == TS_RUNNABLE) && (w.waitObj == obj || w.state == TS_RUNNABLE)) return false;  // fairness: a longer waiter goes first
			handoffObj = 0;
		}
		if (handoffObj == obj) handoffObj = 0;
		m->owner = t.id; m->count = 1; return true;
	}
	if (m->owner == t.id) { m->count++; return true; }
	return false;
}

void VM::monitorExit(Thread& t, Ref obj) {
	Monitor* m = findMonitor(obj, false);
	if (!m || m->owner != t.id) return;
	if (--m->count == 0) {
		m->owner = 0; m->obj = MON_TOMB;
		for (int k = 1; k < MAX_THREADS; k++) {   // hand the lock to a thread that has been waiting for it
			Thread& w = threads[(t.id + k) % MAX_THREADS];
			if (w.id != t.id && w.id != 0 && w.state == TS_BLOCKED && w.waitObj == obj && !w.reacq) { handoffObj = obj; handoffTid = w.id; break; }
		}
	}
}

static Ref multiNew(VM& vm, Class* ac, const i4* dims, int nd) {
	Ref a = vm.allocArray(ac, dims[0]);
	if (!a || nd == 1) return a;
	vm.pins.push_back(a);
	Class* sub = ac->elemClass;
	for (i4 i = 0; i < dims[0]; i++) {
		Ref s = multiNew(vm, sub, dims + 1, nd - 1);
		if (!s) { vm.pins.pop_back(); return 0; }
		((u4*)vm.arrData(a))[i] = s;
	}
	vm.pins.pop_back();
	return a;
}

#define RD2(o) ((u2)((code[o] << 8) | code[o + 1]))
#define RDS2(o) ((int16_t)RD2(o))
#define RDS4(o) ((i4)(((u4)code[o] << 24) | ((u4)code[o + 1] << 16) | ((u4)code[o + 2] << 8) | code[o + 3]))

bool VM::execute(Thread& t, u4 budget) {
	if (t.nframes == 0) { t.state = TS_DEAD; return false; }
	Frame* f; Method* m; Class* cls; const u1* code; u4* L; u4* S; u4 pc, opPc = 0;
#define RELOAD() do { f = &t.frames[t.nframes - 1]; m = methodsById[f->method]; cls = m->cls; code = m->code.data(); pc = f->pc; L = t.stack + f->base; S = t.stack + t.sp; } while (0)
#define SAVE() do { f->pc = pc; t.sp = (u4)(S - t.stack); } while (0)
#define PUSH(v) (*S++ = (u4)(v))
#define POP() (*--S)
#define PUSHL(v) do { u8 _x = (u8)(v); S[0] = (u4)_x; S[1] = (u4)(_x >> 32); S += 2; } while (0)
#define POPL() (S -= 2, (u8)S[0] | ((u8)S[1] << 32))
#define THROWN(c, msg) do { pc = opPc; SAVE(); throwNew(t, c, msg); goto handle_exc; } while (0)
	RELOAD();
	while (budget--) {
		opPc = pc;
		u1 op = code[pc++];
		switch (op) {
		case 0x00: break;
		case 0x01: PUSH(0); break;
		case 0x02: case 0x03: case 0x04: case 0x05: case 0x06: case 0x07: case 0x08: PUSH((i4)op - 3); break;
		case 0x09: case 0x0a: PUSHL((u8)(op - 9)); break;
		case 0x0b: case 0x0c: case 0x0d: PUSH(f2u((float)(op - 0x0b))); break;
		case 0x0e: case 0x0f: PUSHL(d2u((double)(op - 0x0e))); break;
		case 0x10: PUSH((i4)(int8_t)code[pc]); pc++; break;
		case 0x11: PUSH((i4)RDS2(pc)); pc += 2; break;
		case 0x12: case 0x13: case 0x14: {
			u2 idx = (op == 0x12) ? code[pc++] : (pc += 2, RD2(pc - 2));
			CpEntry& e = cls->cp[idx];
			if (op == 0x14) { PUSH(e.w0); PUSH(e.w1); break; }  // placeholder replaced below
			if (e.tag == CP_STRING) {
				pc = opPc; SAVE(); pc = opPc + (op == 0x12 ? 2 : 3);
				Ref s = intern(cls->cp[e.a].str);
				if (!s) THROWN("java/lang/OutOfMemoryError", nullptr);
				PUSH(s);
			} else if (e.tag == CP_CLASS) {
				pc = opPc; SAVE(); pc = opPc + (op == 0x12 ? 2 : 3);
				Class* c = resolveClass(cls, idx);
				if (!c) THROWN("java/lang/NoClassDefFoundError", nullptr);
				Ref mr = mirrorOf(c);
				if (!mr) THROWN("java/lang/OutOfMemoryError", nullptr);
				PUSH(mr);
			} else PUSH(e.w0);
			break;
		}
		case 0x15: case 0x17: case 0x19: PUSH(L[code[pc++]]); break;
		case 0x16: case 0x18: { u1 i = code[pc++]; PUSH(L[i]); PUSH(L[i + 1]); break; }
		case 0x1a: case 0x1b: case 0x1c: case 0x1d: PUSH(L[op - 0x1a]); break;
		case 0x1e: case 0x1f: case 0x20: case 0x21: PUSH(L[op - 0x1e]); PUSH(L[op - 0x1e + 1]); break;
		case 0x22: case 0x23: case 0x24: case 0x25: PUSH(L[op - 0x22]); break;
		case 0x26: case 0x27: case 0x28: case 0x29: PUSH(L[op - 0x26]); PUSH(L[op - 0x26 + 1]); break;
		case 0x2a: case 0x2b: case 0x2c: case 0x2d: PUSH(L[op - 0x2a]); break;
		case 0x2e: case 0x30: case 0x32: case 0x33: case 0x34: case 0x35: case 0x2f: case 0x31: {  // xaload
			i4 i = (i4)POP(); Ref a = POP();
			if (!a) THROWN("java/lang/NullPointerException", nullptr);
			if ((u4)i >= (u4)arrLen(a)) THROWN("java/lang/ArrayIndexOutOfBoundsException", nullptr);
			u1* d = arrData(a);
			switch (op) {
				case 0x2e: case 0x30: case 0x32: PUSH(((u4*)d)[i]); break;
				case 0x2f: case 0x31: PUSH(((u4*)d)[i * 2]); PUSH(((u4*)d)[i * 2 + 1]); break;
				case 0x33: PUSH((i4)((int8_t*)d)[i]); break;
				case 0x34: PUSH((u4)((u2*)d)[i]); break;
				case 0x35: PUSH((i4)((int16_t*)d)[i]); break;
			}
			break;
		}
		case 0x36: case 0x38: case 0x3a: L[code[pc++]] = POP(); break;
		case 0x37: case 0x39: { u1 i = code[pc++]; L[i + 1] = POP(); L[i] = POP(); break; }
		case 0x3b: case 0x3c: case 0x3d: case 0x3e: L[op - 0x3b] = POP(); break;
		case 0x3f: case 0x40: case 0x41: case 0x42: { u4 i = op - 0x3f; L[i + 1] = POP(); L[i] = POP(); break; }
		case 0x43: case 0x44: case 0x45: case 0x46: L[op - 0x43] = POP(); break;
		case 0x47: case 0x48: case 0x49: case 0x4a: { u4 i = op - 0x47; L[i + 1] = POP(); L[i] = POP(); break; }
		case 0x4b: case 0x4c: case 0x4d: case 0x4e: L[op - 0x4b] = POP(); break;
		case 0x4f: case 0x51: case 0x53: case 0x54: case 0x55: case 0x56: case 0x50: case 0x52: {  // xastore
			u4 v0 = 0, v1 = 0;
			if (op == 0x50 || op == 0x52) { v1 = POP(); v0 = POP(); } else v0 = POP();
			i4 i = (i4)POP(); Ref a = POP();
			if (!a) THROWN("java/lang/NullPointerException", nullptr);
			if ((u4)i >= (u4)arrLen(a)) THROWN("java/lang/ArrayIndexOutOfBoundsException", nullptr);
			u1* d = arrData(a);
			switch (op) {
				case 0x4f: case 0x51: ((u4*)d)[i] = v0; break;
				case 0x53: {
					if (v0) { Class* ac = classes[hdr(a)->cls]; Class* vc = classes[hdr(v0)->cls]; if (ac->elemClass && !assignable(vc, ac->elemClass)) THROWN("java/lang/ArrayStoreException", nullptr); }
					((u4*)d)[i] = v0; break;
				}
				case 0x50: case 0x52: ((u4*)d)[i * 2] = v0; ((u4*)d)[i * 2 + 1] = v1; break;
				case 0x54: ((int8_t*)d)[i] = (int8_t)v0; break;
				case 0x55: case 0x56: ((u2*)d)[i] = (u2)v0; break;
			}
			break;
		}
		case 0x57: S--; break;
		case 0x58: S -= 2; break;
		case 0x59: S[0] = S[-1]; S++; break;
		case 0x5a: { u4 a = S[-1], b = S[-2]; S[0] = a; S[-1] = b; S[-2] = a; S++; break; }
		case 0x5b: { u4 a = S[-1], b = S[-2], c = S[-3]; S[0] = a; S[-1] = b; S[-2] = c; S[-3] = a; S++; break; }
		case 0x5c: S[0] = S[-2]; S[1] = S[-1]; S += 2; break;
		case 0x5d: { u4 a = S[-1], b = S[-2], c = S[-3]; S[1] = a; S[0] = b; S[-1] = c; S[-2] = a; S[-3] = b; S += 2; break; }
		case 0x5e: { u4 a = S[-1], b = S[-2], c = S[-3], d = S[-4]; S[1] = a; S[0] = b; S[-1] = c; S[-2] = d; S[-3] = a; S[-4] = b; S += 2; break; }
		case 0x5f: { u4 a = S[-1]; S[-1] = S[-2]; S[-2] = a; break; }
		case 0x60: { i4 b = POP(), a = POP(); PUSH((u4)a + (u4)b); break; }
		case 0x61: { i8 b = POPL(), a = POPL(); PUSHL((u8)a + (u8)b); break; }
		case 0x62: { float b = u2f(POP()), a = u2f(POP()); PUSH(f2u(a + b)); break; }
		case 0x63: { double b = u2d(POPL()), a = u2d(POPL()); PUSHL(d2u(a + b)); break; }
		case 0x64: { i4 b = POP(), a = POP(); PUSH((u4)a - (u4)b); break; }
		case 0x65: { i8 b = POPL(), a = POPL(); PUSHL((u8)a - (u8)b); break; }
		case 0x66: { float b = u2f(POP()), a = u2f(POP()); PUSH(f2u(a - b)); break; }
		case 0x67: { double b = u2d(POPL()), a = u2d(POPL()); PUSHL(d2u(a - b)); break; }
		case 0x68: { i4 b = POP(), a = POP(); PUSH((u4)a * (u4)b); break; }
		case 0x69: { i8 b = POPL(), a = POPL(); PUSHL((u8)a * (u8)b); break; }
		case 0x6a: { float b = u2f(POP()), a = u2f(POP()); PUSH(f2u(a * b)); break; }
		case 0x6b: { double b = u2d(POPL()), a = u2d(POPL()); PUSHL(d2u(a * b)); break; }
		case 0x6c: { i4 b = POP(), a = POP(); if (!b) THROWN("java/lang/ArithmeticException", "/ by zero"); PUSH((b == -1) ? (u4)(0 - (u4)a) : (u4)(a / b)); break; }
		case 0x6d: { i8 b = POPL(), a = POPL(); if (!b) THROWN("java/lang/ArithmeticException", "/ by zero"); PUSHL((b == -1) ? (u8)(0 - (u8)a) : (u8)(a / b)); break; }
		case 0x6e: { float b = u2f(POP()), a = u2f(POP()); PUSH(f2u(a / b)); break; }
		case 0x6f: { double b = u2d(POPL()), a = u2d(POPL()); PUSHL(d2u(a / b)); break; }
		case 0x70: { i4 b = POP(), a = POP(); if (!b) THROWN("java/lang/ArithmeticException", "/ by zero"); PUSH((b == -1) ? 0 : (u4)(a % b)); break; }
		case 0x71: { i8 b = POPL(), a = POPL(); if (!b) THROWN("java/lang/ArithmeticException", "/ by zero"); PUSHL((b == -1) ? 0 : (u8)(a % b)); break; }
		case 0x72: { float b = u2f(POP()), a = u2f(POP()); PUSH(f2u(fmodf(a, b))); break; }
		case 0x73: { double b = u2d(POPL()), a = u2d(POPL()); PUSHL(d2u(fmod(a, b))); break; }
		case 0x74: { i4 a = POP(); PUSH(0 - (u4)a); break; }
		case 0x75: { i8 a = POPL(); PUSHL(0 - (u8)a); break; }
		case 0x76: { float a = u2f(POP()); PUSH(f2u(-a)); break; }
		case 0x77: { double a = u2d(POPL()); PUSHL(d2u(-a)); break; }
		case 0x78: { u4 b = POP() & 31; i4 a = POP(); PUSH((u4)a << b); break; }
		case 0x79: { u4 b = POP() & 63; i8 a = POPL(); PUSHL((u8)a << b); break; }
		case 0x7a: { u4 b = POP() & 31; i4 a = POP(); PUSH((u4)(a >> b)); break; }
		case 0x7b: { u4 b = POP() & 63; i8 a = POPL(); PUSHL((u8)(a >> b)); break; }
		case 0x7c: { u4 b = POP() & 31; u4 a = POP(); PUSH(a >> b); break; }
		case 0x7d: { u4 b = POP() & 63; u8 a = POPL(); PUSHL(a >> b); break; }
		case 0x7e: { u4 b = POP(), a = POP(); PUSH(a & b); break; }
		case 0x7f: { u8 b = POPL(), a = POPL(); PUSHL(a & b); break; }
		case 0x80: { u4 b = POP(), a = POP(); PUSH(a | b); break; }
		case 0x81: { u8 b = POPL(), a = POPL(); PUSHL(a | b); break; }
		case 0x82: { u4 b = POP(), a = POP(); PUSH(a ^ b); break; }
		case 0x83: { u8 b = POPL(), a = POPL(); PUSHL(a ^ b); break; }
		case 0x84: { u1 i = code[pc]; int8_t c = (int8_t)code[pc + 1]; pc += 2; L[i] = (u4)((i4)L[i] + c); break; }
		case 0x85: { i4 a = POP(); PUSHL((u8)(i8)a); break; }
		case 0x86: { i4 a = POP(); PUSH(f2u((float)a)); break; }
		case 0x87: { i4 a = POP(); PUSHL(d2u((double)a)); break; }
		case 0x88: { i8 a = POPL(); PUSH((u4)a); break; }
		case 0x89: { i8 a = POPL(); PUSH(f2u((float)a)); break; }
		case 0x8a: { i8 a = POPL(); PUSHL(d2u((double)a)); break; }
		case 0x8b: { float a = u2f(POP()); PUSH((u4)f2i(a)); break; }
		case 0x8c: { float a = u2f(POP()); PUSHL((u8)d2l(a)); break; }
		case 0x8d: { float a = u2f(POP()); PUSHL(d2u((double)a)); break; }
		case 0x8e: { double a = u2d(POPL()); PUSH((u4)f2i(a)); break; }
		case 0x8f: { double a = u2d(POPL()); PUSHL((u8)d2l(a)); break; }
		case 0x90: { double a = u2d(POPL()); PUSH(f2u((float)a)); break; }
		case 0x91: { i4 a = POP(); PUSH((i4)(int8_t)a); break; }
		case 0x92: { i4 a = POP(); PUSH((u4)(u2)a); break; }
		case 0x93: { i4 a = POP(); PUSH((i4)(int16_t)a); break; }
		case 0x94: { i8 b = POPL(), a = POPL(); PUSH(a < b ? -1 : a > b ? 1 : 0); break; }
		case 0x95: case 0x96: { float b = u2f(POP()), a = u2f(POP()); PUSH((a != a || b != b) ? (op == 0x95 ? -1 : 1) : a < b ? -1 : a > b ? 1 : 0); break; }
		case 0x97: case 0x98: { double b = u2d(POPL()), a = u2d(POPL()); PUSH((a != a || b != b) ? (op == 0x97 ? -1 : 1) : a < b ? -1 : a > b ? 1 : 0); break; }
		case 0x99: case 0x9a: case 0x9b: case 0x9c: case 0x9d: case 0x9e: {
			i4 v = (i4)POP(); bool c = op == 0x99 ? v == 0 : op == 0x9a ? v != 0 : op == 0x9b ? v < 0 : op == 0x9c ? v >= 0 : op == 0x9d ? v > 0 : v <= 0;
			if (c) pc = opPc + RDS2(pc); else pc += 2; break;
		}
		case 0x9f: case 0xa0: case 0xa1: case 0xa2: case 0xa3: case 0xa4: {
			i4 b = (i4)POP(), a = (i4)POP(); bool c = op == 0x9f ? a == b : op == 0xa0 ? a != b : op == 0xa1 ? a < b : op == 0xa2 ? a >= b : op == 0xa3 ? a > b : a <= b;
			if (c) pc = opPc + RDS2(pc); else pc += 2; break;
		}
		case 0xa5: case 0xa6: { u4 b = POP(), a = POP(); if ((a == b) == (op == 0xa5)) pc = opPc + RDS2(pc); else pc += 2; break; }
		case 0xa7: pc = opPc + RDS2(pc); break;
		case 0xa8: PUSH(pc + 2); pc = opPc + RDS2(pc); break;           // jsr
		case 0xa9: pc = L[code[pc]]; break;                              // ret
		case 0xaa: {  // tableswitch
			u4 p = (pc + 3) & ~3u; i4 def = RDS4(p), lo = RDS4(p + 4), hi = RDS4(p + 8); i4 v = (i4)POP();
			pc = opPc + ((v < lo || v > hi) ? def : RDS4(p + 12 + (v - lo) * 4)); break;
		}
		case 0xab: {  // lookupswitch
			u4 p = (pc + 3) & ~3u; i4 def = RDS4(p), n = RDS4(p + 4); i4 v = (i4)POP(); i4 off = def;
			for (i4 i = 0; i < n; i++) if (RDS4(p + 8 + i * 8) == v) { off = RDS4(p + 12 + i * 8); break; }
			pc = opPc + off; break;
		}
		case 0xac: case 0xae: case 0xb0: case 0xad: case 0xaf: case 0xb1: {  // returns
			int n = (op == 0xb1) ? 0 : (op == 0xad || op == 0xaf) ? 2 : 1;
			u4* src = S - n;
			if (f->syncRef) monitorExit(t, f->syncRef);
			if (m->name[0] == '<' && m->name[1] == 'c') classInit[m->cls->id] = 2;
			u4 dst = f->base;
			for (int i = 0; i < n; i++) t.stack[dst + i] = src[i];
			t.sp = dst + n;
			t.nframes--;
			if (t.nframes == 0) { t.state = TS_DEAD; return false; }
			RELOAD();
			break;
		}
		case 0xb2: case 0xb3: {  // getstatic / putstatic
			CpEntry* e = resolveFieldRef(*this, cls, RD2(pc));
			if (!e) { std::string d = describeRef(cls, RD2(pc)); log(3, "NoSuchFieldError: %s (from %s.%s)", d.c_str(), cls->name.c_str(), m->name.c_str()); THROWN("java/lang/NoSuchFieldError", d.c_str()); }
			if (classInit[e->fieldOwner->id] == 0) {
				pc = opPc; SAVE();
				if (!initClass(t, e->fieldOwner)) { if (t.exc) goto handle_exc; RELOAD(); break; }
			}
			pc = opPc + 3;
			u4* p = staticPtr(e->rfield->slot);
			if (op == 0xb2) { PUSH(p[0]); if (e->rfield->isWide) PUSH(p[1]); }
			else { if (e->rfield->isWide) { p[1] = POP(); } p[0] = POP(); }
			break;
		}
		case 0xb4: case 0xb5: {  // getfield / putfield
			CpEntry* e = resolveFieldRef(*this, cls, RD2(pc));
			if (!e) { std::string d = describeRef(cls, RD2(pc)); log(3, "NoSuchFieldError: %s (from %s.%s)", d.c_str(), cls->name.c_str(), m->name.c_str()); THROWN("java/lang/NoSuchFieldError", d.c_str()); }
			pc += 2;
			bool w = e->rfield->isWide;
			if (op == 0xb4) {
				Ref o = POP();
				if (!o) { std::string d = "getfield " + describeRef(cls, RD2(opPc + 1)); pc = opPc; THROWN("java/lang/NullPointerException", d.c_str()); }
				u4* p = fieldPtr(o, e->rfield->slot); PUSH(p[0]); if (w) PUSH(p[1]);
			} else {
				u4 v1 = 0, v0; if (w) { v1 = POP(); } v0 = POP(); Ref o = POP();
				if (!o) { std::string d = "putfield " + describeRef(cls, RD2(opPc + 1)); THROWN("java/lang/NullPointerException", d.c_str()); }
				u4* p = fieldPtr(o, e->rfield->slot); p[0] = v0; if (w) p[1] = v1;
			}
			break;
		}
		case 0xb6: case 0xb7: case 0xb8: case 0xb9: {  // invoke*
			CpEntry* e = resolveMethodRef(*this, cls, RD2(pc));
			if (!e) { std::string d = describeRef(cls, RD2(pc)); log(3, "NoSuchMethodError: %s (from %s.%s)", d.c_str(), cls->name.c_str(), m->name.c_str()); THROWN("java/lang/NoSuchMethodError", d.c_str()); }
			Method* callee = e->rmeth;
			u4 argBase = (u4)(S - t.stack) - callee->argSlots;
			if (op == 0xb8) {
				if (classInit[callee->cls->id] == 0) {
					pc = opPc; SAVE();
					if (!initClass(t, callee->cls)) { if (t.exc) goto handle_exc; RELOAD(); break; }
				}
				pc = opPc + 3;
			} else {
				Ref recv = t.stack[argBase];
				if (!recv) { std::string d = "invoke " + describeRef(cls, RD2(pc)); THROWN("java/lang/NullPointerException", d.c_str()); }
				if (op == 0xb6 || op == 0xb9) {
					Class* rc = classes[hdr(recv)->cls];
					if (e->icClass == rc->id) callee = e->icMeth;
					else { callee = findMethodSig(rc, e->w0); e->icClass = rc->id; e->icMeth = callee; }
					if (!callee) THROWN("java/lang/AbstractMethodError", nullptr);
				}
				pc += (op == 0xb9) ? 4 : 2;
			}
			u4 nf = t.nframes;
			if (callee->access & ACC_SYNCHRONIZED) {
				Ref lockObj = callee->isStatic() ? mirrorOf(callee->cls) : t.stack[argBase];
				if (!monitorEnter(t, lockObj)) {  // blocked: retry whole invoke later
					pc = opPc; SAVE(); t.state = TS_BLOCKED; t.waitObj = lockObj; return true;
				}
				if (callee->native) { SAVE(); callee->native(*this, t, t.stack + argBase); monitorExit(t, lockObj); }
				else {
					SAVE();
					if (!pushFrame(t, callee, argBase)) { monitorExit(t, lockObj); throwNew(t, "java/lang/StackOverflowError"); goto handle_exc; }
					t.frames[t.nframes - 1].syncRef = lockObj;
					RELOAD(); break;
				}
			} else if (callee->native) {
				SAVE(); callee->native(*this, t, t.stack + argBase);
			} else {
				if (callee->code.empty()) THROWN("java/lang/AbstractMethodError", nullptr);
				SAVE();
				if (!pushFrame(t, callee, argBase)) { throwNew(t, "java/lang/StackOverflowError"); goto handle_exc; }
				RELOAD(); break;
			}
			// native finished
			if (t.nframes == nf && t.retry && !t.exc) { t.retry = 0; pc = opPc; SAVE(); return true; }  // native asks to be re-run later (time slice)
			if (t.nframes != nf) { if (t.retry) { t.retry = 0; t.frames[nf - 1].pc = opPc; } RELOAD(); break; }
			t.sp = argBase + callee->retSlots;
			S = t.stack + t.sp;
			if (t.exc) goto handle_exc;
			if (t.state != TS_RUNNABLE || yieldNow) { yieldNow = false; SAVE(); return true; }
			break;
		}
		case 0xbb: {  // new
			Class* c = resolveClass(cls, RD2(pc));
			if (!c) THROWN("java/lang/NoClassDefFoundError", nullptr);
			if (classInit[c->id] == 0) {
				pc = opPc; SAVE();
				if (!initClass(t, c)) { if (t.exc) goto handle_exc; RELOAD(); break; }
			}
			pc = opPc + 3;
			if (c->access & (ACC_ABSTRACT | ACC_INTERFACE)) THROWN("java/lang/InstantiationError", nullptr);
			SAVE();
			Ref r = allocObject(c);
			if (!r) THROWN("java/lang/OutOfMemoryError", nullptr);
			PUSH(r); break;
		}
		case 0xbc: {  // newarray
			i4 n = (i4)POP(); u1 at = code[pc++];
			if (n < 0) THROWN("java/lang/NegativeArraySizeException", nullptr);
			SAVE();
			Ref r = allocArray(arrayClassFor(nullptr, at), n);
			if (!r) THROWN("java/lang/OutOfMemoryError", nullptr);
			PUSH(r); break;
		}
		case 0xbd: {  // anewarray
			Class* c = resolveClass(cls, RD2(pc)); pc += 2; i4 n = (i4)POP();
			if (!c) THROWN("java/lang/NoClassDefFoundError", nullptr);
			if (n < 0) THROWN("java/lang/NegativeArraySizeException", nullptr);
			SAVE();
			Ref r = allocArray(arrayClassFor(c, AT_REF), n);
			if (!r) THROWN("java/lang/OutOfMemoryError", nullptr);
			PUSH(r); break;
		}
		case 0xbe: { Ref a = POP(); if (!a) THROWN("java/lang/NullPointerException", nullptr); PUSH(arrLen(a)); break; }
		case 0xbf: {  // athrow
			Ref e = POP();
			if (!e) THROWN("java/lang/NullPointerException", nullptr);
			pc = opPc; SAVE(); t.exc = e; logThrown(t, e); goto handle_exc;
		}
		case 0xc0: case 0xc1: {  // checkcast / instanceof
			Class* c = resolveClass(cls, RD2(pc)); pc += 2;
			if (!c) THROWN("java/lang/NoClassDefFoundError", nullptr);
			Ref o = S[-1];
			bool ok = !o || assignable(classes[hdr(o)->cls], c);
			if (op == 0xc0) { if (!ok) THROWN("java/lang/ClassCastException", nullptr); }
			else { S[-1] = (o && ok) ? 1 : 0; }
			break;
		}
		case 0xc2: {  // monitorenter
			Ref o = S[-1];
			if (!o) { S--; THROWN("java/lang/NullPointerException", nullptr); }
			if (!monitorEnter(t, o)) { pc = opPc; SAVE(); t.state = TS_BLOCKED; t.waitObj = o; return true; }
			S--; break;
		}
		case 0xc3: { Ref o = POP(); if (!o) THROWN("java/lang/NullPointerException", nullptr); monitorExit(t, o); break; }
		case 0xc4: {  // wide
			u1 w = code[pc++]; u2 i = RD2(pc); pc += 2;
			switch (w) {
				case 0x15: case 0x17: case 0x19: PUSH(L[i]); break;
				case 0x16: case 0x18: PUSH(L[i]); PUSH(L[i + 1]); break;
				case 0x36: case 0x38: case 0x3a: L[i] = POP(); break;
				case 0x37: case 0x39: L[i + 1] = POP(); L[i] = POP(); break;
				case 0x84: { int16_t c = RDS2(pc); pc += 2; L[i] = (u4)((i4)L[i] + c); break; }
				case 0xa9: pc = L[i]; break;
			}
			break;
		}
		case 0xc5: {  // multianewarray
			Class* c = resolveClass(cls, RD2(pc)); u1 nd = code[pc + 2]; pc += 3;
			i4 dims[16];
			for (int i = nd - 1; i >= 0; i--) dims[i] = (i4)POP();
			for (int i = 0; i < nd; i++) if (dims[i] < 0) THROWN("java/lang/NegativeArraySizeException", nullptr);
			SAVE();
			Ref r = multiNew(*this, c, dims, nd);
			if (!r) THROWN("java/lang/OutOfMemoryError", nullptr);
			PUSH(r); break;
		}
		case 0xc6: case 0xc7: { Ref a = POP(); if ((a == 0) == (op == 0xc6)) pc = opPc + RDS2(pc); else pc += 2; break; }
		case 0xc8: pc = opPc + RDS4(pc); break;
		case 0xc9: PUSH(pc + 4); pc = opPc + RDS4(pc); break;
		default:
			log(3, "bad opcode 0x%02x in %s.%s pc=%u", op, cls->name.c_str(), m->name.c_str(), opPc);
			t.state = TS_DEAD; return false;
		}
		continue;

	handle_exc: {
		Ref exc = t.exc;
		u4 searchPc = opPc;
		for (;;) {
			Frame* fr = &t.frames[t.nframes - 1];
			Method* mm = methodsById[fr->method];
			Class* ec = classes[hdr(exc)->cls];
			bool found = false;
			for (const ExcEntry& ee : mm->exc) {
				if (searchPc >= ee.start && searchPc < ee.end) {
					bool match = ee.catchCp == 0;
					if (!match) { Class* cc = resolveClass(mm->cls, ee.catchCp); match = cc && assignable(ec, cc); }
					if (match) { fr->pc = ee.handler; t.sp = fr->opBase; t.stack[t.sp++] = exc; t.exc = 0; found = true; break; }
				}
			}
			if (found) { RELOAD(); break; }
			if (fr->syncRef) monitorExit(t, fr->syncRef);
			if (mm->name[0] == '<' && mm->name[1] == 'c') classInit[mm->cls->id] = 2;
			t.nframes--;
			if (t.nframes == 0) {
				Class* c2 = classes[hdr(exc)->cls];
				Ref msg = thrMsgSlot < c2->instSlots ? *fieldPtr(exc, thrMsgSlot) : 0;
				log(3, "Uncaught exception in thread %u: %s%s%s", t.id, c2->name.c_str(), msg ? ": " : "", msg ? stringToUtf8(msg).c_str() : "");
				t.exc = 0; t.state = TS_DEAD; return false;
			}
			searchPc = t.frames[t.nframes - 1].pc - 1;
		}
	}
	}
	SAVE();
	return true;
}

}  // namespace jvm

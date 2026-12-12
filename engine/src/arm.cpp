// Native replacement for emu.Arm.run() (used by BREW port-wrapper games that ship a Java ARM emulator).
#include "vm.h"
#include "arm_native.h"
#include <string.h>

namespace jvm {

namespace {
struct ArmSlots { int classId = -1; u4 r, m, host, nz, c, v, icount, lastPc; };
ArmSlots slots;

u4 slotOf(Class* c, const char* n) {
	for (Class* k = c; k; k = k->super)
		for (Field& f : k->fields) if (f.name == n && !(f.access & ACC_STATIC)) return f.slot;
	return 0;
}
}  // namespace

// K.O. Legends (Gameloft) decodes its animation data with a Java adaptive range decoder (m.ad); run it natively.
static bool koSlots(VM& vm, u4& L, u4& M, u4& N, u4& O, u4& P) {
	static VM* cv = nullptr; static bool ok = false; static u4 sl[5];
	if (cv != &vm) {
		cv = &vm; ok = false;
		for (Class* c : vm.classes) {
			if (!c || c->name != "m") continue;
			int found = 0;
			for (auto& f : c->fields) {
				if (!(f.access & 8)) continue;
				if (f.name == "eL" && f.desc == "[S") { sl[0] = f.slot; found |= 1; }
				else if (f.name == "eM" && f.desc == "[B") { sl[1] = f.slot; found |= 2; }
				else if (f.name == "eN" && f.desc == "I") { sl[2] = f.slot; found |= 4; }
				else if (f.name == "eO" && f.desc == "J") { sl[3] = f.slot; found |= 8; }
				else if (f.name == "eP" && f.desc == "J") { sl[4] = f.slot; found |= 16; }
			}
			ok = found == 31; break;
		}
	}
	L = sl[0]; M = sl[1]; N = sl[2]; O = sl[3]; P = sl[4]; return ok;
}

void registerArmNatives(VM& vm) {
	vm.registerNative("m.ad(I)I", [](VM& vm, Thread& t, u4* a) {
		u4 sL, sM, sN, sO, sP;
		if (!koSlots(vm, sL, sM, sN, sO, sP)) { vm.throwNew(t, "java/lang/InternalError"); return; }
		Ref L = *vm.staticPtr(sL), M = *vm.staticPtr(sM);
		i4 idx = (i4)a[0];
		if (!L || !M) { vm.throwNew(t, "java/lang/NullPointerException"); return; }
		if (idx < 0 || idx >= vm.arrLen(L)) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException"); return; }
		int16_t* ls = (int16_t*)vm.arrData(L);
		u4* pO = vm.staticPtr(sO); u4* pP = vm.staticPtr(sP);
		int64_t o = (int64_t)((u8)pO[0] | ((u8)pO[1] << 32)), r = (int64_t)((u8)pP[0] | ((u8)pP[1] << 32));
		int p = (u2)ls[idx];
		int64_t bound = (r >> 11) * (int64_t)p;
		int bit;
		if (o < bound) { r = bound; p += (2048 - p) >> 5; bit = 0; }
		else { r -= bound; o -= bound; p -= p >> 5; bit = 1; }
		if (r < 16777216) {
			u4* pN = vm.staticPtr(sN); i4 n = (i4)pN[0];
			if (n < 0 || n >= vm.arrLen(M)) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException"); return; }
			o = (int64_t)(((u8)o << 8) | ((u1*)vm.arrData(M))[n]); pN[0] = (u4)(n + 1); r = (int64_t)((u8)r << 8);
		}
		pO[0] = (u4)(u8)o; pO[1] = (u4)((u8)o >> 32); pP[0] = (u4)(u8)r; pP[1] = (u4)((u8)r >> 32);
		ls[idx] = (int16_t)p; a[0] = (u4)bit; });
	vm.registerNative("emu/Arm.run()V", [](VM& vm, Thread& t, u4* a) {
		Ref self = a[0];
		Class* c = vm.classes[vm.hdr(self)->cls];
		if (slots.classId != (int)c->id) {
			slots.classId = c->id;
			slots.r = slotOf(c, "r"); slots.m = slotOf(c, "m"); slots.host = slotOf(c, "host");
			slots.nz = slotOf(c, "nz"); slots.c = slotOf(c, "c"); slots.v = slotOf(c, "v");
			slots.icount = slotOf(c, "icount"); slots.lastPc = slotOf(c, "lastPc");
		}
		u4* f = vm.fieldPtr(self, 0);
		(void)f;
		Ref rr = *vm.fieldPtr(self, slots.r), mm = *vm.fieldPtr(self, slots.m);
		ArmCtx x;
		x.r = (int32_t*)vm.arrData(rr); x.m = (int32_t*)vm.arrData(mm); x.mw = (uint32_t)vm.arrLen(mm);
		x.nz = (int32_t)*vm.fieldPtr(self, slots.nz); x.c = *vm.fieldPtr(self, slots.c) != 0; x.v = *vm.fieldPtr(self, slots.v) != 0;
		u4* ic = vm.fieldPtr(self, slots.icount);
		x.icount = (int64_t)((u8)ic[0] | ((u8)ic[1] << 32));
		x.lastPc = (int32_t)*vm.fieldPtr(self, slots.lastPc);
		x.bad = 0; x.budget = 20000; x.msg[0] = 0;
		int trapId = 0;
		int rc = arm_run_impl(&x, &trapId, 0);
		*vm.fieldPtr(self, slots.nz) = (u4)x.nz; *vm.fieldPtr(self, slots.c) = x.c; *vm.fieldPtr(self, slots.v) = x.v;
		ic[0] = (u4)(u8)x.icount; ic[1] = (u4)((u8)x.icount >> 32);
		*vm.fieldPtr(self, slots.lastPc) = (u4)x.lastPc;
		if (rc == 0) return;
		if (rc == 3) { vm.throwNew(t, "java/lang/RuntimeException", x.msg); return; }
		if (rc == 2) { t.retry = 1; return; }
		// trap: call host.trap(int) as a Java frame, then run() is re-executed
		Ref host = *vm.fieldPtr(self, slots.host);
		if (!host) { vm.throwNew(t, "java/lang/NullPointerException", "arm host"); return; }
		Method* tm = vm.findMethod(vm.classes[vm.hdr(host)->cls], "trap", "(I)V");
		if (!tm || tm->code.empty()) { vm.throwNew(t, "java/lang/AbstractMethodError", "Host.trap"); return; }
		u4 base = (u4)(a - t.stack);
		t.stack[base + 1] = host; t.stack[base + 2] = (u4)trapId;
		t.sp = base + 1;
		if (!vm.pushFrame(t, tm, base + 1)) { vm.throwNew(t, "java/lang/StackOverflowError"); return; }
		t.retry = 1;
	});

	// ---- Brew.fast(int): hot helper (allocator walk, blits) translated like Arm.run
	vm.registerNative("emu/Brew.fast(I)V", [](VM& vm, Thread& t, u4* a) {
		Ref self = a[0];
		Class* c = vm.classes[vm.hdr(self)->cls];
		u4 sCpu = slotOf(c, "cpu"), sR = slotOf(c, "r");
		Ref cpu = *vm.fieldPtr(self, sCpu), rr = *vm.fieldPtr(self, sR);
		Class* ac = vm.classes[vm.hdr(cpu)->cls];
		Ref mm = *vm.fieldPtr(cpu, slotOf(ac, "m"));
		ArmCtx x; memset(&x, 0, sizeof(x));
		x.m = (int32_t*)vm.arrData(mm); x.mw = (uint32_t)vm.arrLen(mm);
		int rc = brew_fast_impl(&x, (int32_t*)vm.arrData(rr), (int32_t)a[1]);
		if (rc == 0) return;
		if (rc == 3) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException", x.msg); return; }
		if (brew_gcmark_impl(&x, x.gc0, x.gc1) == 3) vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException", x.msg);
	});
	vm.registerNative("emu/Brew.gcMark(II)V", [](VM& vm, Thread& t, u4* a) {
		Ref self = a[0]; Class* c = vm.classes[vm.hdr(self)->cls];
		Ref cpu = *vm.fieldPtr(self, slotOf(c, "cpu"));
		Ref mm = *vm.fieldPtr(cpu, slotOf(vm.classes[vm.hdr(cpu)->cls], "m"));
		ArmCtx x; memset(&x, 0, sizeof(x));
		x.m = (int32_t*)vm.arrData(mm); x.mw = (uint32_t)vm.arrLen(mm);
		if (brew_gcmark_impl(&x, (int32_t)a[1], (int32_t)a[2]) == 3) vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException", x.msg);
	});
	vm.registerNative("emu/Arm.copy(III)V", [](VM& vm, Thread& t, u4* a) {
		Ref self = a[0]; Class* c = vm.classes[vm.hdr(self)->cls];
		Ref mm = *vm.fieldPtr(self, slotOf(c, "m")); u1* mem = (u1*)vm.arrData(mm); u8 size = (u8)vm.arrLen(mm) * 4;
		i4 dst = (i4)a[1], src = (i4)a[2], n = (i4)a[3];
		if (n <= 0 || dst == src) return;
		if ((u8)(u4)dst + n > size || (u8)(u4)src + n > size) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException", "copy"); return; }
		memmove(mem + (u4)dst, mem + (u4)src, (size_t)n);
	});
	vm.registerNative("emu/Arm.fill(III)V", [](VM& vm, Thread& t, u4* a) {
		Ref self = a[0]; Class* c = vm.classes[vm.hdr(self)->cls];
		Ref mm = *vm.fieldPtr(self, slotOf(c, "m")); u1* mem = (u1*)vm.arrData(mm); u8 size = (u8)vm.arrLen(mm) * 4;
		i4 dst = (i4)a[1], n = (i4)a[3];
		if (n <= 0) return;
		if ((u8)(u4)dst + n > size) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException", "fill"); return; }
		memset(mem + (u4)dst, (int)(a[2] & 255), (size_t)n);
	});
	// ---- TN2Canvas.present(int[] mem, int off, int, int, int pitch): RGB565 -> ARGB frame, then repaint
	vm.registerNative("tn2/TN2Canvas.present([IIIII)V", [](VM& vm, Thread& t, u4* a) {
		Ref self = a[0], src = a[1];
		Class* c = vm.classes[vm.hdr(self)->cls];
		Ref frame = *vm.fieldPtr(self, slotOf(c, "frame"));
		const int W = 240, H = 296;
		if (!src || !frame || vm.arrLen(frame) < W * H) { vm.throwNew(t, "java/lang/NullPointerException", "present"); return; }
		const u4* m = (const u4*)vm.arrData(src); u4 mw = (u4)vm.arrLen(src);
		u4* out = (u4*)vm.arrData(frame);
		i4 off = (i4)a[2], pitch = (i4)a[5];
		for (int y = 0; y < H; y++) {
			u4 addr = (u4)(off + y * pitch);
			if (((u8)addr >> 2) + (W * 2 + 3) / 4 + 1 > mw && ((addr >> 2) + W / 2 >= mw)) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException", "present"); return; }
			for (int p = 0; p < W; p++, addr += 2) {
				u4 v = (m[addr >> 2] >> ((addr & 2) << 3)) & 0xffff;
				out[y * W + p] = 0xff000000u | ((v & 0xf800) << 8) | ((v & 0xe000) << 3) | ((v & 0x07e0) << 5) | ((v & 0x0600) >> 1) | ((v & 31) << 3) | ((v & 28) >> 2);
			}
		}
		*vm.fieldPtr(self, slotOf(c, "haveFrame")) = 1;
		Class* tc = vm.findClass("jvm/Tail");
		Method* tm = tc ? vm.findMethod(tc, "run", "(Ljavax/microedition/lcdui/Canvas;)V") : nullptr;
		if (!tm) return;
		if (vm.classInit[tc->id] == 0 && !vm.initClass(t, tc)) { if (!t.exc) t.retry = 1; return; }
		u4 base = (u4)(a - t.stack);
		t.stack[base] = self; t.sp = base;
		vm.pushFrame(t, tm, base);
	});
}

}  // namespace jvm

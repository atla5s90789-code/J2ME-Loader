// Native replacement for emu.Arm.run() (used by BREW port-wrapper games that ship a Java ARM emulator).
#include "vm.h"
#include "arm_native.h"
#include <string.h>

namespace jvm {

namespace {
struct ArmSlots { int classId = -1; u4 r, m, host, nz, c, v, icount, lastPc; };
ArmSlots slots;

u4 slotOf(Class* c, const char* n) {
	for (Field& f : c->fields) if (f.name == n && !(f.access & ACC_STATIC)) return f.slot;
	return 0;
}
}  // namespace

void registerArmNatives(VM& vm) {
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
}

}  // namespace jvm

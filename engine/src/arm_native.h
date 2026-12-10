// Native ARM core, mechanically translated from emu.Arm.run() (see engine/tools/gen_arm.py)
#pragma once
#include <stdint.h>
#include <stdio.h>
struct ArmCtx {
	int32_t* r; int32_t* m; uint32_t mw;
	int32_t nz, c, v; int64_t icount; int32_t lastPc;
	int bad; int budget; int32_t gc0, gc1; char msg[160];
};
// returns 0 = returned (pc==RET_ADDR), 1 = trap (*trapId), 2 = budget exhausted, 3 = fault (x->msg)
int arm_run_impl(ArmCtx* x, int* trapId, int resume);
int brew_fast_impl(ArmCtx* x, int32_t* R, int32_t p1);
int brew_gcmark_impl(ArmCtx* x, int32_t p1, int32_t p2);

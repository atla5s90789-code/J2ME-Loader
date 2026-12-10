#include "arm_native.h"
#include <string.h>
static const uint8_t* bitsTable() {
	static uint8_t t[256]; static bool init = false;
	if (!init) { for (int i = 0; i < 256; i++) t[i] = (uint8_t)__builtin_popcount(i); init = true; }
	return t;
}
#define BITS bitsTable()
static inline int32_t cpsr(ArmCtx* x) {
	return (x->nz < 0 ? (int32_t)0x80000000 : 0) | (x->nz == 0 ? 0x40000000 : 0) | (x->c ? 0x20000000 : 0) | (x->v ? 0x10000000 : 0) | 16;
}
static inline void setFlags(ArmCtx* x, int32_t f) {
	x->nz = f < 0 ? -1 : ((f & 0x40000000) ? 0 : 1);
	x->c = (f & 0x20000000) != 0; x->v = (f & 0x10000000) != 0;
}
#define CHK(i) do { if ((uint32_t)(i) >= x->mw) { x->bad = 1; return 0; } } while (0)
static inline int32_t rd8(ArmCtx* x, int32_t a) { uint32_t i = (uint32_t)a >> 2; CHK(i); return (int32_t)(((uint32_t)x->m[i] >> ((a & 3) << 3)) & 255); }
static inline void wr8(ArmCtx* x, int32_t a, int32_t v) {
	uint32_t i = (uint32_t)a >> 2; if (i >= x->mw) { x->bad = 1; return; }
	int sh = (a & 3) << 3; x->m[i] = (int32_t)(((uint32_t)x->m[i] & ~(255u << sh)) | (((uint32_t)v & 255) << sh));
}
static inline int32_t rd16(ArmCtx* x, int32_t a) {
	if (!(a & 1)) { uint32_t i = (uint32_t)a >> 2; CHK(i); return (int32_t)(((uint32_t)x->m[i] >> ((a & 2) << 3)) & 65535); }
	int32_t lo = rd8(x, a); if (x->bad) return 0; int32_t hi = rd8(x, a + 1); return lo | (hi << 8);
}
static inline void wr16(ArmCtx* x, int32_t a, int32_t v) {
	if (!(a & 1)) {
		uint32_t i = (uint32_t)a >> 2; if (i >= x->mw) { x->bad = 1; return; }
		int sh = (a & 2) << 3; x->m[i] = (int32_t)(((uint32_t)x->m[i] & ~(65535u << sh)) | (((uint32_t)v & 65535) << sh));
	} else { wr8(x, a, v); if (x->bad) return; wr8(x, a + 1, v >> 8); }
}
static inline int32_t rd32(ArmCtx* x, int32_t a) {
	if (!(a & 3)) { uint32_t i = (uint32_t)a >> 2; CHK(i); return x->m[i]; }
	uint32_t i = (uint32_t)a >> 2; int sh = (a & 3) << 3; CHK(i);
	int32_t lo = x->m[i]; if (i + 1 >= x->mw) { x->bad = 1; return 0; }
	return (int32_t)(((uint32_t)lo >> sh) | ((uint32_t)x->m[i + 1] << (32 - sh)));
}
static inline void wr32(ArmCtx* x, int32_t a, int32_t v) {
	if (!(a & 3)) { uint32_t i = (uint32_t)a >> 2; if (i >= x->mw) { x->bad = 1; return; } x->m[i] = v; return; }
	wr8(x, a, v); if (x->bad) return; wr8(x, a + 1, v >> 8); if (x->bad) return;
	wr8(x, a + 2, v >> 16); if (x->bad) return; wr8(x, a + 3, v >> 24);
}
#pragma GCC diagnostic ignored "-Wunused-label"
#pragma GCC diagnostic ignored "-Wunused-variable"
#pragma GCC diagnostic ignored "-Wunused-but-set-variable"
#pragma GCC diagnostic ignored "-Wuninitialized"
#pragma GCC diagnostic ignored "-Wmaybe-uninitialized"
#include "arm_gen.inc"
#include "brew_fast_gen.inc"
#include "brew_gcmark_gen.inc"

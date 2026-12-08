// M3G (JSR-184) software triangle pipeline: vertex transform, lighting, clipping, rasterisation
// with z-buffer, perspective-correct texturing, fog and blending. All inputs/outputs live in
// arena arrays so the 3D state snapshots like everything else.
#include "vm.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <vector>
#include <zlib.h>

namespace jvm {

#define NAT(key, ...) vm.registerNative(key, [](VM& vm, Thread& t, u4* a) { (void)vm; (void)t; (void)a; __VA_ARGS__ });

namespace {

inline float F(u4 w) { float f; memcpy(&f, &w, 4); return f; }

struct Vtx { float x, y, z, w, r, g, b, a, s, t, fd; };

struct Ctx {
	u4* pix; float* zb; int pw, ph;
	const int* ip; const float* fp;
	int vx, vy, vw, vh, cx0, cy0, cx1, cy1;
	const u4* tex; int tw, th, tfmt, tfunc, wrapS, wrapT, tfilter;
	int blend, athr, ztest, zwrite, cmask, fogMode;
	float fogR, fogG, fogB, fogNear, fogFar, fogDen, bcR, bcG, bcB, bcA;
};

inline float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

inline int wrapIdx(int i, int n, int mode) {
	if (mode == 0) { i %= n; if (i < 0) i += n; return i; }
	return i < 0 ? 0 : i >= n ? n - 1 : i;
}

void sampleTex(const Ctx& c, float s, float t, float* o) {
	float u = s * c.tw - 0.5f, v = t * c.th - 0.5f;
	if (c.tfilter == 0) {
		int x = wrapIdx((int)std::floor(u + 0.5f), c.tw, c.wrapS), y = wrapIdx((int)std::floor(v + 0.5f), c.th, c.wrapT);
		u4 p = c.tex[y * c.tw + x];
		o[0] = ((p >> 16) & 255) / 255.f; o[1] = ((p >> 8) & 255) / 255.f; o[2] = (p & 255) / 255.f; o[3] = (p >> 24) / 255.f;
		return;
	}
	int x0 = (int)std::floor(u), y0 = (int)std::floor(v); float fx = u - x0, fy = v - y0;
	int xa = wrapIdx(x0, c.tw, c.wrapS), xb = wrapIdx(x0 + 1, c.tw, c.wrapS), ya = wrapIdx(y0, c.th, c.wrapT), yb = wrapIdx(y0 + 1, c.th, c.wrapT);
	u4 p[4] = {c.tex[ya * c.tw + xa], c.tex[ya * c.tw + xb], c.tex[yb * c.tw + xa], c.tex[yb * c.tw + xb]};
	float w[4] = {(1 - fx) * (1 - fy), fx * (1 - fy), (1 - fx) * fy, fx * fy};
	o[0] = o[1] = o[2] = o[3] = 0;
	for (int i = 0; i < 4; i++) {
		o[0] += w[i] * ((p[i] >> 16) & 255); o[1] += w[i] * ((p[i] >> 8) & 255); o[2] += w[i] * (p[i] & 255); o[3] += w[i] * (p[i] >> 24);
	}
	for (int i = 0; i < 4; i++) o[i] /= 255.f;
}

void raster(const Ctx& c, const Vtx& A, const Vtx& B, const Vtx& C, bool flat) {
	float iw[3] = {1.f / A.w, 1.f / B.w, 1.f / C.w};
	const Vtx* v[3] = {&A, &B, &C};
	float sx[3], sy[3], sz[3];
	for (int i = 0; i < 3; i++) {
		sx[i] = c.vx + (v[i]->x * iw[i] * 0.5f + 0.5f) * c.vw;
		sy[i] = c.vy + (0.5f - v[i]->y * iw[i] * 0.5f) * c.vh;
		sz[i] = v[i]->z * iw[i];
	}
	float area = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0]);
	if (area == 0 || !std::isfinite(area)) return;
	bool front = c.ip[11] == 0 ? area < 0 : area > 0;
	int cull = c.ip[10];
	if ((cull == 1 && !front) || (cull == 2 && front)) return;
	int minx = std::max(c.cx0, (int)std::floor(std::min(sx[0], std::min(sx[1], sx[2])))), maxx = std::min(c.cx1 - 1, (int)std::ceil(std::max(sx[0], std::max(sx[1], sx[2]))));
	int miny = std::max(c.cy0, (int)std::floor(std::min(sy[0], std::min(sy[1], sy[2])))), maxy = std::min(c.cy1 - 1, (int)std::ceil(std::max(sy[0], std::max(sy[1], sy[2]))));
	if (minx > maxx || miny > maxy) return;
	float inv = 1.f / area;
	// edge function coefficients: w0 for edge (1,2), w1 for (2,0), w2 for (0,1)
	float a0 = sy[1] - sy[2], b0 = sx[2] - sx[1], c0 = sx[1] * sy[2] - sx[2] * sy[1];
	float a1 = sy[2] - sy[0], b1 = sx[0] - sx[2], c1 = sx[2] * sy[0] - sx[0] * sy[2];
	float a2 = sy[0] - sy[1], b2 = sx[1] - sx[0], c2 = sx[0] * sy[1] - sx[1] * sy[0];
	const Vtx& fv = flat ? A : A;
	for (int y = miny; y <= maxy; y++) {
		float py = y + 0.5f;
		for (int x = minx; x <= maxx; x++) {
			float px = x + 0.5f;
			float l0 = (a0 * px + b0 * py + c0) * inv, l1 = (a1 * px + b1 * py + c1) * inv, l2 = (a2 * px + b2 * py + c2) * inv;
			const float eps = -1e-5f;
			if (l0 < eps || l1 < eps || l2 < eps) continue;
			float z = l0 * sz[0] + l1 * sz[1] + l2 * sz[2];
			if (z > 1.f || z < -1.f) continue;
			int idx = y * c.pw + x;
			if (c.ztest && c.zb && z > c.zb[idx]) continue;
			float p0 = l0 * iw[0], p1 = l1 * iw[1], p2 = l2 * iw[2];
			float q = p0 + p1 + p2; if (q == 0) continue;
			float rq = 1.f / q;
			float r, g, b, al;
			if (flat) { r = fv.r; g = fv.g; b = fv.b; al = fv.a; }
			else {
				r = (p0 * A.r + p1 * B.r + p2 * C.r) * rq; g = (p0 * A.g + p1 * B.g + p2 * C.g) * rq;
				b = (p0 * A.b + p1 * B.b + p2 * C.b) * rq; al = (p0 * A.a + p1 * B.a + p2 * C.a) * rq;
			}
			if (c.tex) {
				float s = (p0 * A.s + p1 * B.s + p2 * C.s) * rq, t = (p0 * A.t + p1 * B.t + p2 * C.t) * rq;
				float tx[4]; sampleTex(c, s, t, tx);
				bool hasA = c.tfmt == 0 || c.tfmt == 2 || c.tfmt == 4;
				switch (c.tfunc) {
					case 0: r = tx[0]; g = tx[1]; b = tx[2]; if (hasA) al = tx[3]; break;
					case 2:
						if (c.tfmt == 4) { r = r * (1 - tx[3]) + tx[0] * tx[3]; g = g * (1 - tx[3]) + tx[1] * tx[3]; b = b * (1 - tx[3]) + tx[2] * tx[3]; }
						else if (c.tfmt == 3 || c.tfmt == 1) { r = tx[0]; g = tx[1]; b = tx[2]; }
						else { r *= tx[0]; g *= tx[1]; b *= tx[2]; if (hasA) al *= tx[3]; }
						break;
					case 3:
						r = r * (1 - tx[0]) + c.bcR * tx[0]; g = g * (1 - tx[1]) + c.bcG * tx[1]; b = b * (1 - tx[2]) + c.bcB * tx[2];
						if (hasA) al *= tx[3];
						break;
					case 4: r = clamp01(r + tx[0]); g = clamp01(g + tx[1]); b = clamp01(b + tx[2]); if (hasA) al *= tx[3]; break;
					default: r *= tx[0]; g *= tx[1]; b *= tx[2]; if (hasA) al *= tx[3]; break;
				}
			}
			if (c.fogMode) {
				float d = (p0 * A.fd + p1 * B.fd + p2 * C.fd) * rq, f;
				if (c.fogMode == 1) f = (c.fogFar - d) / (c.fogFar - c.fogNear); else f = std::exp(-c.fogDen * d);
				f = clamp01(f);
				r = r * f + c.fogR * (1 - f); g = g * f + c.fogG * (1 - f); b = b * f + c.fogB * (1 - f);
			}
			r = clamp01(r); g = clamp01(g); b = clamp01(b); al = clamp01(al);
			if ((int)(al * 255.f + 0.5f) < c.athr) continue;
			if (c.zwrite && c.zb) c.zb[idx] = z;
			if (!(c.cmask & 0xE)) continue;  // colour write disabled
			u4 dst = c.pix[idx];
			float dr = ((dst >> 16) & 255) / 255.f, dg = ((dst >> 8) & 255) / 255.f, db = (dst & 255) / 255.f;
			float orr, og, ob;
			switch (c.blend) {
				case 1: orr = r * al + dr * (1 - al); og = g * al + dg * (1 - al); ob = b * al + db * (1 - al); break;
				case 2: orr = clamp01(dr + r * al); og = clamp01(dg + g * al); ob = clamp01(db + b * al); break;
				case 3: orr = dr * r; og = dg * g; ob = db * b; break;
				case 4: orr = clamp01(dr * r * 2); og = clamp01(dg * g * 2); ob = clamp01(db * b * 2); break;
				default: orr = r; og = g; ob = b; break;
			}
			c.pix[idx] = 0xFF000000u | ((u4)(orr * 255.f + 0.5f) << 16) | ((u4)(og * 255.f + 0.5f) << 8) | (u4)(ob * 255.f + 0.5f);
		}
	}
}

Vtx lerpV(const Vtx& a, const Vtx& b, float t) {
	Vtx o;
	o.x = a.x + (b.x - a.x) * t; o.y = a.y + (b.y - a.y) * t; o.z = a.z + (b.z - a.z) * t; o.w = a.w + (b.w - a.w) * t;
	o.r = a.r + (b.r - a.r) * t; o.g = a.g + (b.g - a.g) * t; o.b = a.b + (b.b - a.b) * t; o.a = a.a + (b.a - a.a) * t;
	o.s = a.s + (b.s - a.s) * t; o.t = a.t + (b.t - a.t) * t; o.fd = a.fd + (b.fd - a.fd) * t;
	return o;
}

void drawTri(const Ctx& c, const Vtx& A, const Vtx& B, const Vtx& C, bool flat) {
	const Vtx* in[3] = {&A, &B, &C};
	float d[3]; int nout = 0;
	for (int i = 0; i < 3; i++) { d[i] = in[i]->z + in[i]->w; if (d[i] < 1e-6f || in[i]->w < 1e-6f) nout++; }
	if (nout == 0) { raster(c, A, B, C, flat); return; }
	if (nout == 3) return;
	Vtx poly[4]; int n = 0;
	for (int i = 0; i < 3; i++) {
		const Vtx& p = *in[i]; const Vtx& q = *in[(i + 1) % 3];
		bool pin = d[i] >= 1e-6f && p.w >= 1e-6f, qin = d[(i + 1) % 3] >= 1e-6f && q.w >= 1e-6f;
		if (pin) poly[n++] = p;
		if (pin != qin) {
			float dp = d[i], dq = d[(i + 1) % 3];
			float t = dp / (dp - dq);
			if (!(t >= 0 && t <= 1)) t = std::max(0.f, std::min(1.f, t));
			poly[n++] = lerpV(p, q, t);
		}
	}
	for (int i = 1; i + 1 < n; i++) raster(c, poly[0], poly[i], poly[i + 1], flat);
}

inline float vlen(float x, float y, float z) { return std::sqrt(x * x + y * y + z * z); }

}  // namespace

static float readComp(const u1* base, int kind, int idx) {
	switch (kind) {
		case 1: return (float)(int8_t)base[idx];
		case 2: { int16_t v; memcpy(&v, base + idx * 2, 2); return (float)v; }
		default: { float f; memcpy(&f, base + idx * 4, 4); return f; }
	}
}

void registerM3gNatives(VM& vm) {
	NAT("javax/microedition/m3g/Graphics3D.clear0([I[FIIIIIII)V", {
		u4* pix = a[0] ? (u4*)vm.arrData(a[0]) : nullptr; float* zb = a[1] ? (float*)vm.arrData(a[1]) : nullptr;
		int pw = (int)a[2], x0 = (int)a[3], y0 = (int)a[4], x1 = (int)a[5], y1 = (int)a[6]; u4 col = a[7]; int flags = (int)a[8];
		for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
			if (pix && (flags & 1)) pix[y * pw + x] = col | 0xFF000000u;
			if (zb && (flags & 2)) zb[y * pw + x] = 1.0f;
		} })
	NAT("javax/microedition/m3g/Loader.inflate0([BII[BI)I", {
		uLongf outLen = (uLongf)(i4)a[4];
		int r = uncompress(vm.arrData(a[3]), &outLen, vm.arrData(a[0]) + (i4)a[1], (uLong)(i4)a[2]);
		a[0] = r == Z_OK ? (u4)outLen : (u4)-1; })
	NAT("javax/microedition/m3g/Graphics3D.draw0([I[F[I[F[Ljava/lang/Object;[I[Ljava/lang/Object;)V", {
		if (!a[0] || !a[2] || !a[3] || !a[4] || !a[5]) return;
		Ctx c{};
		c.pix = (u4*)vm.arrData(a[0]); c.zb = a[1] ? (float*)vm.arrData(a[1]) : nullptr;
		const int* ip = (const int*)vm.arrData(a[2]); const float* fp = (const float*)vm.arrData(a[3]);
		const u4* va = (const u4*)vm.arrData(a[4]); const int* idx = (const int*)vm.arrData(a[5]);
		int nIdx = ip[42], nV = ip[24];
		if (vm.arrLen(a[5]) < nIdx) nIdx = vm.arrLen(a[5]);
		c.ip = ip; c.fp = fp; c.pw = ip[0]; c.ph = ip[1];
		c.vx = ip[2]; c.vy = ip[3]; c.vw = ip[4]; c.vh = ip[5];
		c.cx0 = std::max(ip[6], std::max(0, c.vx)); c.cy0 = std::max(ip[7], std::max(0, c.vy));
		c.cx1 = std::min(ip[8], std::min(c.pw, c.vx + c.vw)); c.cy1 = std::min(ip[9], std::min(c.ph, c.vy + c.vh));
		c.blend = ip[16]; c.athr = ip[17]; c.ztest = ip[18]; c.zwrite = ip[19]; c.cmask = ip[20]; c.fogMode = ip[23];
		c.fogR = fp[62]; c.fogG = fp[63]; c.fogB = fp[64]; c.fogNear = fp[65]; c.fogFar = fp[66]; c.fogDen = fp[67];
		c.bcR = fp[68]; c.bcG = fp[69]; c.bcB = fp[70]; c.bcA = fp[71];
		if (ip[32] && a[6]) {
			u4 tref = ((const u4*)vm.arrData(a[6]))[0];
			if (tref) { c.tex = (const u4*)vm.arrData(tref); c.tw = ip[33]; c.th = ip[34]; c.tfmt = ip[35]; c.tfunc = ip[36]; c.wrapS = ip[37]; c.wrapT = ip[38]; c.tfilter = ip[39];
				if (vm.arrLen(tref) < c.tw * c.th || c.tw <= 0 || c.th <= 0) c.tex = nullptr; }
		}
		if (c.cx0 >= c.cx1 || c.cy0 >= c.cy1 || nV <= 0) return;
		int pk = ip[25], pc = ip[26], nk = ip[27], ck = ip[28], cc = ip[29], tk = ip[30], tc = ip[31];
		const u1* pos = va[0] ? vm.arrData(va[0]) : nullptr; const u1* nor = va[1] ? vm.arrData(va[1]) : nullptr;
		const u1* col = va[2] ? vm.arrData(va[2]) : nullptr; const u1* tex = va[3] ? vm.arrData(va[3]) : nullptr;
		if (!pos) return;
		bool lit = ip[14] != 0; int nl = ip[15]; int track = ip[40];
		std::vector<Vtx> vs((size_t)nV);
		const float* M = fp; const float* MV = fp + 16;
		for (int i = 0; i < nV; i++) {
			float px = readComp(pos, pk, i * pc) * fp[32] + fp[33], py = readComp(pos, pk, i * pc + 1) * fp[32] + fp[34];
			float pz = (pc > 2 ? readComp(pos, pk, i * pc + 2) : 0.f) * fp[32] + fp[35];
			Vtx& o = vs[i];
			o.x = M[0] * px + M[1] * py + M[2] * pz + M[3]; o.y = M[4] * px + M[5] * py + M[6] * pz + M[7];
			o.z = M[8] * px + M[9] * py + M[10] * pz + M[11]; o.w = M[12] * px + M[13] * py + M[14] * pz + M[15];
			float ex = MV[0] * px + MV[1] * py + MV[2] * pz + MV[3], ey = MV[4] * px + MV[5] * py + MV[6] * pz + MV[7], ez = MV[8] * px + MV[9] * py + MV[10] * pz + MV[11];
			o.fd = -ez < 0 ? 0 : -ez;
			float vr = fp[40], vg = fp[41], vb = fp[42], vaa = fp[43];
			if (col) {
				vr = (u1)col[i * cc] / 255.f; vg = (u1)col[i * cc + 1] / 255.f; vb = (u1)col[i * cc + 2] / 255.f;
				vaa = cc > 3 ? (u1)col[i * cc + 3] / 255.f : 1.f;
			}
			if (lit) {
				float nx = 0, ny = 0, nz = 1;
				if (nor) {
					float sc = nk == 1 ? 1.f / 127.f : nk == 2 ? 1.f / 32767.f : 1.f;
					float rx = readComp(nor, nk, i * 3) * sc, ry = readComp(nor, nk, i * 3 + 1) * sc, rz = readComp(nor, nk, i * 3 + 2) * sc;
					nx = MV[0] * rx + MV[1] * ry + MV[2] * rz; ny = MV[4] * rx + MV[5] * ry + MV[6] * rz; nz = MV[8] * rx + MV[9] * ry + MV[10] * rz;
					float l = vlen(nx, ny, nz); if (l > 1e-8f) { nx /= l; ny /= l; nz /= l; }
				}
				float amb[3] = {fp[45], fp[46], fp[47]}, dif[4] = {fp[49], fp[50], fp[51], fp[52]};
				if (col) {
					if (track & 1) { amb[0] = vr; amb[1] = vg; amb[2] = vb; }
					if (track & 2) { dif[0] = vr; dif[1] = vg; dif[2] = vb; dif[3] = vaa; }
				}
				float spc[3] = {fp[53], fp[54], fp[55]};
				if (col && (track & 4)) { spc[0] = vr; spc[1] = vg; spc[2] = vb; }
				float cr = fp[57] + amb[0] * fp[72], cg = fp[58] + amb[1] * fp[73], cb = fp[59] + amb[2] * fp[74];
				for (int l = 0; l < nl; l++) {
					const float* L = fp + 76 + l * 16;
					float lx, ly, lz, att = 1.f;
					if (L[0] == 0) { lx = L[4]; ly = L[5]; lz = L[6]; }
					else {
						lx = L[4] - ex; ly = L[5] - ey; lz = L[6] - ez;
						float d = vlen(lx, ly, lz); if (d > 1e-8f) { lx /= d; ly /= d; lz /= d; }
						float den = L[7] + L[8] * d + L[9] * d * d; att = den > 1e-8f ? 1.f / den : 1.f;
						if (L[0] == 2) {
							float ca = -(lx * L[13] + ly * L[14] + lz * L[15]);
							if (ca < L[11]) att = 0; else att *= std::pow(ca, L[10]);
						}
					}
					float ndl = nx * lx + ny * ly + nz * lz; if (ndl < 0) ndl = 0;
					cr += dif[0] * L[1] * ndl * att; cg += dif[1] * L[2] * ndl * att; cb += dif[2] * L[3] * ndl * att;
					if (ndl > 0 && fp[61] > 0) {
						float hx = lx, hy = ly, hz = lz + 1.f, hl = vlen(hx, hy, hz); if (hl > 1e-8f) { hx /= hl; hy /= hl; hz /= hl; }
						float ns = nx * hx + ny * hy + nz * hz;
						if (ns > 0) { float sp = std::pow(ns, fp[61]) * att; cr += spc[0] * L[1] * sp; cg += spc[1] * L[2] * sp; cb += spc[2] * L[3] * sp; }
					}
				}
				o.r = clamp01(cr); o.g = clamp01(cg); o.b = clamp01(cb); o.a = clamp01(dif[3]) * fp[44];
			} else { o.r = vr; o.g = vg; o.b = vb; o.a = vaa * fp[44]; }
			if (tex) { o.s = readComp(tex, tk, i * tc) * fp[36] + fp[37]; o.t = readComp(tex, tk, i * tc + 1) * fp[36] + fp[38]; }
			else { o.s = 0; o.t = 0; }
		}
		bool flat = ip[12] == 0;
		for (int i = 0; i + 2 < nIdx; i += 3) {
			int i0 = idx[i], i1 = idx[i + 1], i2 = idx[i + 2];
			if (i0 < 0 || i1 < 0 || i2 < 0 || i0 >= nV || i1 >= nV || i2 >= nV) continue;
			drawTri(c, vs[i0], vs[i1], vs[i2], flat);
		} })
}

}  // namespace jvm

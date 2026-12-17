#include <functional>
// M3G (JSR-184) software triangle pipeline: vertex transform, lighting, clipping, rasterisation
// with z-buffer, perspective-correct texturing, fog and blending. All inputs/outputs live in
// arena arrays so the 3D state snapshots like everything else.
#include "vm.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <vector>
#include <zlib.h>

#include <thread>
#include <mutex>
#include <condition_variable>
#include <atomic>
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
	if (mode == 0) { if ((n & (n - 1)) == 0) return i & (n - 1); i %= n; if (i < 0) i += n; return i; }
	return i < 0 ? 0 : i >= n ? n - 1 : i;
}
inline int ffloor(float v) { int i = (int)v; return (float)i > v ? i - 1 : i; }
static const float* byteToUnit() { static float t[256]; static bool init = false; if (!init) { for (int i = 0; i < 256; i++) t[i] = i / 255.f; init = true; } return t; }

void sampleTex(const Ctx& c, float s, float t, float* o) {
	float u = s * c.tw - 0.5f, v = t * c.th - 0.5f;
	if (c.tfilter == 0) {
		int x = wrapIdx(ffloor(u + 0.5f), c.tw, c.wrapS), y = wrapIdx(ffloor(v + 0.5f), c.th, c.wrapT);
		u4 p = c.tex[y * c.tw + x];
		static const float* L = byteToUnit();
		o[0] = L[(p >> 16) & 255]; o[1] = L[(p >> 8) & 255]; o[2] = L[p & 255]; o[3] = L[p >> 24];
		return;
	}
	int x0 = ffloor(u), y0 = ffloor(v); float fx = u - x0, fy = v - y0;
	int xa = wrapIdx(x0, c.tw, c.wrapS), xb = wrapIdx(x0 + 1, c.tw, c.wrapS), ya = wrapIdx(y0, c.th, c.wrapT), yb = wrapIdx(y0 + 1, c.th, c.wrapT);
	u4 p[4] = {c.tex[ya * c.tw + xa], c.tex[ya * c.tw + xb], c.tex[yb * c.tw + xa], c.tex[yb * c.tw + xb]};
	float w[4] = {(1 - fx) * (1 - fy), fx * (1 - fy), (1 - fx) * fy, fx * fy};
	o[0] = o[1] = o[2] = o[3] = 0;
	for (int i = 0; i < 4; i++) {
		o[0] += w[i] * ((p[i] >> 16) & 255); o[1] += w[i] * ((p[i] >> 8) & 255); o[2] += w[i] * (p[i] & 255); o[3] += w[i] * (p[i] >> 24);
	}
	for (int i = 0; i < 4; i++) o[i] /= 255.f;
}

struct Plane { float ax, ay, c; };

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
	float ea[3] = {(sy[1] - sy[2]) * inv, (sy[2] - sy[0]) * inv, (sy[0] - sy[1]) * inv};
	float eb[3] = {(sx[2] - sx[1]) * inv, (sx[0] - sx[2]) * inv, (sx[1] - sx[0]) * inv};
	float ec[3] = {(sx[1] * sy[2] - sx[2] * sy[1]) * inv, (sx[2] * sy[0] - sx[0] * sy[2]) * inv, (sx[0] * sy[1] - sx[1] * sy[0]) * inv};
	auto plane = [&](float v0, float v1, float v2, bool persp) {
		float k0 = persp ? iw[0] * v0 : v0, k1 = persp ? iw[1] * v1 : v1, k2 = persp ? iw[2] * v2 : v2;
		return Plane{ea[0] * k0 + ea[1] * k1 + ea[2] * k2, eb[0] * k0 + eb[1] * k1 + eb[2] * k2, ec[0] * k0 + ec[1] * k1 + ec[2] * k2};
	};
	Plane pz = plane(sz[0], sz[1], sz[2], false), pq = plane(1, 1, 1, true);
	Plane pr = plane(A.r, B.r, C.r, true), pg = plane(A.g, B.g, C.g, true), pb = plane(A.b, B.b, C.b, true), pa = plane(A.a, B.a, C.a, true);
	Plane ps = plane(A.s, B.s, C.s, true), pt = plane(A.t, B.t, C.t, true), pf = plane(A.fd, B.fd, C.fd, true);
	bool fastWrite = c.blend == 0 && !c.fogMode && !c.tex && c.athr == 0 && (c.cmask & 0xE);
	const float eps = -1e-5f;
	const float* LUT = byteToUnit();
	for (int y = miny; y <= maxy; y++) {
		float py = y + 0.5f;
		float lo = (float)minx, hi = (float)maxx; bool empty = false;
		for (int i = 0; i < 3; i++) {
			float si = eb[i] * py + ec[i];
			if (ea[i] > 1e-12f) lo = std::max(lo, std::ceil((eps - si) / ea[i] - 0.5f));
			else if (ea[i] < -1e-12f) hi = std::min(hi, std::floor((eps - si) / ea[i] - 0.5f));
			else if (si < eps) empty = true;
		}
		if (empty || lo > hi) continue;
		int xs = (int)lo, xe = (int)hi;
		float zr = pz.ay * py + pz.c, qr = pq.ay * py + pq.c;
		float rr = pr.ay * py + pr.c, gr = pg.ay * py + pg.c, br = pb.ay * py + pb.c, ar = pa.ay * py + pa.c;
		float sr = ps.ay * py + ps.c, tr = pt.ay * py + pt.c, fr = pf.ay * py + pf.c;
		u4* row = c.pix + y * c.pw; float* zrow = c.zb ? c.zb + y * c.pw : nullptr;
		const float px0 = xs + 0.5f;
		float Zc = pz.ax * px0 + zr, Qc = pq.ax * px0 + qr, Rc = pr.ax * px0 + rr, Gc = pg.ax * px0 + gr, Bc = pb.ax * px0 + br, Ac = pa.ax * px0 + ar;
		float Sc = ps.ax * px0 + sr, Tc = pt.ax * px0 + tr, Fc = pf.ax * px0 + fr;
		// Perspective-correct attributes are computed exactly every SPAN pixels and interpolated linearly in between.
		const int SPAN = 8;
		int spanLeft = 0; bool spanOK = false;
		float cr = 0, cg = 0, cb = 0, ca = 0, cs = 0, ct = 0, cf = 0, dr = 0, dg = 0, db = 0, da = 0, dsv = 0, dtv = 0, dfv = 0;
		for (int x = xs; x <= xe; x++, spanLeft--, Zc += pz.ax, Qc += pq.ax, Rc += pr.ax, Gc += pg.ax, Bc += pb.ax, Ac += pa.ax, Sc += ps.ax, Tc += pt.ax, Fc += pf.ax,
				cr += dr, cg += dg, cb += db, ca += da, cs += dsv, ct += dtv, cf += dfv) {
			if (spanLeft <= 0) {
				int n = std::min(SPAN, xe - x + 1);
				float q1 = Qc + pq.ax * n;
				spanOK = Qc > 1e-9f && q1 > 1e-9f;
				spanLeft = spanOK ? n : 1;
				if (spanOK) {
					float r0 = 1.f / Qc, r1 = 1.f / q1, inv = 1.f / n;
					cr = Rc * r0; cg = Gc * r0; cb = Bc * r0; ca = Ac * r0; cs = Sc * r0; ct = Tc * r0; cf = Fc * r0;
					dr = ((Rc + pr.ax * n) * r1 - cr) * inv; dg = ((Gc + pg.ax * n) * r1 - cg) * inv; db = ((Bc + pb.ax * n) * r1 - cb) * inv; da = ((Ac + pa.ax * n) * r1 - ca) * inv;
					dsv = ((Sc + ps.ax * n) * r1 - cs) * inv; dtv = ((Tc + pt.ax * n) * r1 - ct) * inv; dfv = ((Fc + pf.ax * n) * r1 - cf) * inv;
				} else { dr = dg = db = da = dsv = dtv = dfv = 0; }
			}
			float z = Zc;
			if (z > 1.f || z < -1.f) continue;
			if (c.ztest && zrow && z > zrow[x]) continue;
			float q = Qc; if (q == 0) continue;
			float rq = spanOK ? 1.f : 1.f / q;
			float r, g, b, al;
			if (flat) { r = A.r; g = A.g; b = A.b; al = A.a; }
			else if (spanOK) { r = cr; g = cg; b = cb; al = ca; }
			else { r = Rc * rq; g = Gc * rq; b = Bc * rq; al = Ac * rq; }
			if (fastWrite) {
				if (c.zwrite && zrow) zrow[x] = z;
				int ir = (int)(clamp01(r) * 255.f + 0.5f), ig = (int)(clamp01(g) * 255.f + 0.5f), ib = (int)(clamp01(b) * 255.f + 0.5f);
				row[x] = 0xFF000000u | ((u4)ir << 16) | ((u4)ig << 8) | (u4)ib;
				continue;
			}
			if (c.tex) {
				float s = spanOK ? cs : Sc * rq, t = spanOK ? ct : Tc * rq;
				float tx[4];
				if (c.tfilter == 0) {   // nearest sampling inlined (the common case)
					int ix = wrapIdx(ffloor(s * (float)c.tw), c.tw, c.wrapS), iy = wrapIdx(ffloor(t * (float)c.th), c.th, c.wrapT);
					u4 tp = c.tex[iy * c.tw + ix];
					tx[0] = LUT[(tp >> 16) & 255]; tx[1] = LUT[(tp >> 8) & 255]; tx[2] = LUT[tp & 255]; tx[3] = LUT[tp >> 24];
				} else sampleTex(c, s, t, tx);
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
				float d = spanOK ? cf : Fc * rq, f;
				if (c.fogMode == 1) f = (c.fogFar - d) / (c.fogFar - c.fogNear); else f = std::exp(-c.fogDen * d);
				f = clamp01(f);
				r = r * f + c.fogR * (1 - f); g = g * f + c.fogG * (1 - f); b = b * f + c.fogB * (1 - f);
			}
			r = clamp01(r); g = clamp01(g); b = clamp01(b); al = clamp01(al);
			if ((int)(al * 255.f + 0.5f) < c.athr) continue;
			if (c.zwrite && zrow) zrow[x] = z;
			if (!(c.cmask & 0xE)) continue;
			float orr, og, ob;
			if (c.blend == 0) { orr = r; og = g; ob = b; }
			else {
				u4 dst = row[x];
				float dr = ((dst >> 16) & 255) * (1.f / 255.f), dg = ((dst >> 8) & 255) * (1.f / 255.f), db = (dst & 255) * (1.f / 255.f);
				switch (c.blend) {
					case 1: orr = r * al + dr * (1 - al); og = g * al + dg * (1 - al); ob = b * al + db * (1 - al); break;
					case 2: orr = clamp01(dr + r * al); og = clamp01(dg + g * al); ob = clamp01(db + b * al); break;
					case 3: orr = dr * r; og = dg * g; ob = db * b; break;
					case 5: orr = clamp01(dr - r * al); og = clamp01(dg - g * al); ob = clamp01(db - b * al); break;
					default: orr = clamp01(dr * r * 2); og = clamp01(dg * g * 2); ob = clamp01(db * b * 2); break;
				}
			}
			row[x] = 0xFF000000u | ((u4)(orr * 255.f + 0.5f) << 16) | ((u4)(og * 255.f + 0.5f) << 8) | (u4)(ob * 255.f + 0.5f);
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

// ---- deferred, multi-threaded rasterisation -----------------------------------------------------------------------------------
// Triangles of one draw call are collected and then rasterised in horizontal bands by several threads. Every band sees the
// triangles in the original order, so the result is identical to the sequential renderer.
struct Job { Vtx a, b, c; bool flat; int y0, y1, ci, cull, wind; };   // cull/wind: the polygon mode read from ip[] at emit time   // ci: index of the render state (Ctx) this triangle was drawn with
std::vector<Job>& jobs() { static thread_local std::vector<Job> j; return j; }
std::vector<Ctx>& ctxs() { static thread_local std::vector<Ctx> v; return v; }
bool& deferring() { static thread_local bool d = false; return d; }

void emit(const Ctx& c, const Vtx& A, const Vtx& B, const Vtx& C, bool flat) {
	if (!deferring()) { raster(c, A, B, C, flat); return; }
	auto& cs = ctxs();
	if (cs.empty() || memcmp(&cs.back(), &c, sizeof(Ctx)) != 0) cs.push_back(c);
	Job j{A, B, C, flat, 0, 0, (int)cs.size() - 1, c.ip[10], c.ip[11]};
	const Vtx* v[3] = {&A, &B, &C};
	float lo = 1e30f, hi = -1e30f;
	for (int i = 0; i < 3; i++) { float y = c.vy + (0.5f - v[i]->y / v[i]->w * 0.5f) * c.vh; lo = std::min(lo, y); hi = std::max(hi, y); }
	if (!std::isfinite(lo) || !std::isfinite(hi)) { j.y0 = c.cy0; j.y1 = c.cy1; }
	else { j.y0 = (int)std::max<float>(c.cy0, std::floor(lo) - 1); j.y1 = (int)std::min<float>(c.cy1, std::ceil(hi) + 2); }
	if (j.y0 < j.y1) jobs().push_back(j);
}

struct Pool {
	std::vector<std::thread> th;
	std::mutex m; std::condition_variable cv, cvDone;
	std::function<void()> task; int gen = 0, running = 0; bool quit = false;
	Pool() {
		unsigned n = std::thread::hardware_concurrency();
		n = n < 2 || getenv("J2ME_NOPAR") ? 1 : n > 6 ? 6 : n;
		for (unsigned i = 1; i < n; i++) th.emplace_back([this] { loop(); });
	}
	int size() const { return (int)th.size() + 1; }
	void loop() {
		int seen = 0;
		for (;;) {
			std::function<void()> t;
			{ std::unique_lock<std::mutex> l(m); cv.wait(l, [&] { return quit || gen != seen; }); if (quit) return; seen = gen; t = task; }
			t();
			{ std::lock_guard<std::mutex> l(m); running--; if (running == 0) cvDone.notify_all(); }
		}
	}
	void run(const std::function<void()>& t) {   // runs t on every thread (the caller included) and waits
		{ std::lock_guard<std::mutex> l(m); task = t; running = (int)th.size(); gen++; }
		cv.notify_all();
		t();
		std::unique_lock<std::mutex> l(m);
		cvDone.wait(l, [&] { return running == 0; });
	}
};
Pool& pool() { static Pool* p = new Pool(); return *p; }

inline void runJob(const Ctx& base, const Job& j, int by0, int by1) {
	Ctx cb = base;
	int ipl[16] = {0}; ipl[10] = j.cull; ipl[11] = j.wind; cb.ip = ipl;
	cb.cy0 = std::max(cb.cy0, by0); cb.cy1 = std::min(cb.cy1, by1);
	if (cb.cy0 < cb.cy1) raster(cb, j.a, j.b, j.c, j.flat);
}

void flushJobs(const Ctx& c) {
	auto& js = jobs();
	size_t n = js.size();
	if (!n) return;
	long area = (long)(c.cx1 - c.cx0) * (c.cy1 - c.cy0);
	Pool& P = pool();
	auto& cs = ctxs();
	if (P.size() < 2 || area < 100000 || n < 6) { for (auto& j : js) runJob(cs[j.ci], j, c.cy0, c.cy1); js.clear(); cs.clear(); return; }
	const int BAND = 24;
	int rows = c.cy1 - c.cy0, nb = (rows + BAND - 1) / BAND;
	std::atomic<int> next{0};
	P.run([&] {
		for (;;) {
			int b = next.fetch_add(1);
			if (b >= nb) break;
			int by0 = c.cy0 + b * BAND, by1 = std::min(c.cy1, by0 + BAND);
			for (auto& j : js) {
				if (j.y1 <= by0 || j.y0 >= by1) continue;
				runJob(cs[j.ci], j, by0, by1);
			}
		}
	});
	js.clear(); cs.clear();
}

struct Defer {
	const Ctx& c;
	explicit Defer(const Ctx& cc) : c(cc) { jobs().clear(); ctxs().clear(); deferring() = true; }
	~Defer() { deferring() = false; flushJobs(c); }
};

void drawTri(const Ctx& c, const Vtx& A, const Vtx& B, const Vtx& C, bool flat) {
	const Vtx* in[3] = {&A, &B, &C};
	float d[3]; int nout = 0;
	for (int i = 0; i < 3; i++) { d[i] = in[i]->z + in[i]->w; if (d[i] < 1e-6f || in[i]->w < 1e-6f) nout++; }
	if (nout == 0) { emit(c, A, B, C, flat); return; }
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
	for (int i = 1; i + 1 < n; i++) emit(c, poly[0], poly[i], poly[i + 1], flat);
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
	// down0(real, rw, rh, small, sw, sh, div, x0,y0,x1,y1): copy region of real image (rect in real coords) into the reduced buffer
	NAT("javax/microedition/m3g/Graphics3D.down0([III[IIIIIIII)V", {
		const u4* real = (const u4*)vm.arrData(a[0]); int rw = (int)a[1], rh = (int)a[2]; u4* sm = (u4*)vm.arrData(a[3]);
		int sw = (int)a[4], sh = (int)a[5], dv = (int)a[6], x0 = (int)a[7], y0 = (int)a[8], x1 = (int)a[9], y1 = (int)a[10];
		for (int y = std::max(0, y0 / dv); y < std::min(sh, (y1 + dv - 1) / dv); y++) {
			int ry = std::min(rh - 1, y * dv + dv / 2);
			for (int x = std::max(0, x0 / dv); x < std::min(sw, (x1 + dv - 1) / dv); x++) sm[y * sw + x] = real[ry * rw + std::min(rw - 1, x * dv + dv / 2)];
		} })
	// up0(small, sw, sh, real, rw, rh, div, x0,y0,x1,y1): replicate the reduced buffer into the real image over rect (real coords)
	NAT("javax/microedition/m3g/Graphics3D.up0([III[IIIIIIII)V", {
		const u4* sm = (const u4*)vm.arrData(a[0]); int sw = (int)a[1], sh = (int)a[2]; u4* real = (u4*)vm.arrData(a[3]);
		int rw = (int)a[4], rh = (int)a[5], dv = (int)a[6], x0 = std::max(0, (int)a[7]), y0 = std::max(0, (int)a[8]), x1 = std::min(rw, (int)a[9]), y1 = std::min(rh, (int)a[10]);
		for (int y = y0; y < y1; y++) {
			const u4* srow = sm + std::min(sh - 1, y / dv) * sw; u4* drow = real + y * rw;
			for (int x = x0; x < x1; x++) drow[x] = srow[std::min(sw - 1, x / dv)];
		} })
	NAT("com/mascotcapsule/micro3d/v3/Rast.down0([III[IIIIIIII)V", {
		const u4* real = (const u4*)vm.arrData(a[0]); int rw = (int)a[1], rh = (int)a[2]; u4* sm = (u4*)vm.arrData(a[3]);
		int sw = (int)a[4], sh = (int)a[5], dv = (int)a[6], x0 = (int)a[7], y0 = (int)a[8], x1 = (int)a[9], y1 = (int)a[10];
		for (int y = std::max(0, y0 / dv); y < std::min(sh, (y1 + dv - 1) / dv); y++) {
			int ry = std::min(rh - 1, y * dv + dv / 2);
			for (int x = std::max(0, x0 / dv); x < std::min(sw, (x1 + dv - 1) / dv); x++) sm[y * sw + x] = real[ry * rw + std::min(rw - 1, x * dv + dv / 2)];
		} })
	// up0(small, sw, sh, real, rw, rh, div, x0,y0,x1,y1): replicate the reduced buffer into the real image over rect (real coords)
	NAT("com/mascotcapsule/micro3d/v3/Rast.up0([III[IIIIIIII)V", {
		const u4* sm = (const u4*)vm.arrData(a[0]); int sw = (int)a[1], sh = (int)a[2]; u4* real = (u4*)vm.arrData(a[3]);
		int rw = (int)a[4], rh = (int)a[5], dv = (int)a[6], x0 = std::max(0, (int)a[7]), y0 = std::max(0, (int)a[8]), x1 = std::min(rw, (int)a[9]), y1 = std::min(rh, (int)a[10]);
		for (int y = y0; y < y1; y++) {
			const u4* srow = sm + std::min(sh - 1, y / dv) * sw; u4* drow = real + y * rw;
			for (int x = x0; x < x1; x++) drow[x] = srow[std::min(sw - 1, x / dv)];
		} })
	NAT("javax/microedition/m3g/Graphics3D.skin0([F[F[F[I)V", {
		const float* rest = (const float*)vm.arrData(a[0]); float* out = (float*)vm.arrData(a[1]);
		const float* mats = (const float*)vm.arrData(a[2]); const int* rg = (const int*)vm.arrData(a[3]);
		int n = vm.arrLen(a[0]) / 3, ne = vm.arrLen(a[3]) / 3;
		std::vector<float> ws((size_t)n, 0.f);
		for (int i = 0; i < n * 3; i++) out[i] = 0.f;
		for (int e = 0; e < ne; e++) {
			const float* m = mats + e * 12; float w = (float)rg[e * 3]; int first = rg[e * 3 + 1], cnt = rg[e * 3 + 2];
			if (w <= 0) continue;
			for (int v = first; v < first + cnt && v < n; v++) {
				float x = rest[v * 3], y = rest[v * 3 + 1], z = rest[v * 3 + 2];
				out[v * 3] += w * (m[0] * x + m[1] * y + m[2] * z + m[3]);
				out[v * 3 + 1] += w * (m[4] * x + m[5] * y + m[6] * z + m[7]);
				out[v * 3 + 2] += w * (m[8] * x + m[9] * y + m[10] * z + m[11]);
				ws[v] += w;
			}
		}
		for (int v = 0; v < n; v++) {
			if (ws[v] > 0) { float k = 1.f / ws[v]; out[v * 3] *= k; out[v * 3 + 1] *= k; out[v * 3 + 2] *= k; }
			else { out[v * 3] = rest[v * 3]; out[v * 3 + 1] = rest[v * 3 + 1]; out[v * 3 + 2] = rest[v * 3 + 2]; }
		} })
	NAT("javax/microedition/m3g/Transform.mul([F[F[F)V", {
		if (!a[0] || !a[1] || !a[2]) { vm.throwNew(t, "java/lang/NullPointerException"); return; }
		if (vm.arrLen(a[0]) < 16 || vm.arrLen(a[1]) < 16 || vm.arrLen(a[2]) < 16) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException"); return; }
		const float* A = (const float*)vm.arrData(a[0]); const float* B = (const float*)vm.arrData(a[1]);
		float R[16];
		for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
			volatile float p0 = A[i * 4] * B[j], p1 = A[i * 4 + 1] * B[4 + j], p2 = A[i * 4 + 2] * B[8 + j], p3 = A[i * 4 + 3] * B[12 + j];
			float s01 = p0 + p1; float s012 = s01 + p2; R[i * 4 + j] = s012 + p3;   // same association as the Java version
		}
		memcpy(vm.arrData(a[2]), R, sizeof R); })
	NAT("javax/microedition/m3g/Transform.inv0([F[F)Z", {
		if (!a[0] || !a[1]) { vm.throwNew(t, "java/lang/NullPointerException"); return; }
		if (vm.arrLen(a[0]) < 16 || vm.arrLen(a[1]) < 16) { vm.throwNew(t, "java/lang/ArrayIndexOutOfBoundsException"); return; }
		const float* s = (const float*)vm.arrData(a[0]);
		float A[32];
		for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) { A[i * 8 + j] = s[i * 4 + j]; A[i * 8 + 4 + j] = i == j ? 1.f : 0.f; }
		bool ok = true;
		for (int c = 0; c < 4 && ok; c++) {
			int p = c; float best = std::fabs(A[c * 8 + c]);
			for (int r = c + 1; r < 4; r++) if (std::fabs(A[r * 8 + c]) > best) { best = std::fabs(A[r * 8 + c]); p = r; }
			if (best < 1e-12f) { ok = false; break; }
			if (p != c) for (int k = 0; k < 8; k++) { float tt = A[c * 8 + k]; A[c * 8 + k] = A[p * 8 + k]; A[p * 8 + k] = tt; }
			float d = 1.f / A[c * 8 + c];
			for (int k = 0; k < 8; k++) A[c * 8 + k] *= d;
			for (int r = 0; r < 4; r++) if (r != c) {
				float f = A[r * 8 + c];
				if (f != 0.f) for (int k = 0; k < 8; k++) { volatile float pr = f * A[c * 8 + k]; A[r * 8 + k] -= pr; }
			}
		}
		if (ok) { float* o = (float*)vm.arrData(a[1]); for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) o[i * 4 + j] = A[i * 8 + 4 + j]; }
		a[0] = ok ? 1 : 0; })
	NAT("javax/microedition/m3g/Graphics3D.axpy0([F[FF)V", {
		float* o = (float*)vm.arrData(a[0]); const float* s = (const float*)vm.arrData(a[1]); float w = F(a[2]);
		int n = std::min(vm.arrLen(a[0]), vm.arrLen(a[1]));
		for (int i = 0; i < n; i++) o[i] += s[i] * w; })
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
		Defer deferGuard(c);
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

	// ---- Mascot Capsule v3 ----
	// skin0(ov, sv, on, sn, bcount, bparent, bmat, act): bone hierarchy skinning of vertices and normals
	NAT("com/mascotcapsule/micro3d/v3/Rast.skin0([F[F[F[F[I[I[F[F)V", {
		const float* ov = (const float*)vm.arrData(a[0]); float* sv = (float*)vm.arrData(a[1]);
		const float* on = a[2] ? (const float*)vm.arrData(a[2]) : nullptr; float* sn = a[3] ? (float*)vm.arrData(a[3]) : nullptr;
		const int* bc = (const int*)vm.arrData(a[4]); const int* bp = (const int*)vm.arrData(a[5]);
		const float* bm = (const float*)vm.arrData(a[6]); const float* act = a[7] ? (const float*)vm.arrData(a[7]) : nullptr;
		int nb = vm.arrLen(a[4]), nact = act ? vm.arrLen(a[7]) / 12 : 0, nv = vm.arrLen(a[0]) / 3;
		std::vector<float> tm((size_t)nb * 12);
		auto mul = [](const float* l, const float* r, float* o) {
			float t[12];
			for (int i = 0; i < 3; i++) {
				t[i * 4] = l[i * 4] * r[0] + l[i * 4 + 1] * r[4] + l[i * 4 + 2] * r[8];
				t[i * 4 + 1] = l[i * 4] * r[1] + l[i * 4 + 1] * r[5] + l[i * 4 + 2] * r[9];
				t[i * 4 + 2] = l[i * 4] * r[2] + l[i * 4 + 1] * r[6] + l[i * 4 + 2] * r[10];
				t[i * 4 + 3] = l[i * 4] * r[3] + l[i * 4 + 1] * r[7] + l[i * 4 + 2] * r[11] + l[i * 4 + 3];
			}
			memcpy(o, t, sizeof t);
		};
		int v = 0;
		for (int i = 0; i < nb; i++) {
			float* m = &tm[(size_t)i * 12];
			if (bp[i] < 0 || bp[i] >= i) memcpy(m, bm + i * 12, 48); else mul(&tm[(size_t)bp[i] * 12], bm + i * 12, m);
			if (i < nact) mul(m, act + i * 12, m);
			for (int j = 0; j < bc[i] && v < nv; j++, v++) {
				float x = ov[v * 3], y = ov[v * 3 + 1], z = ov[v * 3 + 2];
				sv[v * 3] = x * m[0] + y * m[1] + z * m[2] + m[3];
				sv[v * 3 + 1] = x * m[4] + y * m[5] + z * m[6] + m[7];
				sv[v * 3 + 2] = x * m[8] + y * m[9] + z * m[10] + m[11];
				if (on && sn) {
					x = on[v * 3]; y = on[v * 3 + 1]; z = on[v * 3 + 2];
					sn[v * 3] = x * m[0] + y * m[1] + z * m[2]; sn[v * 3 + 1] = x * m[4] + y * m[5] + z * m[6]; sn[v * 3 + 2] = x * m[8] + y * m[9] + z * m[10];
				}
			}
		}
		for (; v < nv; v++) { sv[v * 3] = ov[v * 3]; sv[v * 3 + 1] = ov[v * 3 + 1]; sv[v * 3 + 2] = ov[v * 3 + 2]; if (on && sn) { sn[v * 3] = on[v * 3]; sn[v * 3 + 1] = on[v * 3 + 1]; sn[v * 3 + 2] = on[v * 3 + 2]; } } })
	NAT("com/mascotcapsule/micro3d/v3/Rast.clearZ0([FII)V", {
		float* z = (float*)vm.arrData(a[0]); int n = std::min((int)a[2], vm.arrLen(a[0]));
		for (int i = 0; i < n; i++) z[i] = 1.0f; })
	// draw0(pix, zb, ip, fp, sv, sn, tri, uv, tflag, tcol, tpat, texA, texO)
	NAT("com/mascotcapsule/micro3d/v3/Rast.draw0([I[F[I[F[F[F[I[F[I[I[I[Ljava/lang/Object;[Ljava/lang/Object;)V", {
		if (!a[0] || !a[2] || !a[3] || !a[4] || !a[6] || !a[7] || !a[8] || !a[9] || !a[10]) return;
		int* ip = (int*)vm.arrData(a[2]); const float* fp = (const float*)vm.arrData(a[3]);
		const float* sv = (const float*)vm.arrData(a[4]); const float* sn = a[5] ? (const float*)vm.arrData(a[5]) : nullptr;
		const int* tri = (const int*)vm.arrData(a[6]); const float* uv = (const float*)vm.arrData(a[7]);
		const int* tflag = (const int*)vm.arrData(a[8]); const int* tcol = (const int*)vm.arrData(a[9]); const int* tpat = (const int*)vm.arrData(a[10]);
		const u4* texA = a[11] ? (const u4*)vm.arrData(a[11]) : nullptr; const u4* texO = a[12] ? (const u4*)vm.arrData(a[12]) : nullptr;
		int nv = vm.arrLen(a[4]) / 3, ntri = ip[12];
		if (ntri > vm.arrLen(a[8])) ntri = vm.arrLen(a[8]);
		Ctx c{};
		c.pix = (u4*)vm.arrData(a[0]); c.zb = a[1] ? (float*)vm.arrData(a[1]) : nullptr;
		c.pw = ip[0]; c.ph = ip[1]; c.vx = 0; c.vy = 0; c.vw = c.pw; c.vh = c.ph;
		c.cx0 = std::max(0, ip[2]); c.cy0 = std::max(0, ip[3]); c.cx1 = std::min(c.pw, ip[4]); c.cy1 = std::min(c.ph, ip[5]);
		if (c.cx0 >= c.cx1 || c.cy0 >= c.cy1 || nv <= 0) return;
		int pass = ip[6], lit = ip[7], toon = ip[8], pattern = ip[13], semi = ip[14];
		int ipc[16] = {0}; ipc[11] = 1; c.ip = ipc;
		Defer deferGuard(c);
		c.ztest = c.zb ? 1 : 0; c.zwrite = pass == 0; c.cmask = 0xF; c.tfmt = 4; c.tfunc = 1; c.wrapS = c.wrapT = 1; c.tfilter = 0;
		float persp = fp[12], sxs = fp[13], sys = fp[14], cxs = fp[15], cys = fp[16], nr = fp[17], fr = fp[18];
		float lx = fp[19], ly = fp[20], lz = fp[21], dI = fp[22], aI = fp[23];
		float kx = 2.f / c.pw, ky = 2.f / c.ph, bx = 2.f * cxs / c.pw - 1.f, by = 2.f * cys / c.ph - 1.f;
		const u4* sphTex = nullptr;
		if (ip[17] && texO) { u4 sref = ((const u4*)texO)[15]; if (sref && ip[31] > 0 && ip[47] > 0 && vm.arrLen(sref) >= ip[31] * ip[47]) sphTex = (const u4*)vm.arrData(sref); }
		struct PV { float x, y, z, w, lt, sr, sg, sb; };
		std::vector<PV> pv((size_t)nv);
		for (int i = 0; i < nv; i++) {
			float x = sv[i * 3], y = sv[i * 3 + 1], z = sv[i * 3 + 2];
			float xv = fp[0] * x + fp[1] * y + fp[2] * z + fp[3], yv = fp[4] * x + fp[5] * y + fp[6] * z + fp[7], zv = fp[8] * x + fp[9] * y + fp[10] * z + fp[11];
			PV& o = pv[i];
			if (persp != 0) { o.w = zv; o.x = bx * zv + xv * sxs * kx; o.y = -(by * zv + yv * sys * ky); o.z = (fr + nr) / (fr - nr) * zv - 2.f * fr * nr / (fr - nr); }
			else {
				o.w = 1.f; o.x = bx + xv * sxs * kx; o.y = -(by + yv * sys * ky);
				if (fp[24] != 0) o.z = zv > nr ? (fr + nr) / (fr - nr) - 2.f * fr * nr / ((fr - nr) * zv) : -1.f; else o.z = zv / 65536.f;
			}
			o.lt = 1.f; o.sr = o.sg = o.sb = 0.f;
			if ((lit || sphTex) && sn) {
				float nx = fp[0] * sn[i * 3] + fp[1] * sn[i * 3 + 1] + fp[2] * sn[i * 3 + 2], ny = fp[4] * sn[i * 3] + fp[5] * sn[i * 3 + 1] + fp[6] * sn[i * 3 + 2], nz = fp[8] * sn[i * 3] + fp[9] * sn[i * 3 + 1] + fp[10] * sn[i * 3 + 2];
				float l = vlen(nx, ny, nz); if (l > 1e-8f) { nx /= l; ny /= l; nz /= l; }
				if (lit) {
					float lam = nx * lx + ny * ly + nz * lz; if (lam < 0) lam = 0;
					float li = aI + dI * lam; if (li > 1.f) li = 1.f;
					if (toon) li = li < ip[9] / 255.f ? ip[11] / 255.f : ip[10] / 255.f;
					o.lt = li;
				}
				if (sphTex) {
					int su = (int)(nx * 32.f + 32.f), svv = (int)(ny * 32.f + 32.f);
					int sw = ip[31], sh = ip[47];
					su = std::max(0, std::min(sw - 1, su)); svv = std::max(0, std::min(sh - 1, svv));
					u4 px = sphTex[svv * sw + su];
					o.sr = ((px >> 16) & 255) / 255.f; o.sg = ((px >> 8) & 255) / 255.f; o.sb = (px & 255) / 255.f;
				}
			}
		}
		for (int t = 0; t < ntri; t++) {
			int tf = tflag[t];
			if ((tpat[t] & pattern) != tpat[t]) continue;
			int bm = (tf >> 1) & 3;
			bool blended = bm != 0 && semi;
			if ((pass == 1) != blended) continue;
			int i0 = tri[t * 3], i1 = tri[t * 3 + 1], i2 = tri[t * 3 + 2];
			if (i0 < 0 || i1 < 0 || i2 < 0 || i0 >= nv || i1 >= nv || i2 >= nv) continue;
			bool isCol = (tf & 64) != 0, lt = (tf & 16) != 0;
			int face = (tf >> 8) & 15, slot = ip[48 + face];
			c.tex = nullptr;
			if (!isCol) {
				if (slot < 0 || slot >= 16 || !texA || !texO) continue;
				u4 ra = ((const u4*)texA)[slot], ro = ((const u4*)texO)[slot];
				u4 ref = (tf & 1) ? ra : ro;
				if (!ref) continue;
				c.tw = ip[16 + slot]; c.th = ip[32 + slot];
				if (c.tw <= 0 || c.th <= 0 || vm.arrLen(ref) < c.tw * c.th) continue;
				c.tex = (const u4*)vm.arrData(ref);
			}
			c.athr = (!isCol && (tf & 1)) ? 1 : 0;
			ipc[10] = (tf & 8) ? 0 : 1;
			c.blend = blended ? (bm == 1 ? 1 : bm == 2 ? 2 : 5) : 0;
			float al = (blended && bm == 1) ? 0.5f : 1.f;
			int ids[3] = {i0, i1, i2}; Vtx v[3];
			for (int k = 0; k < 3; k++) {
				const PV& p = pv[ids[k]]; Vtx& o = v[k];
				o.x = p.x; o.y = p.y; o.z = p.z; o.w = p.w; o.fd = 0; o.a = al;
				float l = (lit && lt) ? p.lt : 1.f; float ar = 0, ag = 0, ab = 0; if (sphTex && (tf & 32)) { ar = p.sr; ag = p.sg; ab = p.sb; }
				if (isCol) { int cc = tcol[t]; o.r = std::min(1.f, ((cc >> 16) & 255) / 255.f * l + ar); o.g = std::min(1.f, ((cc >> 8) & 255) / 255.f * l + ag); o.b = std::min(1.f, (cc & 255) / 255.f * l + ab); o.s = o.t = 0; }
				else { o.r = std::min(1.f, l + ar); o.g = std::min(1.f, l + ag); o.b = std::min(1.f, l + ab); o.s = uv[t * 6 + k * 2] / c.tw; o.t = uv[t * 6 + k * 2 + 1] / c.th; }
			}
			drawTri(c, v[0], v[1], v[2], false);
		} })
}

}  // namespace jvm

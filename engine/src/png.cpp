// Minimal PNG decoder (non-interlaced, all colour types/bit depths) -> ARGB.
#include "vm.h"
#include <zlib.h>

namespace jvm {

static u4 be32(const u1* p) { return ((u4)p[0] << 24) | (p[1] << 16) | (p[2] << 8) | p[3]; }

bool decodePng(const u1* d, size_t n, int& W, int& H, std::vector<u4>& out) {
	static const u1 sig[8] = {0x89, 'P', 'N', 'G', 13, 10, 26, 10};
	if (n < 33 || memcmp(d, sig, 8)) return false;
	size_t p = 8; int depth = 0, ctype = 0, interlace = 0;
	std::vector<u1> idat, plte, trns;
	W = H = 0;
	while (p + 12 <= n) {
		u4 len = be32(d + p); const u1* t = d + p + 4; const u1* body = d + p + 8;
		if (p + 12 + (size_t)len > n) break;
		if (!memcmp(t, "IHDR", 4) && len >= 13) { W = be32(body); H = be32(body + 4); depth = body[8]; ctype = body[9]; interlace = body[12]; }
		else if (!memcmp(t, "PLTE", 4)) plte.assign(body, body + len);
		else if (!memcmp(t, "tRNS", 4)) trns.assign(body, body + len);
		else if (!memcmp(t, "IDAT", 4)) idat.insert(idat.end(), body, body + len);
		else if (!memcmp(t, "IEND", 4)) break;
		p += 12 + len;
	}
	if (W <= 0 || H <= 0 || W > 4096 || H > 4096 || interlace) return false;
	int ch = ctype == 0 ? 1 : ctype == 2 ? 3 : ctype == 3 ? 1 : ctype == 4 ? 2 : ctype == 6 ? 4 : 0;
	if (!ch) return false;
	size_t bpp = std::max<size_t>(1, (size_t)ch * depth / 8);
	size_t stride = ((size_t)W * ch * depth + 7) / 8;
	std::vector<u1> raw((stride + 1) * H);
	uLongf rl = raw.size();
	if (uncompress(raw.data(), &rl, idat.data(), idat.size()) != Z_OK || rl != raw.size()) return false;
	std::vector<u1> img(stride * H);
	for (int y = 0; y < H; y++) {
		u1 f = raw[y * (stride + 1)]; const u1* s = &raw[y * (stride + 1) + 1];
		u1* cur = &img[y * stride]; const u1* up = y ? &img[(y - 1) * stride] : nullptr;
		for (size_t i = 0; i < stride; i++) {
			int a = i >= bpp ? cur[i - bpp] : 0, b = up ? up[i] : 0, c = (up && i >= bpp) ? up[i - bpp] : 0, v = s[i];
			switch (f) {
				case 1: v += a; break; case 2: v += b; break; case 3: v += (a + b) / 2; break;
				case 4: { int pp = a + b - c, pa = abs(pp - a), pb = abs(pp - b), pc = abs(pp - c); v += (pa <= pb && pa <= pc) ? a : (pb <= pc ? b : c); break; }
			}
			cur[i] = (u1)v;
		}
	}
	out.assign((size_t)W * H, 0);
	auto sample = [&](const u1* row, int idx) -> int {  // idx-th sample in row
		if (depth == 8) return row[idx];
		if (depth == 16) return (row[idx * 2] << 8) | row[idx * 2 + 1];
		int per = 8 / depth, sh = 8 - depth * (idx % per + 1);
		return (row[idx / per] >> sh) & ((1 << depth) - 1);
	};
	int maxv = (1 << depth) - 1;
	auto to8 = [&](int v) { return depth == 16 ? v >> 8 : depth == 8 ? v : v * 255 / maxv; };
	for (int y = 0; y < H; y++) {
		const u1* row = &img[y * stride];
		for (int x = 0; x < W; x++) {
			u4 r, g, b, al = 255;
			if (ctype == 3) {
				int i = sample(row, x);
				r = i * 3 < (int)plte.size() ? plte[i * 3] : 0; g = i * 3 + 1 < (int)plte.size() ? plte[i * 3 + 1] : 0; b = i * 3 + 2 < (int)plte.size() ? plte[i * 3 + 2] : 0;
				if (i < (int)trns.size()) al = trns[i];
			} else if (ctype == 0 || ctype == 4) {
				int v = sample(row, x * ch); r = g = b = to8(v);
				if (ctype == 4) al = to8(sample(row, x * ch + 1));
				else if (trns.size() >= 2 && v == ((trns[0] << 8) | trns[1])) al = 0;
			} else {
				int R = sample(row, x * ch), G = sample(row, x * ch + 1), B = sample(row, x * ch + 2);
				r = to8(R); g = to8(G); b = to8(B);
				if (ctype == 6) al = to8(sample(row, x * ch + 3));
				else if (trns.size() >= 6 && R == ((trns[0] << 8) | trns[1]) && G == ((trns[2] << 8) | trns[3]) && B == ((trns[4] << 8) | trns[5])) al = 0;
			}
			out[(size_t)y * W + x] = (al << 24) | (r << 16) | (g << 8) | b;
		}
	}
	return true;
}

}  // namespace jvm

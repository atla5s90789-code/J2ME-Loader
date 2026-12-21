// MIDP natives: software rasteriser, text, images, events, RMS persistence, audio hooks.
#include <algorithm>
#include "vm.h"
#include <cmath>
#include <map>

namespace jvm {

#define NAT(key, ...) vm.registerNative(key, [](VM& vm, Thread& t, u4* a) { (void)vm; (void)t; (void)a; __VA_ARGS__ });
#define I(n) ((i4)a[n])

struct Clip { int x0, y0, x1, y1; };

static inline void blend(u4* d, u4 s) {
	u4 sa = s >> 24;
	if (sa == 255) { *d = s; return; }
	if (sa == 0) return;
	u4 dv = *d, da = dv >> 24, ia = 255 - sa;
	u4 oa = sa + da * ia / 255;
	u4 r = (((s >> 16) & 255) * sa + ((dv >> 16) & 255) * ia) / 255;
	u4 g = (((s >> 8) & 255) * sa + ((dv >> 8) & 255) * ia) / 255;
	u4 b = ((s & 255) * sa + (dv & 255) * ia) / 255;
	*d = (oa << 24) | (r << 16) | (g << 8) | b;
}

static void fillRect(u4* p, int pw, Clip c, u4 col, int x, int y, int w, int h) {
	int x0 = std::max(x, c.x0), y0 = std::max(y, c.y0), x1 = std::min(x + w, c.x1), y1 = std::min(y + h, c.y1);
	for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) blend(&p[j * pw + i], col);
}

static inline void plot(u4* p, int pw, Clip c, u4 col, int x, int y) {
	if (x >= c.x0 && x < c.x1 && y >= c.y0 && y < c.y1) blend(&p[y * pw + x], col);
}

static void drawLine(u4* p, int pw, Clip c, u4 col, int x1, int y1, int x2, int y2, bool dotted) {
	int dx = abs(x2 - x1), dy = -abs(y2 - y1), sx = x1 < x2 ? 1 : -1, sy = y1 < y2 ? 1 : -1, err = dx + dy, n = 0;
	for (;;) {
		if (!dotted || !(n & 1)) plot(p, pw, c, col, x1, y1);
		n++;
		if (x1 == x2 && y1 == y2) break;
		int e2 = 2 * err;
		if (e2 >= dy) { err += dy; x1 += sx; }
		if (e2 <= dx) { err += dx; y1 += sy; }
	}
}

static int insetAt(int y, int w, int h, int rx, int ry) {  // left inset of row y of a rounded rect
	rx = std::min(rx, w / 2); ry = std::min(ry, h / 2);
	if (rx <= 0 || ry <= 0) return 0;
	int d = -1;
	if (y < ry) d = ry - y; else if (y >= h - ry) d = y - (h - ry) + 1;
	if (d < 0) return 0;
	double dy = (d - 0.5) / ry;
	return (int)lround(rx - rx * sqrt(std::max(0.0, 1.0 - dy * dy)));
}

static void roundRect(u4* p, int pw, Clip c, u4 col, int x, int y, int w, int h, int aw, int ah, bool fill) {
	if (!fill) { w++; h++; }
	int rx = aw / 2, ry = ah / 2;
	for (int j = 0; j < h; j++) {
		int o = insetAt(j, w, h, rx, ry);
		if (fill || j == 0 || j == h - 1) { fillRect(p, pw, c, col, x + o, y + j, w - 2 * o, 1); continue; }
		int in = 1 + insetAt(j - 1, w - 2, h - 2, rx, ry);
		if (in >= w - 1 - in) { fillRect(p, pw, c, col, x + o, y + j, w - 2 * o, 1); continue; }
		fillRect(p, pw, c, col, x + o, y + j, std::max(1, in - o), 1);
		fillRect(p, pw, c, col, x + w - in, y + j, std::max(1, in - o), 1);
	}
}

static void drawImage(u4* p, int pw, Clip c, const u4* s, int sw, int sx, int sy, int w, int h, int dx, int dy, int tr) {
	int dw = (tr & 4) ? h : w, dh = (tr & 4) ? w : h;
	int u0 = std::max(0, c.x0 - dx), v0 = std::max(0, c.y0 - dy), u1 = std::min(dw, c.x1 - dx), v1 = std::min(dh, c.y1 - dy);
	for (int v = v0; v < v1; v++) {
		u4* drow = p + (size_t)(dy + v) * pw + dx;
		for (int u = u0; u < u1; u++) {
			int i, j;
			switch (tr) {
				case 0: i = u; j = v; break;
				case 1: i = u; j = h - 1 - v; break;
				case 2: i = w - 1 - u; j = v; break;
				case 3: i = w - 1 - u; j = h - 1 - v; break;
				case 4: i = v; j = u; break;
				case 5: i = v; j = h - 1 - u; break;
				case 6: i = w - 1 - v; j = u; break;
				default: i = w - 1 - v; j = h - 1 - u; break;
			}
			blend(&drow[u], s[(size_t)(sy + j) * sw + sx + i]);
		}
	}
}

static int advanceOf(VM& vm, u2 ch, int px, bool bold) {
	if (vm.host.glyph) { Glyph g; if (vm.host.glyph(ch, px, bold, g)) return g.adv; }
	return ch < 0x80 ? std::max(1, px / 2) : px;
}

static void drawGlyphs(VM& vm, u4* p, int pw, Clip c, u4 col, const u2* s, int len, int x, int y, int px, bool bold) {
	for (int k = 0; k < len; k++) {
		u2 ch = s[k];
		Glyph g;
		if (vm.host.glyph && vm.host.glyph(ch, px, bold, g)) {
			for (int j = 0; j < g.h; j++) for (int i = 0; i < g.w; i++) {
				u4 al = g.a[(size_t)j * g.w + i];
				if (!al) continue;
				u4 sc = (((col >> 24) * al / 255) << 24) | (col & 0xFFFFFF);
				plot(p, pw, c, sc, x + g.bx + i, y + (px - 1) - g.by + j);
			}
			x += g.adv;
		} else {  // fallback: hollow box so text is visibly present
			int adv = ch < 0x80 ? std::max(1, px / 2) : px;
			if (ch > 32) {
				int bw = adv - 2, bh = px - 2;
				fillRect(p, pw, c, col, x + 1, y + 1, bw, 1); fillRect(p, pw, c, col, x + 1, y + bh, bw, 1);
				fillRect(p, pw, c, col, x + 1, y + 1, 1, bh); fillRect(p, pw, c, col, x + bw, y + 1, 1, bh);
			}
			x += adv;
		}
	}
}

static u4* arr(VM& vm, Ref r) { return (u4*)vm.arrData(r); }
static Clip clipOf(u4* a, int i, int pw, int ph, VM& vm, Ref pix) {
	(void)pw; (void)ph; (void)vm; (void)pix;
	return Clip{(i4)a[i], (i4)a[i + 1], (i4)a[i + 2], (i4)a[i + 3]};
}

void registerM3gNatives(VM& vm);
void registerMidpNatives(VM& vm) {
	registerM3gNatives(vm);
	NAT("java/lang/Throwable.fill0()Ljava/lang/String;", { a[0] = vm.newString(vm.traceOf(t, true)); })
	NAT("javax/microedition/lcdui/Graphics.fill0([IIIIIIIIIII)V", {
		fillRect(arr(vm, a[0]), I(1), clipOf(a, 2, 0, 0, vm, 0), a[6], I(7), I(8), I(9), I(10)); })
	NAT("javax/microedition/lcdui/Graphics.line0([IIIIIIIIIIII)V", {
		drawLine(arr(vm, a[0]), I(1), clipOf(a, 2, 0, 0, vm, 0), a[6], I(7), I(8), I(9), I(10), I(11) != 0); })
	NAT("javax/microedition/lcdui/Graphics.round0([IIIIIIIIIIIIII)V", {
		roundRect(arr(vm, a[0]), I(1), clipOf(a, 2, 0, 0, vm, 0), a[6], I(7), I(8), I(9), I(10), I(11), I(12), I(13) != 0); })
	NAT("javax/microedition/lcdui/Graphics.image0([IIIIII[IIIIIIIII)V", {
		drawImage(arr(vm, a[0]), I(1), clipOf(a, 2, 0, 0, vm, 0), arr(vm, a[6]), I(7), I(8), I(9), I(10), I(11), I(12), I(13), I(14)); })
	// HD mode: image blit between surfaces with different device-pixel scales (ds = destination, ss = source), nearest sampling.
	// Offsets sx,sy,w,h,dx,dy and sw are logical; the clip and the destination row stride (pw) are in device pixels.
	NAT("javax/microedition/lcdui/Graphics.imageS0([IIIIII[IIIIIIIIIII)V", {
		u4* p = arr(vm, a[0]); int pw = I(1); Clip c = clipOf(a, 2, 0, 0, vm, 0);
		const u4* sp = arr(vm, a[6]); int sw = I(7), sx = I(8), sy = I(9), w = I(10), h = I(11), dx = I(12), dy = I(13), tr = I(14), ds = I(15), ss = I(16);
		if (ds < 1 || ss < 1 || w <= 0 || h <= 0) return;
		int dw = (tr & 4) ? h : w, dh = (tr & 4) ? w : h;
		i8 sstride = (i8)sw * ss; i4 slen = vm.arrLen(a[6]);
		int X0 = std::max(c.x0, dx * ds), Y0 = std::max(c.y0, dy * ds), X1 = std::min(c.x1, (dx + dw) * ds), Y1 = std::min(c.y1, (dy + dh) * ds);
		if (X1 <= X0 || Y1 <= Y0) return;
		bool fi = tr == 2 || tr == 3 || tr == 6 || tr == 7, fj = tr == 1 || tr == 3 || tr == 5 || tr == 7, swp = (tr & 4) != 0;
		// The source index separates into a part that depends only on X and a part that depends only on Y: idx = ax[X] + by[Y].
		static thread_local std::vector<i8> ax, by;
		ax.resize(X1 - X0); by.resize(Y1 - Y0);
		auto srcCol = [&](int pos, int fpos, bool flip, int span) -> i8 { int i = pos; int f = fpos; if (flip) { i = span - 1 - i; f = ds - 1 - f; } return (i8)(sx + i) * ss + (i8)f * ss / ds; };
		auto srcRow = [&](int pos, int fpos, bool flip, int span) -> i8 { int i = pos; int f = fpos; if (flip) { i = span - 1 - i; f = ds - 1 - f; } return ((i8)(sy + i) * ss + (i8)f * ss / ds) * sstride; };
		bool ok = true;
		for (int X = X0; X < X1; X++) {
			int off = X - dx * ds, u = off / ds, fu = off % ds;
			ax[X - X0] = swp ? srcRow(u, fu, fj, h) : srcCol(u, fu, fi, w);
		}
		for (int Y = Y0; Y < Y1; Y++) {
			int off = Y - dy * ds, v = off / ds, fv = off % ds;
			by[Y - Y0] = swp ? srcCol(v, fv, fi, w) : srcRow(v, fv, fj, h);
		}
		// every index must stay inside the source array (checked on the extremes, which is enough because both parts are monotonic up to the flip)
		i8 mnA = ax[0], mxA = ax[0], mnB = by[0], mxB = by[0];
		for (size_t q = 1; q < ax.size(); q++) { mnA = std::min(mnA, ax[q]); mxA = std::max(mxA, ax[q]); }
		for (size_t q = 1; q < by.size(); q++) { mnB = std::min(mnB, by[q]); mxB = std::max(mxB, by[q]); }
		if (mnA + mnB < 0 || mxA + mxB >= slen) ok = false;
		for (int Y = Y0; Y < Y1; Y++) {
			u4* drow = p + (size_t)Y * pw;
			i8 b = by[Y - Y0];
			if (ok) {
				for (int X = X0; X < X1; X++) {
					u4 sp1 = sp[ax[X - X0] + b];
					u4 al = sp1 >> 24;
					if (al == 255) drow[X] = sp1; else if (al) blend(&drow[X], sp1);
				}
			} else {
				for (int X = X0; X < X1; X++) { i8 idx = ax[X - X0] + b; if (idx < 0 || idx >= slen) continue; blend(&drow[X], sp[idx]); }
			}
		} })
	NAT("javax/microedition/lcdui/Graphics.rgbS0([IIIIII[IIIIIIIII)V", {
		u4* p = arr(vm, a[0]); int pw = I(1); Clip c = clipOf(a, 2, 0, 0, vm, 0);
		u4* sp = arr(vm, a[6]); int off = I(7), scan = I(8), x = I(9), y = I(10), w = I(11), h = I(12); bool al = I(13); int ds = I(14);
		i4 slen = vm.arrLen(a[6]);
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			i8 idx = (i8)off + (i8)j * scan + i;
			if (idx < 0 || idx >= slen) continue;
			u4 px = sp[idx]; if (!al) px |= 0xFF000000;
			for (int q = 0; q < ds; q++) for (int r = 0; r < ds; r++) plot(p, pw, c, px, (x + i) * ds + r, (y + j) * ds + q);
		} })
	NAT("javax/microedition/lcdui/Graphics.rgb0([IIIIII[IIIIIIII)V", {
		u4* p = arr(vm, a[0]); int pw = I(1); Clip c = clipOf(a, 2, 0, 0, vm, 0);
		u4* s = arr(vm, a[6]); int off = I(7), scan = I(8), x = I(9), y = I(10), w = I(11), h = I(12); bool al = I(13);
		i4 slen = vm.arrLen(a[6]);
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			i8 idx = (i8)off + (i8)j * scan + i;
			if (idx < 0 || idx >= slen) continue;
			u4 px = s[idx]; if (!al) px |= 0xFF000000;
			plot(p, pw, c, px, x + i, y + j);
		} })
	NAT("javax/microedition/lcdui/Graphics.text0([IIIIIIILjava/lang/String;IIIIII)V", {
		Ref str = a[7]; Ref chars = *vm.fieldPtr(str, vm.strValueSlot);
		int off = I(8), len = I(9);
		drawGlyphs(vm, arr(vm, a[0]), I(1), clipOf(a, 2, 0, 0, vm, 0), a[6], (const u2*)vm.arrData(chars) + off, len, I(10), I(11), I(12), I(13) != 0); })
	// text capture + translation: returns the replacement string, or null when the text is unchanged
	NAT("javax/microedition/lcdui/Graphics.tr0(Ljava/lang/String;Z)Ljava/lang/String;", {
		TextHook& th = vm.text; Ref s = a[0]; bool cap = a[1] != 0; a[0] = 0;
		if (!s) return;
		Ref arr = *vm.fieldPtr(s, vm.strValueSlot); int n = (int)*vm.fieldPtr(s, vm.strCountSlot);
		if (!arr || n <= 0) return;
		std::u16string rep;
		if (th.process((const char16_t*)vm.arrData(arr), (size_t)n, cap, rep, true)) a[0] = vm.newStringUtf16((const u2*)rep.data(), (int)rep.size()); })
	// same for strings created from char arrays / decoded bytes (games that draw with bitmap fonts never call drawString)
	NAT("java/lang/String.tr1(Ljava/lang/String;)Ljava/lang/String;", {
		TextHook& th = vm.text; Ref s = a[0]; a[0] = 0;
		if (!s || (!th.apply && !th.capture)) return;
		Ref arr = *vm.fieldPtr(s, vm.strValueSlot); int n = (int)*vm.fieldPtr(s, vm.strCountSlot);
		if (!arr || n <= 0) return;
		std::u16string rep;
		if (th.process((const char16_t*)vm.arrData(arr), (size_t)n, true, rep)) a[0] = vm.newStringUtf16((const u2*)rep.data(), (int)rep.size()); })
	NAT("javax/microedition/lcdui/Font.advance0(IZC)I", { a[0] = advanceOf(vm, (u2)a[2], I(0), a[1] != 0); })
	NAT("javax/microedition/lcdui/Image.decode0([BII)[I", {
		const u1* d = vm.arrData(a[0]) + I(1); int n = I(2), w = 0, h = 0; std::vector<u4> px;
		bool ok = decodePng(d, n, w, h, px);
		if (!ok && vm.host.decodeImage) ok = vm.host.decodeImage(d, n, w, h, px);
		if (!ok) { a[0] = 0; return; }
		Ref r = vm.allocArray(vm.arrayClassFor(nullptr, AT_INT), 2 + w * h);
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		u4* o = arr(vm, r); o[0] = w; o[1] = h; memcpy(o + 2, px.data(), (size_t)w * h * 4); a[0] = r; })
	NAT("javax/microedition/lcdui/Display.poll0([I)Z", {
		int ev[3] = {0, 0, 0};
		if (vm.host.pollEvent && vm.host.pollEvent(ev)) { u4* o = arr(vm, a[0]); o[0] = ev[0]; o[1] = ev[1]; o[2] = ev[2]; a[0] = 1; } else a[0] = 0; })
	NAT("javax/microedition/lcdui/Display.flush0([III)V", {
		vm.frames++;
		if (vm.host.onFlush) vm.host.onFlush(arr(vm, a[0]), I(1), I(2)); })
	NAT("javax/microedition/lcdui/Display.prompt0(Ljava/lang/String;Ljava/lang/String;II)Ljava/lang/String;", {
		std::string out;
		if (vm.host.prompt && vm.host.prompt(vm.stringToUtf8(a[0]), vm.stringToUtf8(a[1]), I(2), I(3), out)) a[0] = vm.newString(out); else a[0] = 0; })
	NAT("javax/microedition/lcdui/Display.prop0(I)I", { a[0] = vm.host.screenProp ? vm.host.screenProp(I(0)) : 0; })
	NAT("jvm/Boot.appProperty0(Ljava/lang/String;)Ljava/lang/String;", {
		bool f = false; std::string v;
		if (a[0] && vm.host.getProperty) v = vm.host.getProperty("app:" + vm.stringToUtf8(a[0]), f);
		a[0] = f ? vm.newString(v) : 0; })
	NAT("jvm/Boot.exit0(I)V", { vm.log(2, "game requested exit (notifyDestroyed/System.exit) code=%d", (int)I(0)); if (vm.host.onExit) vm.host.onExit(I(0)); vm.exitRequested = true; })
	// ---- RMS
	NAT("javax/microedition/rms/RecordStore.load0(Ljava/lang/String;)[B", {
		std::vector<u1> d;
		if (!vm.host.rmsLoad || !vm.host.rmsLoad(vm.stringToUtf8(a[0]), d)) { a[0] = 0; return; }
		Ref r = vm.allocArray(vm.arrayClassFor(nullptr, AT_BYTE), (i4)d.size());
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		memcpy(vm.arrData(r), d.data(), d.size()); a[0] = r; })
	NAT("javax/microedition/rms/RecordStore.save0(Ljava/lang/String;[B)V", {
		std::vector<u1> d(vm.arrData(a[1]), vm.arrData(a[1]) + vm.arrLen(a[1]));
		if (vm.host.rmsSave) vm.host.rmsSave(vm.stringToUtf8(a[0]), d); })
	NAT("javax/microedition/rms/RecordStore.gen0()I", { a[0] = (u4)vm.rmsGen; })
	NAT("javax/microedition/rms/RecordStore.delete0(Ljava/lang/String;)V", { if (vm.host.rmsDelete) vm.host.rmsDelete(vm.stringToUtf8(a[0])); })
	NAT("javax/microedition/rms/RecordStore.list0()[Ljava/lang/String;", {
		std::vector<std::string> l; if (vm.host.rmsList) l = vm.host.rmsList();
		if (l.empty()) { a[0] = 0; return; }
		Ref r = vm.allocArray(vm.arrayClassOf("[Ljava/lang/String;"), (i4)l.size());
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		vm.pins.push_back(r);
		for (size_t i = 0; i < l.size(); i++) { Ref s = vm.newString(l[i]); ((u4*)vm.arrData(r))[i] = s; }
		vm.pins.pop_back(); a[0] = r; })
	// ---- generic platform bridge: jvm/Host.host0(op, in) -> reply bytes (null = unsupported); host1 also copies the reply into an int[]
	NAT("jvm/Host.host0(Ljava/lang/String;[B)[B", {
		std::vector<u1> in, out;
		if (a[1]) in.assign(vm.arrData(a[1]), vm.arrData(a[1]) + vm.arrLen(a[1]));
		bool ok = vm.host.hostCall && vm.host.hostCall(vm.stringToUtf8(a[0]), in, out);
		if (!ok) { a[0] = 0; return; }
		Ref r = vm.allocArray(vm.arrayClassFor(nullptr, AT_BYTE), (i4)out.size());
		if (!r) { vm.throwNew(t, "java/lang/OutOfMemoryError"); return; }
		if (!out.empty()) memcpy(vm.arrData(r), out.data(), out.size());
		a[0] = r; })
	NAT("jvm/Host.host1(Ljava/lang/String;[B[I)I", {
		std::vector<u1> in, out;
		if (a[1]) in.assign(vm.arrData(a[1]), vm.arrData(a[1]) + vm.arrLen(a[1]));
		bool ok = vm.host.hostCall && vm.host.hostCall(vm.stringToUtf8(a[0]), in, out);
		if (!ok || !a[2] || out.empty() || out[0] != 0) { a[0] = (u4)-1; return; }   // out[0] is the status byte
		size_t n = std::min(out.size() - 1, (size_t)vm.arrLen(a[2]) * 4);
		if (n) memcpy(vm.arrData(a[2]), out.data() + 1, n);
		a[0] = (u4)(i4)n; })
	// ---- audio (host side, not part of snapshots)
	NAT("javax/microedition/media/Manager.open0([BLjava/lang/String;)I", {
		std::vector<u1> d(vm.arrData(a[0]), vm.arrData(a[0]) + vm.arrLen(a[0]));
		a[0] = vm.host.audioOpen ? vm.host.audioOpen(d, a[1] ? vm.stringToUtf8(a[1]) : "") : -1; })
	NAT("javax/microedition/media/Manager.play0(II)V", { if (vm.host.audioPlay) vm.host.audioPlay(I(0), I(1)); })
	NAT("javax/microedition/media/Manager.stop0(I)V", { if (vm.host.audioStop) vm.host.audioStop(I(0)); })
	NAT("javax/microedition/media/Manager.close0(I)V", { if (vm.host.audioClose) vm.host.audioClose(I(0)); })
	NAT("javax/microedition/media/Manager.volume0(II)V", { if (vm.host.audioVolume) vm.host.audioVolume(I(0), I(1)); })
	NAT("javax/microedition/media/Manager.playing0(I)Z", { a[0] = vm.host.audioPlaying ? vm.host.audioPlaying(I(0)) : false; })
}

}  // namespace jvm

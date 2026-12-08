package com.nokia.mid.ui;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
class DirectGraphicsImpl implements DirectGraphics {
	private final Graphics g;
	DirectGraphicsImpl(Graphics g) { this.g = g; }
	public void setARGBColor(int argb) { g._setArgb(argb); }
	public int getAlphaComponent() { return g._argb() >>> 24; }
	public int getNativePixelFormat() { return TYPE_INT_8888_ARGB; }
	private static int trans(int m) {
		boolean fh = (m & FLIP_HORIZONTAL) != 0, fv = (m & FLIP_VERTICAL) != 0; int rot = m & 0xFF;
		if (fv) { fh = !fh; rot = (rot + 180) % 360; }
		int cw = rot == 90 ? 270 : rot == 270 ? 90 : rot;   // Nokia rotates counter-clockwise
		if (!fh) return cw == 0 ? 0 : cw == 90 ? 5 : cw == 180 ? 3 : 6;
		return cw == 0 ? 2 : cw == 90 ? 7 : cw == 180 ? 1 : 4;
	}
	public void drawImage(Image img, int x, int y, int anchor, int manipulation) {
		g.drawRegion(img, 0, 0, img.getWidth(), img.getHeight(), trans(manipulation), x, y, anchor);
	}
	private void blit(int[] argb, int w, int h, int x, int y, int manipulation) {
		int t = trans(manipulation);
		if (t == 0) { g.drawRGB(argb, 0, w, x, y, w, h, true); return; }
		Image im = Image.createRGBImage(argb, w, h, true);
		g.drawRegion(im, 0, 0, w, h, t, x, y, Graphics.TOP | Graphics.LEFT);
	}
	private static int toArgb(int v, int fmt) {
		switch (fmt) {
			case TYPE_INT_8888_ARGB: return v;
			case TYPE_INT_888_RGB: return 0xFF000000 | v;
			case TYPE_USHORT_4444_ARGB: { int a = (v >> 12) & 15, r = (v >> 8) & 15, gg = (v >> 4) & 15, b = v & 15; return ((a * 17) << 24) | ((r * 17) << 16) | ((gg * 17) << 8) | (b * 17); }
			case TYPE_USHORT_565_RGB: { int r = (v >> 11) & 31, gg = (v >> 5) & 63, b = v & 31; return 0xFF000000 | ((r * 255 / 31) << 16) | ((gg * 255 / 63) << 8) | (b * 255 / 31); }
			case TYPE_USHORT_555_RGB: { int r = (v >> 10) & 31, gg = (v >> 5) & 31, b = v & 31; return 0xFF000000 | ((r * 255 / 31) << 16) | ((gg * 255 / 31) << 8) | (b * 255 / 31); }
			case TYPE_USHORT_1555_ARGB: { int a = (v >> 15) & 1, r = (v >> 10) & 31, gg = (v >> 5) & 31, b = v & 31; return (a * 255 << 24) | ((r * 255 / 31) << 16) | ((gg * 255 / 31) << 8) | (b * 255 / 31); }
			case TYPE_USHORT_444_RGB: { int r = (v >> 8) & 15, gg = (v >> 4) & 15, b = v & 15; return 0xFF000000 | ((r * 17) << 16) | ((gg * 17) << 8) | (b * 17); }
			default: return 0xFF000000 | v;
		}
	}
	public void drawPixels(int[] p, boolean tr, int off, int scan, int x, int y, int w, int h, int manip, int fmt) {
		int[] o = new int[w * h];
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) { int v = toArgb(p[off + j * scan + i], fmt); o[j * w + i] = tr ? v : v | 0xFF000000; }
		blit(o, w, h, x, y, manip);
	}
	public void drawPixels(short[] p, boolean tr, int off, int scan, int x, int y, int w, int h, int manip, int fmt) {
		int[] o = new int[w * h];
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) { int v = toArgb(p[off + j * scan + i] & 0xFFFF, fmt); o[j * w + i] = tr ? v : v | 0xFF000000; }
		blit(o, w, h, x, y, manip);
	}
	public void drawPixels(byte[] p, byte[] mask, int off, int scan, int x, int y, int w, int h, int manip, int fmt) {
		int[] o = new int[w * h];
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			int idx = off + j * scan + i, v;
			if (fmt == TYPE_BYTE_332_RGB) { int b = p[idx] & 255; v = 0xFF000000 | (((b >> 5) * 255 / 7) << 16) | ((((b >> 2) & 7) * 255 / 7) << 8) | ((b & 3) * 255 / 3); }
			else if (fmt == TYPE_BYTE_8_GRAY) { int b = p[idx] & 255; v = 0xFF000000 | b * 0x010101; }
			else { int bit = (p[(off + j * scan + i) / 8] >> (7 - (idx & 7))) & 1; v = 0xFF000000 | (bit == 1 ? 0xFFFFFF : 0); }
			if (mask != null && fmt != TYPE_BYTE_1_GRAY) { int mb = mask[idx] & 255; v = (v & 0xFFFFFF) | (mb << 24); }
			o[j * w + i] = v;
		}
		blit(o, w, h, x, y, manip);
	}
	public void drawTriangle(int x1, int y1, int x2, int y2, int x3, int y3, int c) {
		int sv = g._argb(); g._setArgb(c); g.drawLine(x1, y1, x2, y2); g.drawLine(x2, y2, x3, y3); g.drawLine(x3, y3, x1, y1); g._setArgb(sv);
	}
	public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3, int c) {
		int sv = g._argb(); g._setArgb(c); g.fillTriangle(x1, y1, x2, y2, x3, y3); g._setArgb(sv);
	}
	public void drawPolygon(int[] xs, int xo, int[] ys, int yo, int n, int c) {
		int sv = g._argb(); g._setArgb(c);
		for (int i = 0; i < n; i++) { int j = (i + 1) % n; g.drawLine(xs[xo + i], ys[yo + i], xs[xo + j], ys[yo + j]); }
		g._setArgb(sv);
	}
	public void fillPolygon(int[] xs, int xo, int[] ys, int yo, int n, int c) {
		int sv = g._argb(); g._setArgb(c);
		for (int i = 1; i + 1 < n; i++) g.fillTriangle(xs[xo], ys[yo], xs[xo + i], ys[yo + i], xs[xo + i + 1], ys[yo + i + 1]);
		g._setArgb(sv);
	}
	public void getPixels(int[] p, int off, int scan, int x, int y, int w, int h, int fmt) {
		g._img().getRGB(p, off, scan, x, y, w, h);
		if (fmt == TYPE_INT_888_RGB) for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) p[off + j * scan + i] &= 0xFFFFFF;
	}
	public void getPixels(short[] p, int off, int scan, int x, int y, int w, int h, int fmt) {
		int[] t = new int[w * h]; g._img().getRGB(t, 0, w, x, y, w, h);
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			int v = t[j * w + i], r = (v >> 16) & 255, gg = (v >> 8) & 255, b = v & 255, a = v >>> 24, o;
			switch (fmt) {
				case TYPE_USHORT_4444_ARGB: o = ((a >> 4) << 12) | ((r >> 4) << 8) | ((gg >> 4) << 4) | (b >> 4); break;
				case TYPE_USHORT_555_RGB: o = ((r >> 3) << 10) | ((gg >> 3) << 5) | (b >> 3); break;
				case TYPE_USHORT_1555_ARGB: o = ((a >> 7) << 15) | ((r >> 3) << 10) | ((gg >> 3) << 5) | (b >> 3); break;
				case TYPE_USHORT_444_RGB: o = ((r >> 4) << 8) | ((gg >> 4) << 4) | (b >> 4); break;
				default: o = ((r >> 3) << 11) | ((gg >> 2) << 5) | (b >> 3); break;
			}
			p[off + j * scan + i] = (short) o;
		}
	}
	public void getPixels(byte[] p, byte[] mask, int off, int scan, int x, int y, int w, int h, int fmt) {
		int[] t = new int[w * h]; g._img().getRGB(t, 0, w, x, y, w, h);
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			int v = t[j * w + i], r = (v >> 16) & 255, gg = (v >> 8) & 255, b = v & 255;
			p[off + j * scan + i] = (byte) (fmt == TYPE_BYTE_332_RGB ? ((r >> 5) << 5) | ((gg >> 5) << 2) | (b >> 6) : (r * 30 + gg * 59 + b * 11) / 100);
			if (mask != null) mask[off + j * scan + i] = (byte) (v >>> 24);
		}
	}
}

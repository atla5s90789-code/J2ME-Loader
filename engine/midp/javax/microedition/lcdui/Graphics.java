package javax.microedition.lcdui;
public class Graphics {
	public static final int HCENTER = 1, VCENTER = 2, LEFT = 4, RIGHT = 8, TOP = 16, BOTTOM = 32, BASELINE = 64;
	public static final int SOLID = 0, DOTTED = 1;
	final Image img; final int[] pix; final int pw, ph, s;   // pw/ph/pix are device pixels; s = device pixels per logical pixel (HD mode)
	int color = 0xFF000000, tx, ty, ax, ay, aw, ah, stroke;
	Font font = Font.getDefaultFont();
	Graphics(Image i) { img = i; pix = i.pix; s = i.sc; pw = i.w * i.sc; ph = i.h * i.sc; reset(); }
	public int _argb() { return color; }
	public void _setArgb(int c) { color = c; }
	public Image _img() { return img; }
	public int[] _pix() { return pix; }
	public int _pw() { return pw; }
	public int _ph() { return ph; }
	public int _scale() { return s; }
	public int _tx() { return tx * s; }
	public int _ty() { return ty * s; }
	public int[] _clip() { return new int[] {x0(), y0(), x1(), y1()}; }
	void reset() { color = 0xFF000000; tx = 0; ty = 0; ax = 0; ay = 0; aw = pw / s; ah = ph / s; font = Font.getDefaultFont(); stroke = 0; }
	// effective clip in absolute coordinates
	private int x0() { return ax < 0 ? 0 : ax * s; }
	private int y0() { return ay < 0 ? 0 : ay * s; }
	private int x1() { long v = (long) (ax + aw) * s; return v > pw ? pw : (int) v; }
	private int y1() { long v = (long) (ay + ah) * s; return v > ph ? ph : (int) v; }
	public void translate(int x, int y) { tx += x; ty += y; }
	public int getTranslateX() { return tx; }
	public int getTranslateY() { return ty; }
	public int getColor() { return color & 0xFFFFFF; }
	public int getRedComponent() { return (color >> 16) & 255; }
	public int getGreenComponent() { return (color >> 8) & 255; }
	public int getBlueComponent() { return color & 255; }
	public int getDisplayColor(int c) { return c & 0xFFFFFF; }
	public int getGrayScale() { return (getRedComponent() + getGreenComponent() + getBlueComponent()) / 3; }
	public void setColor(int rgb) { color = 0xFF000000 | rgb; }
	public void setColor(int r, int g, int b) { color = 0xFF000000 | (r << 16) | (g << 8) | b; }
	public void setGrayScale(int v) { setColor(v, v, v); }
	public void setStrokeStyle(int s) { stroke = s; }
	public int getStrokeStyle() { return stroke; }
	public Font getFont() { return font; }
	public void setFont(Font f) { font = f == null ? Font.getDefaultFont() : f; }
	public int getClipX() { return ax - tx; }
	public int getClipY() { return ay - ty; }
	public int getClipWidth() { return aw; }
	public int getClipHeight() { return ah; }
	public void setClip(int x, int y, int w, int h) { ax = x + tx; ay = y + ty; aw = w < 0 ? 0 : w; ah = h < 0 ? 0 : h; }
	public void clipRect(int x, int y, int w, int h) {
		int nx0 = x + tx, ny0 = y + ty, nx1 = nx0 + w, ny1 = ny0 + h;
		int cx0 = ax > nx0 ? ax : nx0, cy0 = ay > ny0 ? ay : ny0;
		int cx1 = ax + aw < nx1 ? ax + aw : nx1, cy1 = ay + ah < ny1 ? ay + ah : ny1;
		ax = cx0; ay = cy0; aw = cx1 > cx0 ? cx1 - cx0 : 0; ah = cy1 > cy0 ? cy1 - cy0 : 0;
	}
	static native void fill0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int argb, int x, int y, int w, int h);
	static native void line0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int argb, int x1, int y1, int x2, int y2, int dotted);
	static native void round0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int argb, int x, int y, int w, int h, int aw, int ah, int fill);
	static native void image0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int[] s, int sw, int sx, int sy, int w, int h, int dx, int dy, int transform);
	static native void imageS0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int[] src, int sw, int sx, int sy, int w, int h, int dx, int dy, int tr, int ds, int ss);
	static native void rgbS0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int[] src, int off, int scan, int x, int y, int w, int h, int alpha, int ds);
	static native void rgb0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int[] s, int off, int scan, int x, int y, int w, int h, int alpha);
	static native void text0(int[] p, int pw, int cx0, int cy0, int cx1, int cy1, int argb, String s, int off, int len, int x, int y, int px, int bold);
	public void fillRect(int x, int y, int w, int h) { if (w > 0 && h > 0) fill0(pix, pw, x0(), y0(), x1(), y1(), color, (x + tx) * s, (y + ty) * s, w * s, h * s); }
	public void drawLine(int x1, int y1, int x2, int y2) {
		if (s == 1) { line0(pix, pw, x0(), y0(), x1(), y1(), color, x1 + tx, y1 + ty, x2 + tx, y2 + ty, stroke); return; }
		if (x1 == x2 || y1 == y2) {   // straight lines are rectangles one logical pixel thick
			int lx = Math.min(x1, x2), ly = Math.min(y1, y2);
			fill0(pix, pw, x0(), y0(), x1(), y1(), color, (lx + tx) * s, (ly + ty) * s, (Math.abs(x2 - x1) + 1) * s, (Math.abs(y2 - y1) + 1) * s);
			return;
		}
		boolean shallow = Math.abs(x2 - x1) >= Math.abs(y2 - y1);
		int h = s / 2;
		for (int k = 0; k < s; k++) {
			int ox = shallow ? 0 : k, oy = shallow ? k : 0;
			line0(pix, pw, x0(), y0(), x1(), y1(), color, (x1 + tx) * s + h + ox, (y1 + ty) * s + h + oy, (x2 + tx) * s + h + ox, (y2 + ty) * s + h + oy, stroke);
		}
	}
	public void drawRect(int x, int y, int w, int h) {
		if (w < 0 || h < 0) return;
		fillRect(x, y, w + 1, 1); if (h > 0) fillRect(x, y + h, w + 1, 1);
		if (h > 1) { fillRect(x, y + 1, 1, h - 1); if (w > 0) fillRect(x + w, y + 1, 1, h - 1); }
	}
	public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) { if (w > 0 && h > 0) round0(pix, pw, x0(), y0(), x1(), y1(), color, (x + tx) * s, (y + ty) * s, w * s, h * s, aw * s, ah * s, 1); }
	public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) {
		if (w < 0 || h < 0) return;
		for (int k = 0; k < s; k++) {   // outline s device pixels thick
			int dw = (w + 1) * s - 2 * k, dh = (h + 1) * s - 2 * k;
			if (dw <= 0 || dh <= 0) break;
			round0(pix, pw, x0(), y0(), x1(), y1(), color, (x + tx) * s + k, (y + ty) * s + k, dw - 1, dh - 1, Math.max(0, aw * s - 2 * k), Math.max(0, ah * s - 2 * k), 0);
		}
	}
	public void fillArc(int x, int y, int w, int h, int sa, int aa) { fillRoundRect(x, y, w, h, w, h); }
	public void drawArc(int x, int y, int w, int h, int sa, int aa) { drawRoundRect(x, y, w, h, w, h); }
	public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3) {
		if (s > 1) { fillTriangleHd(x1, y1, x2, y2, x3, y3); return; }
		int minY = Math.min(y1, Math.min(y2, y3)), maxY = Math.max(y1, Math.max(y2, y3));
		for (int y = minY; y <= maxY; y++) {
			int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
			for (int e = 0; e < 3; e++) {
				int ax_ = e == 0 ? x1 : e == 1 ? x2 : x3, ay_ = e == 0 ? y1 : e == 1 ? y2 : y3;
				int bx = e == 0 ? x2 : e == 1 ? x3 : x1, by = e == 0 ? y2 : e == 1 ? y3 : y1;
				if ((y < ay_ && y < by) || (y > ay_ && y > by) || ay_ == by) continue;
				int x = ax_ + (bx - ax_) * (y - ay_) / (by - ay_);
				if (x < lo) lo = x; if (x > hi) hi = x;
			}
			if (lo <= hi) fillRect(lo, y, hi - lo + 1, 1);
		}
	}
	private void fillTriangleHd(int x1, int y1, int x2, int y2, int x3, int y3) {
		int h = s / 2;
		x1 = (x1 + tx) * s + h; y1 = (y1 + ty) * s + h; x2 = (x2 + tx) * s + h; y2 = (y2 + ty) * s + h; x3 = (x3 + tx) * s + h; y3 = (y3 + ty) * s + h;
		int minY = Math.min(y1, Math.min(y2, y3)), maxY = Math.max(y1, Math.max(y2, y3));
		for (int y = minY; y <= maxY + s - 1; y++) {
			int yy = y > maxY ? maxY : y;
			int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
			for (int e = 0; e < 3; e++) {
				int ax_ = e == 0 ? x1 : e == 1 ? x2 : x3, ay_ = e == 0 ? y1 : e == 1 ? y2 : y3;
				int bx = e == 0 ? x2 : e == 1 ? x3 : x1, by = e == 0 ? y2 : e == 1 ? y3 : y1;
				if ((yy < ay_ && yy < by) || (yy > ay_ && yy > by) || ay_ == by) continue;
				int x = ax_ + (int) ((long) (bx - ax_) * (yy - ay_) / (by - ay_));
				if (x < lo) lo = x; if (x > hi) hi = x;
			}
			if (lo <= hi) fill0(pix, pw, x0(), y0(), x1(), y1(), color, lo, y, hi - lo + s, 1);
		}
	}
	public void drawImage(Image im, int x, int y, int anchor) { drawRegion(im, 0, 0, im.w, im.h, 0, x, y, anchor); }
	public void drawRegion(Image im, int sx, int sy, int w, int h, int tr, int x, int y, int anchor) {
		if (im == null) throw new NullPointerException();
		if (sx < 0 || sy < 0 || w < 0 || h < 0 || sx + w > im.w || sy + h > im.h) throw new IllegalArgumentException("Area out of Image");
		int dw = (tr & 4) != 0 ? h : w, dh = (tr & 4) != 0 ? w : h;
		x = alignX(x, dw, anchor); y = alignY(y, dh, anchor, 0);
		if (s == 1 && im.sc == 1) image0(pix, pw, x0(), y0(), x1(), y1(), im.pix, im.w, sx, sy, w, h, x + tx, y + ty, tr);
		else imageS0(pix, pw, x0(), y0(), x1(), y1(), im.pix, im.w, sx, sy, w, h, x + tx, y + ty, tr, s, im.sc);
	}
	public void drawRGB(int[] rgb, int off, int scan, int x, int y, int w, int h, boolean alpha) {
		if (rgb == null) throw new NullPointerException();
		if (s == 1) rgb0(pix, pw, x0(), y0(), x1(), y1(), rgb, off, scan, x + tx, y + ty, w, h, alpha ? 1 : 0);
		else rgbS0(pix, pw, x0(), y0(), x1(), y1(), rgb, off, scan, x + tx, y + ty, w, h, alpha ? 1 : 0, s);
	}
	private int alignX(int x, int w, int a) { return (a & HCENTER) != 0 ? x - w / 2 : (a & RIGHT) != 0 ? x - w : x; }
	private int alignY(int y, int h, int a, int base) {
		if ((a & VCENTER) != 0) return y - h / 2;
		if ((a & BOTTOM) != 0) return y - h;
		if ((a & BASELINE) != 0) return y - base;
		return y;
	}
	/** Text capture/translation hook: returns the user's replacement for s, or null when it is unchanged. */
	static native String tr0(String s, boolean capture);
	public void drawString(String s, int x, int y, int anchor) { drawSubstring(s, 0, s.length(), x, y, anchor); }
	public void drawSubstring(String s, int off, int len, int x, int y, int anchor) {
		if (off < 0 || len < 0 || off + len > s.length()) throw new StringIndexOutOfBoundsException();
		String tt = tr0(off == 0 && len == s.length() ? s : s.substring(off, off + len), true);
		if (tt != null) { s = tt; off = 0; len = tt.length(); }
		int w = font.rawWidth(s, off, len);
		if (len == 1 && fitMode() != 0 && (anchor & (HCENTER | RIGHT)) == 0) x = fitChar(s.charAt(off), x, y, w);
		else fcHave = false;
		x = alignX(x, w, anchor); y = alignY(y, font.getHeight(), anchor, font.getBaselinePosition());
		text0(pix, pw, x0(), y0(), x1(), y1(), color, s, off, len, (x + tx) * this.s, (y + ty) * this.s, font.px * this.s, font.isBold() ? 1 : 0);
	}
	// --- text fitting: games that draw one character per fixed-width cell (typical for CJK games) leave gaps between
	// translated Latin letters ("A k u"); consecutive single characters on one line are re-spaced by their real widths.
	private static int fitMode = -1;
	private boolean fcHave;
	private int fcX, fcY, fcNX, fcW, fcCh, fcStep;

	private static int fitMode() {
		if (fitMode < 0) {
			int m = 1;
			try { String v = System.getProperty("engine.textfit"); if (v != null) m = Integer.parseInt(v.trim()); } catch (Throwable t) { }
			fitMode = m < 0 || m > 2 ? 1 : m;
		}
		return fitMode;
	}

	private int fitChar(char c, int x, int y, int w) {
		int nx = x;
		if (fcHave && y == fcY && x > fcX && x - fcX <= 96) {
			int d = x - fcX, step = fcStep > 0 ? fcStep : d;
			if (d % step == 0 && d / step <= 4) {
				int k = d / step;
				boolean wide = fitMode == 2 ? step > fcW : step * 10 >= fcW * 14 + 20;   // the cell is clearly wider than the letter
				nx = fcCh < 0x2E00 && wide ? fcNX + fcW + (k - 1) * Math.max(1, font.charWidth(' ')) : fcNX + d;
				fcStep = step;
			} else fcStep = 0;
		} else fcStep = 0;
		fcHave = true; fcX = x; fcY = y; fcNX = nx; fcW = w; fcCh = c;
		return nx;
	}

	public void drawChar(char c, int x, int y, int anchor) { drawString(String.valueOf(c), x, y, anchor); }
	public void drawChars(char[] d, int off, int len, int x, int y, int anchor) { drawString(new String(d, off, len), x, y, anchor); }
	public void copyArea(int sx, int sy, int w, int h, int dx, int dy, int anchor) {
		if (w <= 0 || h <= 0) return;
		int k = s;
		sx = (sx + tx) * k; sy = (sy + ty) * k;
		int ddx = (alignX(dx, w, anchor) + tx) * k, ddy = (alignY(dy, h, anchor, 0) + ty) * k;
		w *= k; h *= k;
		// source rect clipped to the surface
		int cx0 = sx < 0 ? 0 : sx, cy0 = sy < 0 ? 0 : sy;
		int cx1 = sx + w > pw ? pw : sx + w, cy1 = sy + h > ph ? ph : sy + h;
		if (cx1 <= cx0 || cy1 <= cy0) return;
		int cw = cx1 - cx0, chh = cy1 - cy0;
		int[] tmp = new int[cw * chh];
		for (int r = 0; r < chh; r++) System.arraycopy(pix, (cy0 + r) * pw + cx0, tmp, r * cw, cw);
		int ox = ddx + (cx0 - sx), oy = ddy + (cy0 - sy);
		int kx0 = x0(), ky0 = y0(), kx1 = x1(), ky1 = y1();
		for (int r = 0; r < chh; r++) {
			int y = oy + r;
			if (y < ky0 || y >= ky1) continue;
			int xs = ox < kx0 ? kx0 : ox, xe = ox + cw > kx1 ? kx1 : ox + cw;
			if (xe <= xs) continue;
			System.arraycopy(tmp, r * cw + (xs - ox), pix, y * pw + xs, xe - xs);
		}
	}
}

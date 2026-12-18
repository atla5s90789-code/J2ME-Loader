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
	public void translate(int x, int y) { if (fcN + fsN != 0) fcFlush(); tx += x; ty += y; }
	public int getTranslateX() { return tx; }
	public int getTranslateY() { return ty; }
	public int getColor() { return color & 0xFFFFFF; }
	public int getRedComponent() { return (color >> 16) & 255; }
	public int getGreenComponent() { return (color >> 8) & 255; }
	public int getBlueComponent() { return color & 255; }
	public int getDisplayColor(int c) { return c & 0xFFFFFF; }
	public int getGrayScale() { return (getRedComponent() + getGreenComponent() + getBlueComponent()) / 3; }
	public void setColor(int rgb) { if (fcN + fsN != 0) fcFlush(); color = 0xFF000000 | rgb; }
	public void setColor(int r, int g, int b) { if (fcN + fsN != 0) fcFlush(); color = 0xFF000000 | (r << 16) | (g << 8) | b; }
	public void setGrayScale(int v) { setColor(v, v, v); }
	public void setStrokeStyle(int s) { stroke = s; }
	public int getStrokeStyle() { return stroke; }
	public Font getFont() { return font; }
	public void setFont(Font f) { if (fcN + fsN != 0) fcFlush(); font = f == null ? Font.getDefaultFont() : f; }
	public int getClipX() { return ax - tx; }
	public int getClipY() { return ay - ty; }
	public int getClipWidth() { return aw; }
	public int getClipHeight() { return ah; }
	public void setClip(int x, int y, int w, int h) { if (fcN + fsN != 0) fcFlush(); ax = x + tx; ay = y + ty; aw = w < 0 ? 0 : w; ah = h < 0 ? 0 : h; }
	public void clipRect(int x, int y, int w, int h) { if (fcN + fsN != 0) fcFlush();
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
	public void fillRect(int x, int y, int w, int h) { if (fcN + fsN != 0) fcFlush(); if (w > 0 && h > 0) fill0(pix, pw, x0(), y0(), x1(), y1(), color, (x + tx) * s, (y + ty) * s, w * s, h * s); }
	public void drawLine(int x1, int y1, int x2, int y2) { if (fcN + fsN != 0) fcFlush();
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
	public void drawRect(int x, int y, int w, int h) { if (fcN + fsN != 0) fcFlush();
		if (w < 0 || h < 0) return;
		fillRect(x, y, w + 1, 1); if (h > 0) fillRect(x, y + h, w + 1, 1);
		if (h > 1) { fillRect(x, y + 1, 1, h - 1); if (w > 0) fillRect(x + w, y + 1, 1, h - 1); }
	}
	public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) { if (fcN + fsN != 0) fcFlush(); if (w > 0 && h > 0) round0(pix, pw, x0(), y0(), x1(), y1(), color, (x + tx) * s, (y + ty) * s, w * s, h * s, aw * s, ah * s, 1); }
	public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) { if (fcN + fsN != 0) fcFlush();
		if (w < 0 || h < 0) return;
		for (int k = 0; k < s; k++) {   // outline s device pixels thick
			int dw = (w + 1) * s - 2 * k, dh = (h + 1) * s - 2 * k;
			if (dw <= 0 || dh <= 0) break;
			round0(pix, pw, x0(), y0(), x1(), y1(), color, (x + tx) * s + k, (y + ty) * s + k, dw - 1, dh - 1, Math.max(0, aw * s - 2 * k), Math.max(0, ah * s - 2 * k), 0);
		}
	}
	public void fillArc(int x, int y, int w, int h, int sa, int aa) { fillRoundRect(x, y, w, h, w, h); }
	public void drawArc(int x, int y, int w, int h, int sa, int aa) { drawRoundRect(x, y, w, h, w, h); }
	public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3) { if (fcN + fsN != 0) fcFlush();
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
	public void drawRegion(Image im, int sx, int sy, int w, int h, int tr, int x, int y, int anchor) { if (fcN + fsN != 0) fcFlush();
		if (im == null) throw new NullPointerException();
		if (sx < 0 || sy < 0 || w < 0 || h < 0 || sx + w > im.w || sy + h > im.h) throw new IllegalArgumentException("Area out of Image");
		int dw = (tr & 4) != 0 ? h : w, dh = (tr & 4) != 0 ? w : h;
		x = alignX(x, dw, anchor); y = alignY(y, dh, anchor, 0);
		if (s == 1 && im.sc == 1) image0(pix, pw, x0(), y0(), x1(), y1(), im.pix, im.w, sx, sy, w, h, x + tx, y + ty, tr);
		else imageS0(pix, pw, x0(), y0(), x1(), y1(), im.pix, im.w, sx, sy, w, h, x + tx, y + ty, tr, s, im.sc);
	}
	public void drawRGB(int[] rgb, int off, int scan, int x, int y, int w, int h, boolean alpha) { if (fcN + fsN != 0) fcFlush();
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
		int w = font.rawWidth(s, off, len), tpx = font.px * this.s;
		if (len > 1 && fitMode() != 0) {   // a line that is wider than the room it has: draw it smaller so that it fits
			int xs = x + tx, L = ax < 0 ? 0 : ax, R = ax + aw;
			if (R > pw / this.s) R = pw / this.s;
			int avail = (anchor & HCENTER) != 0 ? 2 * Math.min(xs - L, R - xs) : (anchor & RIGHT) != 0 ? xs - L : R - xs;
			if (w > avail && avail * 2 >= w && avail > 8) {
				int a1 = avail * 10 < w * 6 ? w * 6 / 10 : avail;
				tpx = Math.max(4 * this.s, tpx * (a1 - 1) / w); w = a1 - 1;
			}
		}
		x = alignX(x, w, anchor); y = alignY(y, font.getHeight(), anchor, font.getBaselinePosition());
		if (len == 1 && fitMode() != 0) { fcAdd(s.charAt(off), x, y); return; }
		if (len > 1 && len < 200 && fitMode() != 0 && tpx == font.px * this.s && (anchor & (HCENTER | RIGHT)) == 0) { fsAdd(off == 0 && len == s.length() ? s : s.substring(off, off + len), x, y); return; }
		if (fcN + fsN != 0) fcFlush();
		text0(pix, pw, x0(), y0(), x1(), y1(), color, s, off, len, (x + tx) * this.s, (y + ty) * this.s, tpx, font.isBold() ? 1 : 0);
	}
	// --- text fitting. Games made for CJK often draw text one character per fixed-width cell. A translated Latin
	// line then looks spaced out ("A k u") and wraps in the middle of words. Single-character draws are collected
	// (they are written out before any other drawing happens) and then laid out again with the real letter widths and
	// word wrapping inside the original text block.
	private static int fitMode = -1;
	static int fcN;
	private static Graphics fcOwner;
	private static char[] fcC = new char[512];
	private static int[] fcX = new int[512], fcY = new int[512];
	private static int fcColor, fcAx, fcAy, fcAw, fcAh, fcTx, fcTy;
	private static Font fcFont;

	private static int fitMode() {
		if (fitMode < 0) {
			int m = 1;
			try { String v = System.getProperty("engine.textfit"); if (v != null) m = Integer.parseInt(v.trim()); } catch (Throwable t) { }
			fitMode = m < 0 || m > 2 ? 1 : m;
		}
		return fitMode;
	}

	public static void _flush() { if (fcN + fsN != 0) fcFlush(); }

	private void fcAdd(char c, int x, int y) {
		if (fsN != 0) fcFlush();
		if (fcN != 0 && (fcOwner != this || fcColor != color || fcFont != font || fcAx != ax || fcAy != ay || fcAw != aw || fcAh != ah || fcTx != tx || fcTy != ty || fcN >= 480)) fcFlush();
		if (fcN == 0) { fcOwner = this; fcColor = color; fcFont = font; fcAx = ax; fcAy = ay; fcAw = aw; fcAh = ah; fcTx = tx; fcTy = ty; }
		fcC[fcN] = c; fcX[fcN] = x; fcY[fcN] = y; fcN++;
	}

	private void putChar(char c, int x, int y) {
		text0(pix, pw, x0(), y0(), x1(), y1(), color, String.valueOf(c), 0, 1, (x + tx) * s, (y + ty) * s, font.px * s, font.isBold() ? 1 : 0);
	}

	private static void fcFlush() {
		int n = fcN, m = fsN; fcN = 0; fsN = 0;
		Graphics g = fcOwner; fcOwner = null;
		if (g == null) return;
		if (n > 0) { try { g.fcLayout(n); } catch (Throwable t) { for (int i = 0; i < n; i++) g.putChar(fcC[i], fcX[i], fcY[i]); } }
		if (m > 0) { try { g.fsLayout(m); } catch (Throwable t) { for (int i = 0; i < m; i++) g.putStr(fsS[i], fsX[i], fsY[i]); } }
	}

	// whole strings (left aligned): rows that the game cut at a fixed number of characters are joined and wrapped again
	public static int detCols;
	static int fsN;
	private static String[] fsS = new String[64];
	private static int[] fsX = new int[64], fsY = new int[64];

	private void fsAdd(String t, int x, int y) {
		if (fcN != 0) fcFlush();
		if (fsN != 0 && (fcOwner != this || fcColor != color || fcFont != font || fcAx != ax || fcAy != ay || fcAw != aw || fcAh != ah || fcTx != tx || fcTy != ty || fsN >= 60)) fcFlush();
		if (fsN == 0) { fcOwner = this; fcColor = color; fcFont = font; fcAx = ax; fcAy = ay; fcAw = aw; fcAh = ah; fcTx = tx; fcTy = ty; }
		fsS[fsN] = t; fsX[fsN] = x; fsY[fsN] = y; fsN++;
	}

	private void putStr(String t, int x, int y) {
		text0(pix, pw, x0(), y0(), x1(), y1(), color, t, 0, t.length(), (x + tx) * s, (y + ty) * s, font.px * s, font.isBold() ? 1 : 0);
	}

	private int strW(String t) { return font.rawWidth(t, 0, t.length()); }

	private void fsLayout(int n) {
		String[] S = fsS; int[] X = fsX, Y = fsY;
		int lx = Math.max(fcAx, 0) - fcTx, rx = Math.min(fcAx + fcAw, pw / s) - fcTx;
		int fh = font.getHeight();
		int i = 0;
		while (i < n) {
			// a group: rows under each other at the same x
			int g = i + 1;
			while (g < n && X[g] == X[i] && Y[g] > Y[g - 1] && Y[g] - Y[g - 1] <= fh * 2 && (g == i + 1 || Y[g] - Y[g - 1] == Y[i + 1] - Y[i])) g++;
			int N = 0;
			for (int k = i; k < g; k++) if (S[k].length() > N) N = S[k].length();
			int nFull = 0;
			for (int q = i; q < g; q++) if (S[q].length() == N) nFull++;
			if (N >= 6 && nFull >= 2 && g - i >= 2) detCols = N;   // seen: a text block cut every N characters
			int k = i;
			while (k < g) {
				int e = k + 1;
				while (e < g && S[e - 1].length() >= N && N >= 4) {
					String a = S[e - 1], b = S[e];
					if (midWord(a.charAt(a.length() - 1), b.charAt(0)) || b.charAt(0) == ' ' || a.charAt(a.length() - 1) == ' ') e++; else break;
				}
				if (e - k < 2 || !rewrapRows(k, e, lx, rx)) for (int q = k; q < e; q++) putStr(S[q], X[q], Y[q]);
				k = e;
			}
			i = g;
		}
	}

	private boolean rewrapRows(int a, int e, int lx, int rx) {
		String[] S = fsS; int[] X = fsX, Y = fsY;
		StringBuilder sb = new StringBuilder();
		int widest = 0;
		for (int q = a; q < e; q++) { sb.append(S[q]); widest = Math.max(widest, strW(S[q])); }
		int x0 = X[a], pitch = Y[a + 1] - Y[a];
		int W = (rx - lx) - 2 * (x0 - lx);
		if (W < widest) W = widest;
		String all = sb.toString();
		java.util.ArrayList<String> lines = new java.util.ArrayList<>();
		int pos = 0, m = all.length();
		while (pos < m) {
			while (pos < m && all.charAt(pos) == ' ' && lines.size() > 0) pos++;
			if (pos >= m) break;
			int end = pos, last = -1, w = 0;
			while (end < m) {
				int cw = font.charWidth(all.charAt(end));
				if (w + cw > W) break;
				w += cw; end++;
				if (end < m && all.charAt(end) == ' ') last = end;
				if (end == m) last = m;
			}
			if (end >= m) { lines.add(all.substring(pos)); pos = m; break; }
			int cut = last > pos ? last : (end > pos ? end : pos + 1);
			lines.add(all.substring(pos, cut)); pos = cut;
		}
		if (lines.size() > e - a) return false;
		for (int q = 0; q < lines.size(); q++) putStr(lines.get(q), x0, Y[a] + q * pitch);
		return true;
	}

	private void fcLayout(int n) {
		char[] c = fcC; int[] X = fcX, Y = fcY;
		// 1. split into lines: same y, increasing x with a constant step
		int[] ls = new int[n + 1], lstep = new int[n + 1]; int nl = 0;
		int i = 0;
		while (i < n) {
			int j = i + 1, step = 0;
			while (j < n && Y[j] == Y[i]) {
				int d = X[j] - X[j - 1];
				if (d <= 0 || d > 96) break;
				if (step == 0) step = d; else if (d % step != 0 || d / step > 4) break;
				j++;
			}
			ls[nl] = i; lstep[nl] = step; nl++; i = j;
		}
		ls[nl] = n;
		boolean mode2 = fitMode == 2;
		// 2. which lines have cells that are much wider than their letters
		boolean[] wide = new boolean[nl];
		int[] cnt = new int[nl];
		for (int l = 0; l < nl; l++) {
			int a = ls[l], b = ls[l + 1]; cnt[l] = b - a;
			int sw = 0, sn = 0;
			for (int k = a; k < b; k++) if (c[k] < 0x2E00 && c[k] != ' ') { sw += font.charWidth(c[k]); sn++; }
			wide[l] = sn > 0 && lstep[l] > 0 && (mode2 ? lstep[l] * sn > sw : lstep[l] * sn * 10 >= sw * 14 + 20 * sn);
		}
		// 3. paragraphs: full lines that continue in the next line of the same block
		int l = 0;
		while (l < nl) {
			if (!wide[l]) {
				// rows of a text that the translator or the game cut in the middle of a word and that run off the screen
				int e = l + 1;
				while (e < nl && !wide[e] && midWord(c[ls[e] - 1], c[ls[e]]) && Y[ls[e]] > Y[ls[e - 1]] && Y[ls[e]] - Y[ls[e - 1]] <= font.getHeight() * 2) e++;
				if (e > l + 1 && layoutOverflow(l, e, ls, cnt)) { l = e; continue; }
				for (int k = ls[l]; k < ls[l + 1]; k++) putChar(c[k], X[k], Y[k]);
				l++; continue;
			}
			int x0 = X[ls[l]], step = lstep[l], cols = cnt[l];
			int e = l + 1;
			// the block width is the longest line of this kind
			for (int q = l; q < nl && wide[q] && X[ls[q]] == x0 && lstep[q] == step; q++) { if (cnt[q] > cols) cols = cnt[q]; }
			while (e < nl && wide[e] && X[ls[e]] == x0 && lstep[e] == step && cnt[e - 1] == cols && Y[ls[e]] > Y[ls[e - 1]]) e++;
			if (cols < 2) cols = Math.max(cols, 2);
			int pitch = e - l > 1 ? Y[ls[l + 1]] - Y[ls[l]] : 0;
			layoutPara(ls[l], ls[e], x0, Y[ls[l]], pitch, cols * step, e - l, step);
			l = e;
		}
	}

	private static boolean midWord(char a, char b) { return Character.isLetterOrDigit(a) && Character.isLetterOrDigit(b) && a < 0x2E00 && b < 0x2E00; }

	/** Rows l..e-1 form one text; when it runs outside the clip it is wrapped again by words inside the visible width. */
	private boolean layoutOverflow(int l, int e, int[] ls, int[] cnt) {
		char[] c = fcC; int[] X = fcX, Y = fcY;
		int lx = Math.max(fcAx, 0) - fcTx, rx = Math.min(fcAx + fcAw, pw / s) - fcTx;
		int a = ls[l], b = ls[e];
		boolean over = false;
		int[] adv = new int[b - a];
		for (int r = l; r < e; r++) {
			int q0 = ls[r], q1 = ls[r + 1];
			for (int q = q0; q < q1; q++) adv[q - a] = q + 1 < q1 ? X[q + 1] - X[q] : (q > q0 ? X[q] - X[q - 1] : font.charWidth(c[q]));
			int xe = X[q1 - 1] + adv[q1 - 1 - a];
			if (X[q0] < lx || xe > rx) over = true;
		}
		if (!over) return false;
		int pitch = Y[ls[l + 1]] - Y[ls[l]];
		// centred rows share a centre, left aligned rows a left edge
		int q1 = ls[l + 1];
		int cx0 = (X[ls[l]] + X[q1 - 1] + adv[q1 - 1 - a]) / 2;
		boolean centred = X[ls[l]] < lx || X[ls[l]] != X[ls[l + 1]];
		int room = centred ? 2 * Math.min(cx0 - lx, rx - cx0) - 4 : rx - X[ls[l]] - 2;
		if (room < 24) return false;
		int m = b - a;
		int[] nx = new int[m], ny = new int[m], lineStart = new int[m + 2];
		int line = 0, px = 0, k = 0, nlines = 1;
		lineStart[0] = 0;
		while (k < m) {
			int we = k;
			while (we < m && c[a + we] != ' ') we++;
			int ww = 0;
			for (int q = k; q < we; q++) ww += adv[q];
			if (px > 0 && px + ww > room) { line++; px = 0; lineStart[++nlines - 1] = k; }
			for (int q = k; q < we; q++) { nx[q] = px; ny[q] = line; px += adv[q]; }
			k = we;
			if (k < m) { nx[k] = px; ny[k] = line; px += adv[k]; k++; }
		}
		if (line + 1 > e - l) return false;
		int[] lw = new int[line + 1];
		for (int q = 0; q < m; q++) { int w2 = nx[q] + adv[q]; if (w2 > lw[ny[q]]) lw[ny[q]] = w2; }
		for (int q = 0; q < m; q++) {
			int x = centred ? cx0 - lw[ny[q]] / 2 + nx[q] : X[ls[l]] + nx[q];
			putChar(c[a + q], x, Y[ls[l]] + ny[q] * pitch);
		}
		return true;
	}

	/** Re-lays out the characters [a,b) (one paragraph) inside a block of the given pixel width. */
	private void layoutPara(int a, int b, int x0, int y0, int pitch, int width, int origLines, int step) {
		char[] c = fcC; int[] X = fcX, Y = fcY;
		int m = b - a;
		int[] nx = new int[m], ny = new int[m];
		int px = 0, line = 0, k = 0;
		boolean ok = true;
		while (k < m) {
			while (k < m && c[a + k] == ' ' && px == 0 && line > 0) { nx[k] = x0; ny[k] = y0 + line * pitch; k++; }   // no leading spaces on a wrapped line
			if (k >= m) break;
			int e = k;
			while (e < m && c[a + e] != ' ') e++;
			int ww = 0;
			for (int q = k; q < e; q++) ww += cw(c[a + q], step);
			if (px > 0 && px + ww > width && pitch > 0) { line++; px = 0; }
			if (ww > width && pitch > 0) {   // a word longer than the line: break it by characters
				for (int q = k; q < e; q++) {
					int w1 = cw(c[a + q], step);
					if (px > 0 && px + w1 > width) { line++; px = 0; }
					nx[q] = x0 + px; ny[q] = y0 + line * pitch; px += w1;
				}
			} else for (int q = k; q < e; q++) { nx[q] = x0 + px; ny[q] = y0 + line * pitch; px += cw(c[a + q], step); }
			k = e;
			if (k < m) { nx[k] = x0 + px; ny[k] = y0 + line * pitch; px += cw(' ', step); k++; }
		}
		if (line + 1 > origLines) ok = false;   // never use more lines than the game made room for
		for (int q = 0; q < m; q++) {
			if (ok) putChar(c[a + q], nx[q], ny[q]);
			else putChar(c[a + q], X[a + q], Y[a + q]);
		}
	}

	private int cw(char ch, int step) { return ch >= 0x2E00 ? step : font.charWidth(ch); }

	public void drawChar(char c, int x, int y, int anchor) { drawString(String.valueOf(c), x, y, anchor); }
	public void drawChars(char[] d, int off, int len, int x, int y, int anchor) { drawString(new String(d, off, len), x, y, anchor); }
	public void copyArea(int sx, int sy, int w, int h, int dx, int dy, int anchor) { if (fcN + fsN != 0) fcFlush();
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

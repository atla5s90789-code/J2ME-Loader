package javax.microedition.lcdui.game;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
public class Sprite extends Layer {
	public static final int TRANS_NONE = 0, TRANS_ROT90 = 5, TRANS_ROT180 = 3, TRANS_ROT270 = 6,
		TRANS_MIRROR = 2, TRANS_MIRROR_ROT90 = 7, TRANS_MIRROR_ROT180 = 1, TRANS_MIRROR_ROT270 = 4;
	private Image img; private int fw, fh, nFrames, frame, seqPos;
	private int[] seq; private boolean defSeq;
	private int refX, refY, cx, cy, cw, ch, tr;
	public Sprite(Image image) { super(image.getWidth(), image.getHeight()); init(image, image.getWidth(), image.getHeight()); }
	public Sprite(Image image, int frameW, int frameH) {
		super(frameW, frameH);
		if (frameW < 1 || frameH < 1 || image.getWidth() % frameW != 0 || image.getHeight() % frameH != 0) throw new IllegalArgumentException();
		init(image, frameW, frameH);
	}
	public Sprite(Sprite s) {
		super(s.w, s.h);
		img = s.img; fw = s.fw; fh = s.fh; nFrames = s.nFrames; frame = s.frame; seqPos = s.seqPos; seq = (int[]) s.seq.clone();
		defSeq = s.defSeq; refX = s.refX; refY = s.refY; cx = s.cx; cy = s.cy; cw = s.cw; ch = s.ch; tr = s.tr;
		x = s.x; y = s.y; visible = s.visible;
	}
	private void init(Image image, int frameW, int frameH) {
		img = image; fw = frameW; fh = frameH;
		nFrames = (image.getWidth() / fw) * (image.getHeight() / fh);
		seq = new int[nFrames]; for (int i = 0; i < nFrames; i++) seq[i] = i;
		frame = 0; seqPos = 0; defSeq = true; refX = refY = 0; cx = cy = 0; cw = fw; ch = fh; tr = 0; w = fw; h = fh;
	}
	public void defineReferencePixel(int px, int py) { refX = px; refY = py; }
	public void setRefPixelPosition(int px, int py) { x = px - tx(refX, refY, tr, false); y = py - tx(refX, refY, tr, true); }
	public int getRefPixelX() { return x + tx(refX, refY, tr, false); }
	public int getRefPixelY() { return y + tx(refX, refY, tr, true); }
	private int tx(int px, int py, int t, boolean wantY) {
		int rx, ry;
		switch (t) {
			case 2: rx = fw - 1 - px; ry = py; break;
			case 3: rx = fw - 1 - px; ry = fh - 1 - py; break;
			case 1: rx = px; ry = fh - 1 - py; break;
			case 5: rx = fh - 1 - py; ry = px; break;
			case 6: rx = py; ry = fw - 1 - px; break;
			case 7: rx = fh - 1 - py; ry = fw - 1 - px; break;
			case 4: rx = py; ry = px; break;
			default: rx = px; ry = py;
		}
		return wantY ? ry : rx;
	}
	public void setFrame(int f) { if (f < 0 || f >= seq.length) throw new IndexOutOfBoundsException(); seqPos = f; frame = seq[f]; }
	public final int getFrame() { return seqPos; }
	public int getRawFrameCount() { return nFrames; }
	public int getFrameSequenceLength() { return seq.length; }
	public void nextFrame() { seqPos = (seqPos + 1) % seq.length; frame = seq[seqPos]; }
	public void prevFrame() { seqPos = (seqPos + seq.length - 1) % seq.length; frame = seq[seqPos]; }
	public void setFrameSequence(int[] s) {
		if (s == null) { seq = new int[nFrames]; for (int i = 0; i < nFrames; i++) seq[i] = i; seqPos = 0; frame = 0; return; }
		if (s.length < 1) throw new IllegalArgumentException();
		for (int i = 0; i < s.length; i++) if (s[i] < 0 || s[i] >= nFrames) throw new ArrayIndexOutOfBoundsException();
		seq = (int[]) s.clone(); seqPos = 0; frame = seq[0];
	}
	public void setImage(Image image, int frameW, int frameH) {
		int ax = getRefPixelX(), ay = getRefPixelY();
		int oldN = nFrames;
		img = image; fw = frameW; fh = frameH;
		nFrames = (image.getWidth() / fw) * (image.getHeight() / fh);
		if (nFrames < oldN) { seq = new int[nFrames]; for (int i = 0; i < nFrames; i++) seq[i] = i; seqPos = 0; frame = 0; }
		else if (nFrames > oldN) { seq = new int[nFrames]; for (int i = 0; i < nFrames; i++) seq[i] = i; if (frame >= nFrames) frame = 0; seqPos = frame; }
		cx = cy = 0; cw = fw; ch = fh; refX = refY = 0;
		updateSize(); setRefPixelPosition(ax, ay);
	}
	private void updateSize() { boolean sw = tr == 5 || tr == 6 || tr == 7 || tr == 4; w = sw ? fh : fw; h = sw ? fw : fh; }
	public void defineCollisionRectangle(int x, int y, int w, int h) { if (w < 0 || h < 0) throw new IllegalArgumentException(); cx = x; cy = y; cw = w; ch = h; }
	public void setTransform(int t) {
		if (t < 0 || t > 7) throw new IllegalArgumentException();
		int ax = getRefPixelX(), ay = getRefPixelY();
		tr = t; updateSize(); setRefPixelPosition(ax, ay);
	}
	// collision rectangle in layer-local transformed coordinates
	private int[] crect() {
		int x1 = tx(cx, cy, tr, false), y1 = tx(cx, cy, tr, true);
		int x2 = tx(cx + cw - 1, cy + ch - 1, tr, false), y2 = tx(cx + cw - 1, cy + ch - 1, tr, true);
		int lx = Math.min(x1, x2), ly = Math.min(y1, y2);
		return new int[] {lx, ly, Math.abs(x2 - x1) + 1, Math.abs(y2 - y1) + 1};
	}
	private int[] alphaFrame() {
		int fx = (frame % (img.getWidth() / fw)) * fw, fy = (frame / (img.getWidth() / fw)) * fh;
		Image t = Image.createImage(img, fx, fy, fw, fh, tr);
		int[] a = new int[w * h];
		t.getRGB(a, 0, w, 0, 0, w, h);
		return a;
	}
	public final boolean collidesWith(Sprite s, boolean pixel) {
		if (!visible || !s.visible) return false;
		int[] a = crect(), b = s.crect();
		int ax = x + a[0], ay = y + a[1], bx = s.x + b[0], by = s.y + b[1];
		int ix0 = Math.max(ax, bx), iy0 = Math.max(ay, by);
		int ix1 = Math.min(ax + a[2], bx + b[2]), iy1 = Math.min(ay + a[3], by + b[3]);
		if (ix0 >= ix1 || iy0 >= iy1) return false;
		if (!pixel) return true;
		int[] pa = alphaFrame(), pb = s.alphaFrame();
		for (int py = iy0; py < iy1; py++) for (int px = ix0; px < ix1; px++)
			if ((pa[(py - y) * w + (px - x)] >>> 24) != 0 && (pb[(py - s.y) * s.w + (px - s.x)] >>> 24) != 0) return true;
		return false;
	}
	public final boolean collidesWith(TiledLayer t, boolean pixel) {
		if (!visible || !t.isVisible()) return false;
		int[] a = crect();
		int ax0 = x + a[0], ay0 = y + a[1], ax1 = ax0 + a[2], ay1 = ay0 + a[3];
		int tw = t.getCellWidth(), th = t.getCellHeight();
		int c0 = Math.max(0, (ax0 - t.x) / tw), c1 = Math.min(t.getColumns() - 1, (ax1 - 1 - t.x) / tw);
		int r0 = Math.max(0, (ay0 - t.y) / th), r1 = Math.min(t.getRows() - 1, (ay1 - 1 - t.y) / th);
		if (ax1 <= t.x || ay1 <= t.y) return false;
		int[] pa = pixel ? alphaFrame() : null;
		for (int r = r0; r <= r1; r++) for (int c = c0; c <= c1; c++) {
			if (t.getCell(c, r) == 0) continue;
			int ix0 = Math.max(ax0, t.x + c * tw), iy0 = Math.max(ay0, t.y + r * th);
			int ix1 = Math.min(ax1, t.x + (c + 1) * tw), iy1 = Math.min(ay1, t.y + (r + 1) * th);
			if (ix0 >= ix1 || iy0 >= iy1) continue;
			if (!pixel) return true;
			for (int py = iy0; py < iy1; py++) for (int px = ix0; px < ix1; px++)
				if ((pa[(py - y) * w + (px - x)] >>> 24) != 0 && t.opaqueAt(px - t.x, py - t.y)) return true;
		}
		return false;
	}
	public final boolean collidesWith(Image im, int ix, int iy, boolean pixel) {
		if (!visible) return false;
		int[] a = crect();
		int ax0 = x + a[0], ay0 = y + a[1], ax1 = ax0 + a[2], ay1 = ay0 + a[3];
		int x0 = Math.max(ax0, ix), y0 = Math.max(ay0, iy), x1 = Math.min(ax1, ix + im.getWidth()), y1 = Math.min(ay1, iy + im.getHeight());
		if (x0 >= x1 || y0 >= y1) return false;
		if (!pixel) return true;
		int[] pa = alphaFrame(), pi = new int[im.getWidth() * im.getHeight()];
		im.getRGB(pi, 0, im.getWidth(), 0, 0, im.getWidth(), im.getHeight());
		for (int py = y0; py < y1; py++) for (int px = x0; px < x1; px++)
			if ((pa[(py - y) * w + (px - x)] >>> 24) != 0 && (pi[(py - iy) * im.getWidth() + (px - ix)] >>> 24) != 0) return true;
		return false;
	}
	public final void paint(Graphics g) {
		if (!visible) return;
		int per = img.getWidth() / fw;
		g.drawRegion(img, (frame % per) * fw, (frame / per) * fh, fw, fh, tr, x, y, Graphics.TOP | Graphics.LEFT);
	}
}

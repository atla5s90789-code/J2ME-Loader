package javax.microedition.lcdui;
import java.io.IOException;
import java.io.InputStream;
public class Image {
	int w, h;
	int[] pix;        // ARGB, (w*sc) x (h*sc) device pixels
	boolean mutable;
	int sc = 1;       // HD factor: device pixels per logical pixel (only the screen and screen-sized buffers use more than 1)
	static int HD = 1, SW, SH;   // set by Display
	Image(int w, int h, boolean m) { this(w, h, m, 1); }
	Image(int w, int h, boolean m, int sc) { this.w = w; this.h = h; mutable = m; this.sc = sc; pix = new int[w * sc * h * sc]; }
	/** Screen-sized offscreen buffers get the HD factor too, so double-buffered games render sharply. */
	static int hdFor(int w, int h) { return HD > 1 && w * 4 >= SW * 3 && h * 4 >= SH * 3 && (long) w * h <= (long) SW * SH * 13 / 10 ? HD : 1; }
	static Image createHd(int w, int h) {
		Image i = new Image(w, h, true, HD);
		for (int k = 0; k < i.pix.length; k++) i.pix[k] = 0xFFFFFFFF;
		return i;
	}
	/** 1x copy (nearest sample) of an HD image. */
	Image flat() {
		if (sc == 1) return this;
		Image o = new Image(w, h, false);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) o.pix[y * w + x] = pix[(y * sc) * (w * sc) + x * sc];
		return o;
	}
	private static native int[] decode0(byte[] data, int off, int len);  // [w, h, argb...] or null
	public static Image createImage(int w, int h) {
		if (w <= 0 || h <= 0) throw new IllegalArgumentException();
		Image i = new Image(w, h, true, hdFor(w, h));
		int[] p = i.pix; for (int k = 0; k < p.length; k++) p[k] = 0xFFFFFFFF;
		return i;
	}
	public static Image createImage(byte[] d, int off, int len) {
		if (off < 0 || len < 0 || off + len > d.length) throw new ArrayIndexOutOfBoundsException();
		int[] r = decode0(d, off, len);
		if (r == null) { StringBuffer sb = new StringBuffer("bad image data len=" + len + " head="); for (int k = 0; k < 12 && k < len; k++) sb.append(Integer.toHexString(d[off + k] & 255)).append(' '); throw new IllegalArgumentException(sb.toString()); }
		Image i = new Image(r[0], r[1], false);
		System.arraycopy(r, 2, i.pix, 0, i.pix.length);
		return i;
	}
	public static Image createImage(String name) throws IOException {
		InputStream in = Image.class.getResourceAsStream(name);
		if (in == null) throw new IOException("resource not found: " + name);
		return createImage(in);
	}
	public static Image createImage(InputStream in) throws IOException {
		java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
		byte[] b = new byte[1024]; int n;
		while ((n = in.read(b, 0, b.length)) > 0) o.write(b, 0, n);
		byte[] d = o.toByteArray();
		return createImage(d, 0, d.length);
	}
	public static Image createImage(Image src) { Image i = new Image(src.w, src.h, false, src.sc); System.arraycopy(src.pix, 0, i.pix, 0, src.pix.length); return i; }
	public static Image createImage(Image s, int x, int y, int w, int h, int tr) {
		s = s.flat();
		if (x < 0 || y < 0 || w <= 0 || h <= 0 || x + w > s.w || y + h > s.h) throw new IllegalArgumentException();
		Image i = new Image(w, h, false);
		for (int r = 0; r < h; r++) System.arraycopy(s.pix, (y + r) * s.w + x, i.pix, r * w, w);
		if (tr == 0) return i;
		int dw = (tr & 4) != 0 ? h : w, dh = (tr & 4) != 0 ? w : h;
		Image o = new Image(dw, dh, false);
		Graphics g = new Graphics(new Image(dw, dh, true));
		for (int k = 0; k < dw * dh; k++) o.pix[k] = 0;
		Image tmp = new Image(dw, dh, true);
		Graphics tg = new Graphics(tmp);
		for (int k = 0; k < dw * dh; k++) tmp.pix[k] = 0;
		tg.drawRegion(i, 0, 0, w, h, tr, 0, 0, Graphics.TOP | Graphics.LEFT);
		System.arraycopy(tmp.pix, 0, o.pix, 0, dw * dh);
		return o;
	}
	public static Image createRGBImage(int[] rgb, int w, int h, boolean alpha) {
		Image i = new Image(w, h, false);
		for (int k = 0; k < w * h; k++) i.pix[k] = alpha ? rgb[k] : (rgb[k] | 0xFF000000);
		return i;
	}
	public Graphics getGraphics() { if (!mutable) throw new IllegalStateException(); return new Graphics(this); }
	public boolean isMutable() { return mutable; }
	public int getWidth() { return w; }
	public int getHeight() { return h; }
	public void getRGB(int[] out, int off, int scan, int x, int y, int w, int h) {
		Graphics._flush();
		if (sc > 1) { for (int r = 0; r < h; r++) for (int c = 0; c < w; c++) out[off + r * scan + c] = pix[((y + r) * sc) * (this.w * sc) + (x + c) * sc]; return; }
		for (int r = 0; r < h; r++) System.arraycopy(pix, (y + r) * this.w + x, out, off + r * scan, w);
	}
}

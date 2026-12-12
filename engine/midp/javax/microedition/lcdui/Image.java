package javax.microedition.lcdui;
import java.io.IOException;
import java.io.InputStream;
public class Image {
	int w, h;
	int[] pix;        // ARGB
	boolean mutable;
	Image(int w, int h, boolean m) { this.w = w; this.h = h; mutable = m; pix = new int[w * h]; }
	private static native int[] decode0(byte[] data, int off, int len);  // [w, h, argb...] or null
	public static Image createImage(int w, int h) {
		if (w <= 0 || h <= 0) throw new IllegalArgumentException();
		Image i = new Image(w, h, true);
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
	public static Image createImage(Image src) { Image i = new Image(src.w, src.h, false); System.arraycopy(src.pix, 0, i.pix, 0, src.pix.length); return i; }
	public static Image createImage(Image s, int x, int y, int w, int h, int tr) {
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
		for (int r = 0; r < h; r++) System.arraycopy(pix, (y + r) * this.w + x, out, off + r * scan, w);
	}
}

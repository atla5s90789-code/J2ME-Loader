package javax.microedition.m3g;
public class Image2D extends Object3D {
	public static final int ALPHA = 96, LUMINANCE = 97, LUMINANCE_ALPHA = 98, RGB = 99, RGBA = 100;
	int format, w, h; boolean mutable; int[] px;
	public Image2D(int format, int width, int height) { this(format, width, height, null, true); }
	public Image2D(int format, int width, int height, byte[] pixels) { this(format, width, height, pixels, false); }
	private Image2D(int format, int width, int height, byte[] pixels, boolean mut) {
		if (format < ALPHA || format > RGBA || width <= 0 || height <= 0) throw new IllegalArgumentException();
		this.format = format; w = width; h = height; mutable = mut; px = new int[w * h];
		if (pixels != null) set(0, 0, w, h, pixels, true); else { int fv = fillFor(format); for (int i = 0; i < px.length; i++) px[i] = fv; }
	}
	public Image2D(int format, int width, int height, byte[] image, byte[] palette) {
		if (format < ALPHA || format > RGBA || width <= 0 || height <= 0 || image == null || palette == null) throw new IllegalArgumentException();
		this.format = format; w = width; h = height; px = new int[w * h];
		int bpp = bytes(format);
		for (int i = 0; i < w * h; i++) {
			int idx = image[i] & 255;
			px[i] = conv(format, palette, idx * bpp);
		}
	}
	public Image2D(int format, Object image) {
		if (image == null) throw new NullPointerException();
		if (!(image instanceof javax.microedition.lcdui.Image)) throw new IllegalArgumentException();
		javax.microedition.lcdui.Image im = (javax.microedition.lcdui.Image) image;
		this.format = format; w = im.getWidth(); h = im.getHeight(); px = new int[w * h];
		im.getRGB(px, 0, w, 0, 0, w, h);
		for (int i = 0; i < px.length; i++) {
			int p = px[i];
			switch (format) {
				case ALPHA: px[i] = (p & 0xFF000000) | 0xFFFFFF; break;
				case LUMINANCE: { int l = (((p >> 16) & 255) * 30 + ((p >> 8) & 255) * 59 + (p & 255) * 11) / 100; px[i] = 0xFF000000 | l * 0x010101; break; }
				case LUMINANCE_ALPHA: { int l = (((p >> 16) & 255) * 30 + ((p >> 8) & 255) * 59 + (p & 255) * 11) / 100; px[i] = (p & 0xFF000000) | l * 0x010101; break; }
				case RGB: px[i] = p | 0xFF000000; break;
				default: break;
			}
		}
	}
	static int bytes(int f) { return f == ALPHA || f == LUMINANCE ? 1 : f == LUMINANCE_ALPHA ? 2 : f == RGB ? 3 : 4; }
	static int fillFor(int f) { return f == ALPHA ? 0x00FFFFFF : f == RGBA || f == LUMINANCE_ALPHA ? 0xFFFFFFFF : 0xFFFFFFFF; }
	static int conv(int f, byte[] d, int o) {
		switch (f) {
			case ALPHA: return ((d[o] & 255) << 24) | 0xFFFFFF;
			case LUMINANCE: return 0xFF000000 | (d[o] & 255) * 0x010101;
			case LUMINANCE_ALPHA: return ((d[o + 1] & 255) << 24) | (d[o] & 255) * 0x010101;
			case RGB: return 0xFF000000 | ((d[o] & 255) << 16) | ((d[o + 1] & 255) << 8) | (d[o + 2] & 255);
			default: return ((d[o + 3] & 255) << 24) | ((d[o] & 255) << 16) | ((d[o + 1] & 255) << 8) | (d[o + 2] & 255);
		}
	}
	public void set(int x, int y, int width, int height, byte[] pixels) {
		if (!mutable) throw new IllegalStateException();
		set(x, y, width, height, pixels, false);
	}
	private void set(int x, int y, int width, int height, byte[] pixels, boolean init) {
		if (pixels == null) throw new NullPointerException();
		if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > w || y + height > h) throw new IllegalArgumentException();
		int bpp = bytes(format);
		if (pixels.length < width * height * bpp) throw new IllegalArgumentException();
		for (int j = 0; j < height; j++) for (int i = 0; i < width; i++) px[(y + j) * w + x + i] = conv(format, pixels, (j * width + i) * bpp);
	}
	public boolean isMutable() { return mutable; }
	public int getFormat() { return format; }
	public int getWidth() { return w; }
	public int getHeight() { return h; }
}

package com.mascotcapsule.micro3d.v3;

import java.io.IOException;
import java.io.InputStream;

public class Texture {
	final boolean isForModel;
	int w, h;
	int[] pxA, pxO;   // ARGB: index 0 transparent / fully opaque variant

	public Texture(byte[] b, boolean isForModel) {
		this.isForModel = isForModel;
		if (b == null) throw new NullPointerException();
		try { load(b); } catch (IOException e) { throw new RuntimeException(e.toString()); }
	}

	public Texture(String name, boolean isForModel) throws IOException {
		this.isForModel = isForModel;
		if (name == null) throw new NullPointerException();
		InputStream in = Texture.class.getResourceAsStream(name);
		if (in == null) throw new IOException("resource not found: " + name);
		byte[] b = Figure.readAll(in);
		load(b);
	}

	public final void dispose() {}

	private static int i32(byte[] b, int p) { return (b[p] & 255) | (b[p + 1] & 255) << 8 | (b[p + 2] & 255) << 16 | (b[p + 3] & 255) << 24; }
	private static int i16(byte[] b, int p) { return (b[p] & 255) | (b[p + 1] & 255) << 8; }

	private void load(byte[] b) throws IOException {
		if (b.length < 26 || b[0] != 'B' || b[1] != 'M') throw new IOException("Not a BMP");
		int raster = i32(b, 10), dib = i32(b, 14);
		int width, height, bpp; boolean bottomUp;
		if (dib == 12) { width = i16(b, 18); height = i16(b, 20); bpp = i16(b, 24); bottomUp = true; }
		else if (dib >= 40) {
			width = i32(b, 18); int hh = i32(b, 22); bottomUp = hh >= 0; height = hh < 0 ? -hh : hh; bpp = i16(b, 28);
			if (i32(b, 30) != 0) throw new IOException("Unsupported BMP compression");
		} else throw new IOException("Unsupported BMP header " + dib);
		if (width <= 0 || height <= 0 || width > 1024 || height > 1024) throw new IOException("bad BMP size");
		int pal = 14 + dib, step = dib == 12 ? 3 : 4;
		w = width; h = height;
		pxA = new int[w * h]; pxO = new int[w * h];
		int stride;
		if (bpp == 8) stride = (w + 3) & ~3; else if (bpp == 4) stride = ((w + 1) / 2 + 3) & ~3; else if (bpp == 24) stride = (w * 3 + 3) & ~3;
		else throw new IOException("Unsupported BMP bpp " + bpp);
		for (int y = 0; y < h; y++) {
			int row = raster + (bottomUp ? h - 1 - y : y) * stride;
			for (int x = 0; x < w; x++) {
				int idx, rgb;
				if (bpp == 8) { idx = b[row + x] & 255; }
				else if (bpp == 4) { int v = b[row + (x >> 1)] & 255; idx = (x & 1) == 0 ? v >> 4 : v & 15; }
				else { idx = -1; }
				if (idx >= 0) {
					int p = pal + idx * step;
					rgb = (b[p + 2] & 255) << 16 | (b[p + 1] & 255) << 8 | (b[p] & 255);
				} else {
					int p = row + x * 3;
					rgb = (b[p + 2] & 255) << 16 | (b[p + 1] & 255) << 8 | (b[p] & 255);
				}
				pxO[y * w + x] = 0xFF000000 | rgb;
				pxA[y * w + x] = idx == 0 ? rgb : 0xFF000000 | rgb;
			}
		}
	}
}

package ru.playsoftware.j2meloader.engine;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Picks an image from the game's own JAR and turns it into the backdrop behind the screen and the buttons. */
public final class GameSkin {
	private GameSkin() { }

	public static final class Cand {
		public String name; public int w, h; public float score;
		@Override public String toString() { return name + "  (" + w + "x" + h + ")"; }
	}

	private static final String[] GOOD = {"bg", "back", "title", "logo", "splash", "menu", "cover", "intro", "start", "main", "bkg", "wall", "scene"};
	private static final String[] BAD = {"font", "tile", "sprite", "icon", "num", "char", "anim", "ui", "btn", "button", "map", "tex", "sheet", "cursor"};

	/** Images of the JAR, best backdrop first. */
	public static List<Cand> candidates(File jar) {
		List<Cand> out = new ArrayList<>();
		try (ZipFile z = new ZipFile(jar)) {
			Enumeration<? extends ZipEntry> en = z.entries();
			while (en.hasMoreElements()) {
				ZipEntry e = en.nextElement();
				String n = e.getName(), l = n.toLowerCase(Locale.ROOT);
				if (e.isDirectory() || !(l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".gif")) || e.getSize() > 4_000_000) continue;
				BitmapFactory.Options o = new BitmapFactory.Options();
				o.inJustDecodeBounds = true;
				try (InputStream in = z.getInputStream(e)) { BitmapFactory.decodeStream(in, null, o); } catch (Throwable t) { continue; }
				if (o.outWidth < 48 || o.outHeight < 48) continue;
				Cand c = new Cand(); c.name = n; c.w = o.outWidth; c.h = o.outHeight;
				float area = Math.min(c.w * (float) c.h, 240f * 400f);
				float asp = c.w / (float) c.h;
				float s = area / (240f * 400f);                       // bigger is better, up to a full screen
				if (asp > 3.2f || asp < 0.3f) s *= 0.25f;              // strips are usually sprite rows
				String base = l.substring(l.lastIndexOf('/') + 1);
				for (String g : GOOD) if (base.contains(g)) { s += 0.6f; break; }
				for (String b : BAD) if (base.contains(b)) { s *= 0.4f; break; }
				c.score = s;
				out.add(c);
			}
		} catch (Throwable ignored) { }
		Collections.sort(out, (a, b) -> Float.compare(b.score, a.score));
		return out.size() > 40 ? new ArrayList<>(out.subList(0, 40)) : out;
	}

	private static Bitmap cacheSrc; private static String cacheName = "";

	/** Parameters: x, y (-100..100 % shift), zoom (100..400 %), opacity (0..100), blur (0..100), padding left/top/right/bottom (0..45 %), button brightness (0..80), see-through dark level of the game picture (0..60), picture brightness (0..100). */
	public static final int[] DEFAULTS = {0, 0, 100, 50, 35, 0, 0, 0, 0, 0, 8, 0, 1};

	private static synchronized Bitmap load(File jar, String name) throws Exception {
		String key = jar.getPath() + "|" + name;
		if (cacheSrc != null && !cacheSrc.isRecycled() && key.equals(cacheName)) return cacheSrc;
		Bitmap src = null;
		if (name.startsWith("file:")) {
			BitmapFactory.Options o = new BitmapFactory.Options();
			o.inJustDecodeBounds = true;
			BitmapFactory.decodeFile(name.substring(5), o);
			o.inJustDecodeBounds = false;
			o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / 1500);
			src = BitmapFactory.decodeFile(name.substring(5), o);
		} else try (ZipFile z = new ZipFile(jar)) {
			ZipEntry e = z.getEntry(name);
			if (e != null) try (InputStream in = z.getInputStream(e)) { src = BitmapFactory.decodeStream(in); }
		}
		cacheSrc = src; cacheName = key;
		return src;
	}

	/**
	 * The backdrop bitmap, W x H pixels. mode 1 = soft (blur from p[4]), 2 = sharp. name = "" picks the best candidate.
	 * Returns null when the JAR has no usable image.
	 */
	public static Bitmap build(File jar, String name, int mode, int W, int H, int[] p, Rect base) {
		try {
			if (p == null || p.length < 13) p = DEFAULTS;
			if (name == null || name.isEmpty()) {
				List<Cand> c = candidates(jar);
				if (c.isEmpty()) return null;
				name = c.get(0).name;
			}
			Bitmap src = load(jar, name);
			if (src == null) return null;
			Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
			Canvas c = new Canvas(out);
			c.drawColor(Color.BLACK);
			if (base == null || p[12] == 0) base = new Rect(0, 0, W, H);   // p[12]: 0 = whole screen, 1 = only the button panel
			int bw = base.width(), bh = base.height();
			Rect area = new Rect(base.left + bw * p[5] / 100, base.top + bh * p[6] / 100, base.right - bw * p[7] / 100, base.bottom - bh * p[8] / 100);
			int aw = area.width(), ah = area.height();
			if (aw < 8 || ah < 8) return out;
			float sc = Math.max(aw / (float) src.getWidth(), ah / (float) src.getHeight()) * Math.max(100, p[2]) / 100f;
			int dw = Math.round(src.getWidth() * sc), dh = Math.round(src.getHeight() * sc);
			float cx = area.centerX() + p[0] / 100f * aw / 2f, cy = area.centerY() + p[1] / 100f * ah / 2f;
			Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
			paint.setAlpha(Math.max(0, Math.min(255, p[3] * 255 / 100)));
			if (p[11] > 0) {   // brighten the picture itself
				float off = p[11] * 2.55f;
				paint.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[] {1, 0, 0, 0, off, 0, 1, 0, 0, off, 0, 0, 1, 0, off, 0, 0, 0, 1, 0}));
			}
			c.save();
			c.clipRect(area);
			if (mode == 1 && p[4] > 0) {   // soft: draw small, stretch back
				float div = 1f + p[4] * 0.4f;
				int sw = Math.max(8, Math.round(aw / div)), sh = Math.max(8, Math.round(ah / div));
				Bitmap small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
				float k = sw / (float) aw;
				new Canvas(small).drawBitmap(src, null, new Rect(Math.round((cx - dw / 2f - area.left) * k), Math.round((cy - dh / 2f - area.top) * k),
						Math.round((cx + dw / 2f - area.left) * k), Math.round((cy + dh / 2f - area.top) * k)), new Paint(Paint.FILTER_BITMAP_FLAG));
				c.drawBitmap(small, null, area, paint);
				small.recycle();
			} else {
				c.drawBitmap(src, null, new Rect(Math.round(cx - dw / 2f), Math.round(cy - dh / 2f), Math.round(cx + dw / 2f), Math.round(cy + dh / 2f)), paint);
			}
			c.restore();
			return out;
		} catch (Throwable t) {
			return null;
		}
	}
}

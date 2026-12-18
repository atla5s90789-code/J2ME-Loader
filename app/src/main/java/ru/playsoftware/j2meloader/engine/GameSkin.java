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

	/**
	 * The backdrop bitmap, W x H pixels (cover-fitted). mode 1 = soft and dimmed, 2 = sharp and dimmed.
	 * name = "" picks the best candidate. Returns null when the JAR has no usable image.
	 */
	public static Bitmap build(File jar, String name, int mode, int W, int H) {
		try {
			boolean ext = name != null && name.startsWith("file:");
			if (!ext && (name == null || name.isEmpty())) {
				List<Cand> c = candidates(jar);
				if (c.isEmpty()) return null;
				name = c.get(0).name;
			}
			Bitmap src;
			if (ext) {
				BitmapFactory.Options o = new BitmapFactory.Options();
				o.inJustDecodeBounds = true;
				BitmapFactory.decodeFile(name.substring(5), o);
				o.inJustDecodeBounds = false;
				o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / Math.max(1, Math.max(W, H)));
				src = BitmapFactory.decodeFile(name.substring(5), o);
			} else try (ZipFile z = new ZipFile(jar)) {
				ZipEntry e = z.getEntry(name);
				if (e == null) return null;
				BitmapFactory.Options o = new BitmapFactory.Options();
				o.inSampleSize = 1;
				try (InputStream in = z.getInputStream(e)) { src = BitmapFactory.decodeStream(in, null, o); }
			}
			if (src == null) return null;
			Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
			Canvas c = new Canvas(out);
			c.drawColor(Color.BLACK);
			float sc = Math.max(W / (float) src.getWidth(), H / (float) src.getHeight());
			int dw = Math.round(src.getWidth() * sc), dh = Math.round(src.getHeight() * sc);
			Rect dst = new Rect((W - dw) / 2, (H - dh) / 2, (W - dw) / 2 + dw, (H - dh) / 2 + dh);
			Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
			if (mode == 1) {   // soft: shrink a lot and stretch back
				int sw = Math.max(8, W / 14), sh = Math.max(8, H / 14);
				Bitmap small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
				float k = Math.max(sw / (float) src.getWidth(), sh / (float) src.getHeight());
				int tw = Math.round(src.getWidth() * k), th = Math.round(src.getHeight() * k);
				new Canvas(small).drawBitmap(src, null, new Rect((sw - tw) / 2, (sh - th) / 2, (sw - tw) / 2 + tw, (sh - th) / 2 + th), p);
				c.drawBitmap(small, null, new Rect(0, 0, W, H), p);
				small.recycle();
			} else {
				c.drawBitmap(src, null, dst, p);
			}
			src.recycle();
			Paint dim = new Paint();
			dim.setColor(Color.argb(mode == 1 ? 120 : 140, 0, 0, 0));
			c.drawRect(0, 0, W, H, dim);
			return out;
		} catch (Throwable t) {
			return null;
		}
	}
}

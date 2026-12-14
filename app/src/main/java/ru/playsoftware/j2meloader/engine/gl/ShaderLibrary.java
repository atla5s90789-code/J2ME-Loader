package ru.playsoftware.j2meloader.engine.gl;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Bundled shader pack plus whatever the user imported into the app's files directory. */
public final class ShaderLibrary {
	public static final String DEFAULT = "shader-pack/anti-aliasing/smaa.slangp";

	public static final class Entry {
		public String name, path;
		public boolean bundled;
	}

	public static File dir(Context c) {
		File d = new File(c.getFilesDir(), "shaders");
		d.mkdirs();
		return d;
	}

	public static List<Entry> bundled(Context c) {
		List<Entry> out = new ArrayList<>();
		try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("shader-pack/index.txt"), "UTF-8"))) {
			String line;
			while ((line = r.readLine()) != null) {
				int i = line.indexOf('|');
				if (i <= 0) continue;
				Entry e = new Entry();
				e.name = line.substring(0, i);
				e.path = "shader-pack/" + line.substring(i + 1).trim();
				e.bundled = true;
				out.add(e);
			}
		} catch (IOException ignored) { }
		return out;
	}

	public static List<Entry> imported(Context c) {
		List<Entry> out = new ArrayList<>();
		File[] packs = dir(c).listFiles();
		if (packs == null) return out;
		for (File pack : packs) {
			if (!pack.isDirectory()) continue;
			List<File> presets = new ArrayList<>(), singles = new ArrayList<>();
			walk(pack, presets, singles, 0);
			Collections.sort(presets);
			Collections.sort(singles);
			List<File> use = presets.isEmpty() ? singles : presets;
			int n = 0;
			for (File f : use) {
				if (n++ >= 200) break;
				Entry e = new Entry();
				String base = f.getName().replaceFirst("\\.[^.]+$", "");
				e.name = (use.size() > 1 || !base.equals(pack.getName()) ? pack.getName() + " / " : "") + base;
				e.path = f.getAbsolutePath();
				out.add(e);
			}
		}
		return out;
	}

	private static void walk(File d, List<File> presets, List<File> singles, int depth) {
		File[] list = d.listFiles();
		if (list == null || depth > 8) return;
		for (File f : list) {
			if (f.isDirectory()) { walk(f, presets, singles, depth + 1); continue; }
			String n = f.getName().toLowerCase(Locale.ROOT);
			if (n.endsWith(".glslp") || n.endsWith(".slangp")) presets.add(f);
			else if (n.endsWith(".glsl") || n.endsWith(".slang")) singles.add(f);
		}
	}

	public static String nameOf(Context c, String path) {
		for (Entry e : bundled(c)) if (e.path.equals(path)) return e.name;
		for (Entry e : imported(c)) if (e.path.equals(path)) return e.name;
		String n = path.substring(path.lastIndexOf('/') + 1);
		return n.replaceFirst("\\.[^.]+$", "");
	}

	/** Chain specs are stored as paths joined with '|'. */
	public static List<String> parse(String spec) {
		List<String> out = new ArrayList<>();
		if (spec == null) return out;
		for (String s : spec.split("\\|")) if (!s.trim().isEmpty()) out.add(s.trim());
		return out;
	}

	public static String join(List<String> l) {
		return String.join("|", l);
	}

	public static java.util.Map<String, Float> parseParams(String s) {
		java.util.Map<String, Float> m = new java.util.LinkedHashMap<>();
		if (s == null) return m;
		for (String kv : s.split(";")) {
			int i = kv.indexOf('=');
			if (i <= 0) continue;
			try { m.put(kv.substring(0, i).trim(), Float.parseFloat(kv.substring(i + 1).trim())); } catch (NumberFormatException ignored) { }
		}
		return m;
	}

	public static String formatParams(java.util.Map<String, Float> m) {
		StringBuilder sb = new StringBuilder();
		for (java.util.Map.Entry<String, Float> e : m.entrySet()) {
			if (sb.length() > 0) sb.append(';');
			sb.append(e.getKey()).append('=').append(e.getValue());
		}
		return sb.toString();
	}
}

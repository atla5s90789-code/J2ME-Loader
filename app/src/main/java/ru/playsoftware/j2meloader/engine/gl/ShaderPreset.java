package ru.playsoftware.j2meloader.engine.gl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A RetroArch shader preset (.glslp / .slangp), or a single shader file wrapped as a one-pass preset. */
public final class ShaderPreset {
	public static final int SCALE_SOURCE = 0, SCALE_VIEWPORT = 1, SCALE_ABSOLUTE = 2;
	public static final int WRAP_EDGE = 0, WRAP_REPEAT = 1, WRAP_MIRROR = 2;

	public static final class Pass {
		public String path;
		public boolean linear = true;
		public int wrap = WRAP_EDGE;
		public String alias = "";
		public int scaleTypeX = SCALE_SOURCE, scaleTypeY = SCALE_SOURCE;
		public float scaleX = 1f, scaleY = 1f;
		public boolean floatFb, srgbFb, mipmap;
		public int frameCountMod;
	}

	public static final class Tex {
		public String name, path;
		public boolean linear = true, mipmap;
		public int wrap = WRAP_EDGE;
	}

	public final List<Pass> passes = new ArrayList<>();
	public final List<Tex> textures = new ArrayList<>();
	/** Parameter overrides found in the preset (name -> value). */
	public final Map<String, Float> params = new LinkedHashMap<>();
	public String path;

	public static boolean isPreset(String path) {
		String l = path.toLowerCase(Locale.ROOT);
		return l.endsWith(".glslp") || l.endsWith(".slangp");
	}

	public static ShaderPreset load(ShaderFs fs, String path) throws IOException {
		ShaderPreset p = new ShaderPreset();
		p.path = path;
		if (!isPreset(path)) {
			Pass ps = new Pass();
			ps.path = path;
			p.passes.add(ps);
			return p;
		}
		Map<String, String> kv = new LinkedHashMap<>();
		readInto(fs, path, kv, 0);
		int n = (int) num(kv.get("shaders"), 0);
		for (int i = 0; i < n; i++) {
			String sp = kv.get("shader" + i);
			if (sp == null) throw new IOException("shader" + i + " tidak ada di preset");
			Pass ps = new Pass();
			ps.path = fs.locate(refBase(kv, path, i), sp);
			ps.linear = bool(kv.get("filter_linear" + i), true);
			ps.wrap = wrap(kv.get("wrap_mode" + i));
			ps.alias = kv.getOrDefault("alias" + i, "");
			ps.mipmap = bool(kv.get("mipmap_input" + i), false);
			ps.floatFb = bool(kv.get("float_framebuffer" + i), false);
			ps.srgbFb = bool(kv.get("srgb_framebuffer" + i), false);
			ps.frameCountMod = (int) num(kv.get("frame_count_mod" + i), 0);
			String st = kv.get("scale_type" + i), sx = kv.get("scale_type_x" + i), sy = kv.get("scale_type_y" + i);
			ps.scaleTypeX = scaleType(sx != null ? sx : st);
			ps.scaleTypeY = scaleType(sy != null ? sy : st);
			String sc = kv.get("scale" + i), scx = kv.get("scale_x" + i), scy = kv.get("scale_y" + i);
			ps.scaleX = num(scx != null ? scx : sc, 1f);
			ps.scaleY = num(scy != null ? scy : sc, 1f);
			if (ps.scaleTypeX == SCALE_VIEWPORT && scx == null && sc == null) ps.scaleX = 1f;
			p.passes.add(ps);
		}
		String tl = kv.get("textures");
		if (tl != null) {
			for (String name : tl.split(";")) {
				name = name.trim();
				String tp = kv.get(name);
				if (name.isEmpty() || tp == null) continue;
				Tex t = new Tex();
				t.name = name;
				t.path = fs.locate(path, tp);
				t.linear = bool(kv.get(name + "_linear"), true);
				t.wrap = wrap(kv.get(name + "_wrap_mode"));
				t.mipmap = bool(kv.get(name + "_mipmap"), false);
				p.textures.add(t);
			}
		}
		for (Map.Entry<String, String> e : kv.entrySet()) {
			String k = e.getKey();
			if (RESERVED.contains(k) || k.matches("(shader|filter_linear|wrap_mode|alias|mipmap_input|float_framebuffer|srgb_framebuffer|frame_count_mod|scale_type|scale_type_x|scale_type_y|scale|scale_x|scale_y)\\d+")) continue;
			boolean isTex = false;
			for (Tex t : p.textures) if (k.startsWith(t.name + "_") || k.equals(t.name)) isTex = true;
			if (isTex) continue;
			try { p.params.put(k, Float.parseFloat(e.getValue())); } catch (NumberFormatException ignored) { }
		}
		return p;
	}

	private static final java.util.Set<String> RESERVED = new java.util.HashSet<>(java.util.Arrays.asList("shaders", "textures", "parameters", "name"));

	// A "#reference"d preset resolves its shader paths relative to itself; we keep it simple: all relative to the top file.
	private static String refBase(Map<String, String> kv, String path, int i) { return path; }

	private static void readInto(ShaderFs fs, String path, Map<String, String> kv, int depth) throws IOException {
		if (depth > 8) return;
		String text = fs.text(path);
		for (String line : text.split("\r?\n|\r")) {
			String t = line.trim();
			if (t.startsWith("#reference")) {
				String ref = t.substring(10).trim();
				if (ref.length() >= 2 && ref.startsWith("\"") && ref.endsWith("\"")) ref = ref.substring(1, ref.length() - 1);
				readInto(fs, fs.locate(path, ref), kv, depth + 1);
				continue;
			}
			if (t.isEmpty() || t.startsWith("#") || t.startsWith("//")) continue;
			int eq = t.indexOf('=');
			if (eq <= 0) continue;
			String k = t.substring(0, eq).trim();
			String v = t.substring(eq + 1).trim();
			int c = v.indexOf(" #");
			if (!v.startsWith("\"") && c >= 0) v = v.substring(0, c).trim();
			if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
			kv.put(k, v);
		}
	}

	private static float num(String s, float def) {
		if (s == null) return def;
		try { return Float.parseFloat(s.trim()); } catch (NumberFormatException e) { return def; }
	}

	private static boolean bool(String s, boolean def) {
		if (s == null) return def;
		s = s.trim().toLowerCase(Locale.ROOT);
		return s.equals("true") || s.equals("1") || s.equals("yes") || (!s.equals("false") && !s.equals("0") && !s.equals("no") && def);
	}

	private static int wrap(String s) {
		if (s == null) return WRAP_EDGE;
		s = s.toLowerCase(Locale.ROOT);
		return s.equals("repeat") ? WRAP_REPEAT : s.equals("mirrored_repeat") ? WRAP_MIRROR : WRAP_EDGE;
	}

	private static int scaleType(String s) {
		if (s == null) return SCALE_SOURCE;
		s = s.toLowerCase(Locale.ROOT);
		return s.equals("viewport") ? SCALE_VIEWPORT : s.equals("absolute") ? SCALE_ABSOLUTE : SCALE_SOURCE;
	}
}

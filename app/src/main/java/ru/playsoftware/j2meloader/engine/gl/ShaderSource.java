package ru.playsoftware.j2meloader.engine.gl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One shader file (RetroArch "slang" or legacy "GLSL") turned into GLSL sources a GLES 3.0 / 2.0 driver can compile.
 * Slang is translated to GLSL ES 3.00; legacy GLSL is compiled as GLSL ES 3.00 or 1.00, whichever the driver accepts.
 */
public final class ShaderSource {
	public static final class Param {
		public String name, desc;
		public float def, min, max, step;
	}

	public boolean slang;
	public String name = "";
	public boolean floatFormat;
	public final List<Param> params = new ArrayList<>();
	/** Sources to try in order; vertex[i] pairs with fragment[i]. */
	public final List<String> vertex = new ArrayList<>(), fragment = new ArrayList<>();
	/** Variants needing an ES 3 context (index-aligned with vertex/fragment). */
	public final List<Boolean> needsEs3 = new ArrayList<>();

	private static final Pattern PARAM = Pattern.compile("^\\s*#pragma\\s+parameter\\s+(\\w+)\\s+\"([^\"]*)\"\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)(?:\\s+(\\S+))?.*$");
	private static final Pattern INCLUDE = Pattern.compile("^\\s*#include\\s+[\"<]([^\">]+)[\">]\\s*$");

	public static ShaderSource load(ShaderFs fs, String path) throws IOException {
		String text = expandIncludes(fs, path, fs.text(path), 0);
		ShaderSource s = new ShaderSource();
		String lower = path.toLowerCase(Locale.ROOT);
		s.slang = lower.endsWith(".slang") || text.contains("#pragma stage");
		if (s.slang) s.buildSlang(text); else s.buildLegacy(text);
		return s;
	}

	static String expandIncludes(ShaderFs fs, String path, String text, int depth) throws IOException {
		if (depth > 12) throw new IOException("#include terlalu dalam: " + path);
		if (!text.contains("#include")) return text;
		StringBuilder sb = new StringBuilder();
		for (String line : text.split("\r?\n|\r", -1)) {
			Matcher m = INCLUDE.matcher(line);
			if (m.matches()) {
				String inc = fs.locate(path, m.group(1));
				sb.append(expandIncludes(fs, inc, fs.text(inc), depth + 1)).append('\n');
			} else sb.append(line).append('\n');
		}
		return sb.toString();
	}

	private void collectParam(String line) {
		Matcher m = PARAM.matcher(line);
		if (!m.matches()) return;
		try {
			Param p = new Param();
			p.name = m.group(1); p.desc = m.group(2);
			p.def = Float.parseFloat(m.group(3)); p.min = Float.parseFloat(m.group(4)); p.max = Float.parseFloat(m.group(5));
			p.step = m.group(6) != null ? Float.parseFloat(m.group(6)) : 0f;
			for (Param q : params) if (q.name.equals(p.name)) return;
			params.add(p);
		} catch (NumberFormatException ignored) { }
	}

	// ---------------------------------------------------------------- legacy GLSL
	private void buildLegacy(String text) {
		StringBuilder body = new StringBuilder();
		int declared = 0;
		for (String line : text.split("\r?\n|\r", -1)) {
			String t = line.trim();
			if (t.startsWith("#version")) {
				try { declared = Integer.parseInt(t.substring(8).trim().split("\\s+")[0]); } catch (Exception ignored) { }
				body.append('\n');
				continue;
			}
			collectParam(line);
			body.append(line).append('\n');
		}
		String b = body.toString();
		String common = "#define PARAMETER_UNIFORM 1\n";
		boolean wantsEs3First = declared >= 130 || b.contains("__VERSION__ >= 130") || b.contains("__VERSION__ > 120");
		String[] order = wantsEs3First ? new String[] {"300", "100"} : new String[] {"100", "300"};
		for (String v : order) {
			String head = v.equals("300") ? "#version 300 es\n" : "";
			vertex.add(head + common + "#define VERTEX 1\n" + b);
			fragment.add(head + common + "#define FRAGMENT 1\n" + b);
			needsEs3.add(v.equals("300"));
		}
	}

	// ---------------------------------------------------------------- slang
	/** Turns one stage of Vulkan-style GLSL 450 into GLSL ES 3.00 (native glslang + SPIRV-Cross). */
	public interface Translator {
		String translate(String glsl450, int stage);
	}

	public static Translator translator;

	private void buildSlang(String text) throws IOException {
		StringBuilder common = new StringBuilder(), vert = new StringBuilder(), frag = new StringBuilder();
		StringBuilder cur = common;
		for (String line : text.split("\r?\n|\r", -1)) {
			String t = line.trim();
			if (t.startsWith("#version") || t.startsWith("#extension")) { cur.append('\n'); continue; }
			if (t.startsWith("#pragma")) {
				String[] w = t.split("\\s+");
				if (w.length >= 3 && w[1].equals("stage")) {
					cur = w[2].equals("vertex") ? vert : w[2].equals("fragment") ? frag : cur;
					continue;
				}
				if (w.length >= 2 && w[1].equals("parameter")) { collectParam(line); cur.append('\n'); continue; }
				if (w.length >= 3 && w[1].equals("name")) { name = w[2]; continue; }
				if (w.length >= 3 && w[1].equals("format")) { floatFormat = w[2].contains("SFLOAT"); continue; }
				cur.append('\n');
				continue;
			}
			cur.append(line).append('\n');
		}
		if (translator == null) throw new IOException("penerjemah slang tidak tersedia");
		String v = translator.translate("#version 450\n" + common + "\n" + vert, 0);
		if (v.startsWith("ERROR:")) throw new IOException(name + " (vertex): " + v.substring(6).trim());
		String f = translator.translate("#version 450\n" + common + "\n" + frag, 1);
		if (f.startsWith("ERROR:")) throw new IOException(name + " (fragment): " + f.substring(6).trim());
		vertex.add(v);
		fragment.add(f);
		needsEs3.add(true);
	}
}

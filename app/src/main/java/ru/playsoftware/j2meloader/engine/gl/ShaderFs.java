package ru.playsoftware.j2meloader.engine.gl;

import java.io.IOException;

/** Minimal file access used by the shader loader, so it works on assets, app files and plain JVM tests. */
public interface ShaderFs {
	String text(String path) throws IOException;
	byte[] bytes(String path) throws IOException;
	boolean exists(String path);
	/** Finds a file by its base name somewhere below dir (used for flat imports); null if not found. */
	String find(String dir, String name);

	static String dirname(String p) {
		int i = p.lastIndexOf('/');
		return i < 0 ? "" : p.substring(0, i);
	}

	static String basename(String p) {
		return p.substring(p.lastIndexOf('/') + 1);
	}

	/** Resolves rel against the directory of base, collapsing "." and "..". */
	static String resolve(String base, String rel) {
		rel = rel.replace('\\', '/');
		if (rel.startsWith("/")) return rel;
		String d = dirname(base);
		String full = d.isEmpty() ? rel : d + "/" + rel;
		java.util.ArrayList<String> out = new java.util.ArrayList<>();
		boolean abs = full.startsWith("/");
		for (String s : full.split("/")) {
			if (s.isEmpty() || s.equals(".")) continue;
			if (s.equals("..")) { if (!out.isEmpty()) out.remove(out.size() - 1); continue; }
			out.add(s);
		}
		return (abs ? "/" : "") + String.join("/", out);
	}

	/** resolve() that falls back to a base-name search when the exact path is missing. */
	default String locate(String base, String rel) {
		String p = resolve(base, rel);
		if (exists(p)) return p;
		String d = dirname(base);
		String f = find(d, basename(rel));
		return f != null ? f : p;
	}
}

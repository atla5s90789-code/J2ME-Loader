package ru.playsoftware.j2meloader.engine.text;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The per-game text table: every string the game drew ("original") and the user's translation ("" = unchanged).
 * One shared instance per game so the running game and the editor never overwrite each other.
 */
public final class TextStore {
	private static final Map<String, TextStore> OPEN = new HashMap<>();

	private final File file;
	private final LinkedHashMap<String, String> map = new LinkedHashMap<>();
	private boolean dirty;

	public static synchronized TextStore get(Context c, String appPath) {
		String key = String.valueOf(appPath);
		TextStore s = OPEN.get(key);
		if (s == null) {
			File dir = new File(c.getFilesDir(), "engine_text");
			dir.mkdirs();
			s = new TextStore(new File(dir, Integer.toHexString(key.hashCode()) + ".tsv"));
			OPEN.put(key, s);
		}
		return s;
	}

	private TextStore(File f) {
		file = f;
		if (f.isFile()) {
			try (FileInputStream in = new FileInputStream(f)) {
				parse(new String(readAll(in), StandardCharsets.UTF_8), true);
			} catch (Exception ignored) { }
		}
		dirty = false;
	}

	private static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		byte[] b = new byte[8192];
		int n;
		while ((n = in.read(b)) > 0) o.write(b, 0, n);
		return o.toByteArray();
	}

	public static String esc(String s) {
		StringBuilder b = new StringBuilder(s.length() + 8);
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '\\') b.append("\\\\");
			else if (c == '\n') b.append("\\n");
			else if (c == '\t') b.append("\\t");
			else if (c == '\r') b.append("\\r");
			else if (c == '#' && i == 0) b.append("\\#");
			else b.append(c);
		}
		return b.toString();
	}

	public static String unesc(String s) {
		if (s.indexOf('\\') < 0) return s;
		StringBuilder b = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '\\' && i + 1 < s.length()) {
				char n = s.charAt(++i);
				b.append(n == 'n' ? '\n' : n == 't' ? '\t' : n == 'r' ? '\r' : n);
			} else b.append(c);
		}
		return b.toString();
	}

	/** Merges TSV text (orig TAB translation). Returns the number of lines taken. */
	private int parse(String data, boolean overwrite) {
		int n = 0;
		for (String line : data.split("\n", -1)) {
			if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
			if (line.isEmpty() || line.charAt(0) == '#') continue;
			int tab = line.indexOf('\t');
			String k = unesc(tab < 0 ? line : line.substring(0, tab));
			String v = tab < 0 ? "" : unesc(line.substring(tab + 1));
			if (k.isEmpty()) continue;
			String old = map.get(k);
			if (old == null) { map.put(k, v); n++; dirty = true; }
			else if (overwrite && !v.isEmpty() && !v.equals(old)) { map.put(k, v); n++; dirty = true; }
		}
		return n;
	}

	public synchronized int importTsv(String data) {
		return parse(data, true);
	}

	public synchronized String exportTsv() {
		StringBuilder b = new StringBuilder("# orig<TAB>terjemahan (kosong = tidak diubah); \\n \\t \\\\ = karakter khusus\n");
		for (Map.Entry<String, String> e : map.entrySet()) b.append(esc(e.getKey())).append('\t').append(esc(e.getValue())).append('\n');
		return b.toString();
	}

	/** Only pairs that are actually translated, in the same format (goes into the rebuilt JAR). */
	public synchronized String overlayTsv() {
		StringBuilder b = new StringBuilder();
		for (Map.Entry<String, String> e : map.entrySet())
			if (!e.getValue().isEmpty() && !e.getValue().equals(e.getKey())) b.append(esc(e.getKey())).append('\t').append(esc(e.getValue())).append('\n');
		return b.toString();
	}

	/** Adds newly found texts. */
	public synchronized void addFound(String[] found) {
		if (found == null) return;
		for (String s : found) if (s != null && !s.isEmpty() && !map.containsKey(s)) { map.put(s, ""); dirty = true; }
	}

	public synchronized List<String> keys() {
		return new ArrayList<>(map.keySet());
	}

	public synchronized String get(String k) {
		String v = map.get(k);
		return v == null ? "" : v;
	}

	public synchronized void set(String k, String v) {
		String old = map.get(k);
		if (old == null || !old.equals(v)) { map.put(k, v); dirty = true; }
	}

	public synchronized void remove(String k) {
		if (map.remove(k) != null) dirty = true;
	}

	public synchronized void clear() {
		if (!map.isEmpty()) { map.clear(); dirty = true; }
	}

	public synchronized int size() {
		return map.size();
	}

	public synchronized int translated() {
		int n = 0;
		for (Map.Entry<String, String> e : map.entrySet()) if (!e.getValue().isEmpty() && !e.getValue().equals(e.getKey())) n++;
		return n;
	}

	/** Parallel arrays for the engine: untranslated entries map to themselves, which removes any older replacement. */
	public synchronized String[][] arrays() {
		String[] k = new String[map.size()], v = new String[map.size()];
		int i = 0;
		for (Map.Entry<String, String> e : map.entrySet()) { k[i] = e.getKey(); v[i] = e.getValue().isEmpty() ? e.getKey() : e.getValue(); i++; }
		return new String[][]{k, v};
	}

	public synchronized int contentHash() {
		int h = 17;
		for (Map.Entry<String, String> e : map.entrySet())
			if (!e.getValue().isEmpty() && !e.getValue().equals(e.getKey())) h = h * 31 + e.getKey().hashCode() * 7 + e.getValue().hashCode();
		return h;
	}

	public synchronized void save() {
		if (!dirty) return;
		try {
			File tmp = new File(file.getPath() + ".tmp");
			try (FileOutputStream o = new FileOutputStream(tmp)) {
				StringBuilder b = new StringBuilder();
				for (Map.Entry<String, String> e : map.entrySet()) b.append(esc(e.getKey())).append('\t').append(esc(e.getValue())).append('\n');
				o.write(b.toString().getBytes(StandardCharsets.UTF_8));
			}
			if (tmp.renameTo(file)) dirty = false;
		} catch (Exception ignored) { }
	}
}

package ru.playsoftware.j2meloader.engine.text;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatic translation for the text editor. Nothing is locked: every address, model name, key and language code is a free field
 * the user can change, and the keys stay on the device.
 */
public class Translator {
	public static final String[] NAMES = {"Google Translate (tanpa kunci)", "MyMemory (tanpa kunci)", "Lingva (tanpa kunci, proksi Google)", "LibreTranslate (alamat sendiri)", "Gemini (kunci API sendiri)"};
	public static final String[] IDS = {"google", "mymemory", "lingva", "libre", "gemini"};
	private static final String[] BASE_DEF = {"", "", "https://lingva.ml", "https://libretranslate.com", "https://generativelanguage.googleapis.com/v1beta"};

	/** Everything the user can set; stored in preferences. */
	public static class Config {
		public int provider;
		public String src = "en", tgt = "id", key = "", model = "gemini-2.0-flash", base = "", email = "", hint = "";
		public boolean keepUpper = true, overwrite = false;
		public int wrapCols = 0;   // games that cut text every N characters: rows of exactly N characters, split at word boundaries
	}

	public static Config load(Context c) {
		SharedPreferences p = c.getSharedPreferences("engine_tr", Context.MODE_PRIVATE);
		Config f = new Config();
		f.provider = p.getInt("prov", 0);
		f.src = p.getString("src", "en");
		f.tgt = p.getString("tgt", "id");
		f.model = p.getString("model", f.model);
		f.email = p.getString("email", "");
		f.hint = p.getString("hint", "");
		f.keepUpper = p.getBoolean("upper", true);
		f.overwrite = p.getBoolean("over", false);
		f.wrapCols = p.getInt("wcols", 0);
		f.key = p.getString("key" + f.provider, "");
		f.base = p.getString("base" + f.provider, BASE_DEF[Math.max(0, Math.min(4, f.provider))]);
		return f;
	}

	/** Per-provider fields (key, address) are read again when the provider changes. */
	public static void loadProvider(Context c, Config f, int prov) {
		SharedPreferences p = c.getSharedPreferences("engine_tr", Context.MODE_PRIVATE);
		f.provider = prov;
		f.key = p.getString("key" + prov, "");
		f.base = p.getString("base" + prov, BASE_DEF[prov]);
	}

	public static void save(Context c, Config f) {
		c.getSharedPreferences("engine_tr", Context.MODE_PRIVATE).edit().putInt("prov", f.provider).putString("src", f.src).putString("tgt", f.tgt)
				.putString("model", f.model).putString("email", f.email).putString("hint", f.hint).putBoolean("upper", f.keepUpper).putBoolean("over", f.overwrite).putInt("wcols", f.wrapCols)
				.putString("key" + f.provider, f.key).putString("base" + f.provider, f.base).apply();
	}

	/** Splits a text into rows of exactly cols characters (padded with spaces) at word boundaries, for games that cut every cols characters. */
	public static String wrapPad(String t, int cols) {
		if (cols < 3 || t == null || t.isEmpty()) return t;
		StringBuilder out = new StringBuilder();
		for (String para : t.split("\n", -1)) {
			int row = 0;
			String[] words = para.split(" ");
			for (String w : words) {
				if (w.isEmpty()) continue;
				while (w.length() > cols) {   // a word longer than a row: break it
					if (row > 0) { pad(out, cols - row); row = 0; }
					out.append(w, 0, cols); w = w.substring(cols);
				}
				if (row > 0 && row + 1 + w.length() > cols) { pad(out, cols - row); row = 0; }
				if (row > 0) { out.append(' '); row++; }
				out.append(w); row += w.length();
			}
			if (row > 0) pad(out, cols - row);
		}
		return out.toString().replaceAll(" +$", "");
	}

	private static void pad(StringBuilder b, int n) { for (int i = 0; i < n; i++) b.append(' '); }

	public static boolean needsKey(int prov) { return prov == 4; }

	private final Config cfg;
	private int tokenCounter;

	public Translator(Config cfg) { this.cfg = cfg; }

	/** Batch size the provider handles in one request. */
	public int batchSize() { return cfg.provider == 4 ? 25 : 1; }

	/** Pause between requests so the free services do not block us. */
	public long delayMs() { return cfg.provider == 0 ? 250 : cfg.provider == 1 ? 700 : cfg.provider == 4 ? 4200 : 400; }

	private static final Pattern PROT = Pattern.compile("%\\d*\\$?[sdif]|\\{\\d+\\}|\\\\n|\\n|<[^>]{1,12}>|#\\d+");

	/** Translates the texts; the result has the same length, null where a text failed. */
	public String[] translate(List<String> in) throws Exception {
		String[] out = new String[in.size()];
		if (cfg.provider == 4) {
			List<String> masked = new ArrayList<>();
			List<List<String>> toks = new ArrayList<>();
			for (String s : in) { List<String> t = new ArrayList<>(); masked.add(s); toks.add(t); }
			String[] r = gemini(masked);
			for (int i = 0; i < out.length && i < r.length; i++) out[i] = finish(in.get(i), r[i]);
			return out;
		}
		for (int i = 0; i < in.size(); i++) {
			String s = in.get(i);
			List<String> toks = new ArrayList<>();
			String m = mask(s, toks);
			String r;
			switch (cfg.provider) {
				case 1: r = myMemory(m); break;
				case 2: r = lingva(m); break;
				case 3: r = libre(m); break;
				default: r = google(m);
			}
			if (r == null) continue;
			String u = unmask(r, toks);
			if (u == null) continue;      // a placeholder was lost: leave this text alone
			out[i] = finish(s, u);
		}
		return out;
	}

	private String mask(String s, List<String> toks) {
		Matcher m = PROT.matcher(s);
		StringBuffer sb = new StringBuffer();
		while (m.find()) { toks.add(m.group()); m.appendReplacement(sb, Matcher.quoteReplacement(" XQ" + (toks.size() - 1) + "Z ")); }
		m.appendTail(sb);
		return sb.toString();
	}

	private String unmask(String r, List<String> toks) {
		for (int i = 0; i < toks.size(); i++) {
			Matcher m = Pattern.compile("\\s*[Xx][Qq]\\s*" + i + "\\s*[Zz]\\s*").matcher(r);
			if (!m.find()) return null;
			r = m.replaceFirst(Matcher.quoteReplacement(toks.get(i)));
		}
		return r.trim();
	}

	private String finish(String src, String r) {
		if (r == null) return null;
		r = r.trim();
		if (r.isEmpty()) return null;
		if (cfg.keepUpper && src.equals(src.toUpperCase()) && !src.equals(src.toLowerCase())) r = r.toUpperCase();
		return r;
	}

	// ---- providers ----

	private String google(String q) throws Exception {
		String u = "https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&sl=" + enc(src()) + "&tl=" + enc(cfg.tgt) + "&q=" + enc(q);
		JSONArray a = new JSONArray(get(u, null));
		JSONArray parts = a.getJSONArray(0);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < parts.length(); i++) { Object o = parts.get(i); if (o instanceof JSONArray) sb.append(((JSONArray) o).optString(0, "")); }
		return sb.toString();
	}

	private String myMemory(String q) throws Exception {
		if (q.getBytes(StandardCharsets.UTF_8).length > 480) throw new Exception("MyMemory membatasi 500 byte per teks; gunakan penyedia lain untuk teks panjang");
		String u = "https://api.mymemory.translated.net/get?q=" + enc(q) + "&langpair=" + enc(src()) + "%7C" + enc(cfg.tgt) + (cfg.email.isEmpty() ? "" : "&de=" + enc(cfg.email));
		JSONObject o = new JSONObject(get(u, null));
		int st = o.optInt("responseStatus", 200);
		if (st != 200) throw new Exception("MyMemory: " + o.optString("responseDetails", "status " + st));
		return o.getJSONObject("responseData").optString("translatedText", null);
	}

	private String lingva(String q) throws Exception {
		String u = trim(cfg.base.isEmpty() ? BASE_DEF[2] : cfg.base) + "/api/v1/" + enc(src()) + "/" + enc(cfg.tgt) + "/" + enc(q).replace("+", "%20");
		return new JSONObject(get(u, null)).optString("translation", null);
	}

	private String libre(String q) throws Exception {
		JSONObject b = new JSONObject().put("q", q).put("source", src()).put("target", cfg.tgt).put("format", "text");
		if (!cfg.key.isEmpty()) b.put("api_key", cfg.key);
		String r = post(trim(cfg.base.isEmpty() ? BASE_DEF[3] : cfg.base) + "/translate", b.toString(), null);
		return new JSONObject(r).optString("translatedText", null);
	}

	private String[] gemini(List<String> in) throws Exception {
		if (cfg.key.isEmpty()) throw new Exception("Kunci API Gemini belum diisi");
		JSONArray arr = new JSONArray();
		for (String s : in) arr.put(s);
		String prompt = "Translate each string in this JSON array from " + (cfg.src.equals("auto") ? "the detected language" : cfg.src) + " to " + cfg.tgt
				+ ". The strings are user-interface texts of a small mobile video game. Keep placeholders such as %d, %s, {0}, # and newlines untouched, keep ALL-CAPS strings in capitals, "
				+ "keep each translation about as short as the original and do not add explanations." + (cfg.hint.isEmpty() ? "" : " " + cfg.hint)
				+ " Answer with ONLY a JSON array of strings with exactly " + in.size() + " items in the same order.\n" + arr;
		JSONObject body = new JSONObject()
				.put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))))
				.put("generationConfig", new JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2));
		String base = trim(cfg.base.isEmpty() ? BASE_DEF[4] : cfg.base);
		String url = base + "/models/" + cfg.model.trim() + ":generateContent";
		String r = null;
		for (int attempt = 0; attempt < 4; attempt++) {
			try { r = post(url, body.toString(), cfg.key.trim()); break; }
			catch (HttpErr e) { if (e.code != 429 && e.code < 500) throw e; Thread.sleep(6000L * (attempt + 1)); if (attempt == 3) throw e; }
		}
		JSONObject o = new JSONObject(r);
		JSONArray cand = o.optJSONArray("candidates");
		if (cand == null || cand.length() == 0) throw new Exception("Gemini tidak memberi jawaban: " + r.substring(0, Math.min(200, r.length())));
		String text = cand.getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim();
		if (text.startsWith("```")) { text = text.replaceAll("^```[a-zA-Z]*", "").replaceAll("```$", "").trim(); }
		JSONArray res = new JSONArray(text);
		if (res.length() != in.size()) throw new Exception("Gemini mengembalikan " + res.length() + " dari " + in.size() + " teks");
		String[] out = new String[res.length()];
		for (int i = 0; i < out.length; i++) out[i] = res.optString(i, null);
		return out;
	}

	// ---- http ----

	public static class HttpErr extends Exception {
		final int code;
		HttpErr(int code, String m) { super("HTTP " + code + ": " + m); this.code = code; }
	}

	private String src() { return cfg.src.isEmpty() ? "auto" : cfg.src; }
	private static String trim(String s) { s = s.trim(); while (s.endsWith("/")) s = s.substring(0, s.length() - 1); return s; }
	private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

	private static String get(String url, String key) throws Exception { return http(url, null, key); }
	private static String post(String url, String body, String key) throws Exception { return http(url, body, key); }

	private static String http(String url, String body, String key) throws Exception {
		HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
		c.setConnectTimeout(15000);
		c.setReadTimeout(40000);
		c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) J2ME-Loader");
		if (key != null) c.setRequestProperty("x-goog-api-key", key);
		if (body != null) {
			c.setRequestMethod("POST");
			c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
			try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
		}
		int code = c.getResponseCode();
		InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		if (in != null) { byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) bo.write(b, 0, n); in.close(); }
		String s = new String(bo.toByteArray(), StandardCharsets.UTF_8);
		if (code >= 400) throw new HttpErr(code, s.length() > 200 ? s.substring(0, 200) : s);
		return s;
	}
}

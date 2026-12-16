package ru.playsoftware.j2meloader.engine.text;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Builds a new JAR from the original one with the user's translations applied:
 * - string literals in .class files are replaced (the constant pool gets new entries, existing ones stay untouched);
 * - plain UTF-8 text resources have the matching text replaced;
 * - the whole table is also stored as META-INF/jl-translate.tsv, which the engine applies at draw time. That covers
 *   texts that only exist after the game decoded/decompressed them or builds them at runtime.
 */
public final class JarPatcher {
	public static final String OVERLAY = "META-INF/jl-translate.tsv";

	public static final class Result {
		public int classStrings, classesPatched, resourcesPatched, overlayPairs, tablesPatched, runFiles;
	}

	private static final String[] TEXT_EXT = {".txt", ".properties", ".xml", ".csv", ".json", ".lng", ".lang", ".ini", ".html", ".htm"};

	public static Result build(File in, Map<String, String> pairs, String overlay, OutputStream out, boolean keepSize) throws IOException {
		Result r = new Result();
		Map<String, String> p = new HashMap<>();
		for (Map.Entry<String, String> e : pairs.entrySet())
			if (!e.getValue().isEmpty() && !e.getValue().equals(e.getKey())) p.put(e.getKey(), e.getValue());
		List<String> longFirst = new ArrayList<>(p.keySet());
		Collections.sort(longFirst, (a, b) -> b.length() - a.length());
		for (String l : overlay.split("\n")) if (l.indexOf('\t') > 0) r.overlayPairs++;
		try (ZipFile zf = new ZipFile(in); ZipOutputStream zo = new ZipOutputStream(out)) {
			boolean sawOverlay = false;
			// pass 1: rebuild the text tables first; the new section sizes are needed to fix small index files (hdr)
			Map<String, byte[]> tables = new HashMap<>();
			List<int[]> layout = new ArrayList<>();
			if (!p.isEmpty()) {
				for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
					ZipEntry e = en.nextElement();
					String nm = e.getName();
					if (e.isDirectory() || nm.indexOf('.') >= 0 || nm.indexOf('/') >= 0 || e.getSize() < 40 || e.getSize() > 800000) continue;
					byte[] data;
					try (InputStream is = zf.getInputStream(e)) { data = readAll(is); }
					byte[] nd = patchTable(data, p, keepSize, layout);
					if (nd != null) tables.put(nm, nd);
				}
			}
			for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
				ZipEntry e = en.nextElement();
				String name = e.getName();
				String up = name.toUpperCase();
				if (up.startsWith("META-INF/") && (up.endsWith(".SF") || up.endsWith(".RSA") || up.endsWith(".DSA") || up.endsWith(".EC"))) continue;   // signature would not match any more
				if (name.equals(OVERLAY)) { sawOverlay = true; continue; }
				ZipEntry ne = new ZipEntry(name);
				if (e.isDirectory()) {
					zo.putNextEntry(ne);
					zo.closeEntry();
					continue;
				}
				byte[] data;
				try (InputStream is = zf.getInputStream(e)) { data = readAll(is); }
				if (!p.isEmpty()) {
					String lower = name.toLowerCase();
					if (lower.endsWith(".class")) {
						try {
							int[] cnt = new int[1];
							byte[] nd = patchClass(data, p, cnt);
							if (nd != null) { data = nd; r.classStrings += cnt[0]; r.classesPatched++; }
						} catch (Exception ignored) { /* leave the class as it was */ }
					} else if (isText(lower)) {
						byte[] nd = patchText(data, p, longFirst);
						if (nd != null) { data = nd; r.resourcesPatched++; }
					} else if (!isMedia(lower)) {
						byte[] nd = tables.containsKey(name) ? tables.get(name) : patchTable(data, p, keepSize, new ArrayList<>());
						if (nd != null) { data = nd; r.tablesPatched++; }
						else if (!isTable(data)) {
							nd = patchIndex(data, layout);
							if (nd != null) { data = nd; r.runFiles++; }
							nd = patchRuns(data, p);
							if (nd != null) { data = nd; r.runFiles++; }
						}
					}
				}
				zo.putNextEntry(ne);
				zo.write(data);
				zo.closeEntry();
			}
			if (!overlay.isEmpty()) {
				zo.putNextEntry(new ZipEntry(OVERLAY));
				zo.write(overlay.getBytes(StandardCharsets.UTF_8));
				zo.closeEntry();
			}
		}
		return r;
	}

	private static boolean isText(String lower) {
		for (String x : TEXT_EXT) if (lower.endsWith(x)) return true;
		return false;
	}

	/** The byte length of every text section is kept in a small index file (hdr) by EA-style games: follow the rebuilt tables. */
	static byte[] patchIndex(byte[] d, List<int[]> layout) {
		if (layout.isEmpty() || d.length < 8 || d.length > 4096) return null;
		byte[] o = d.clone();
		boolean changed = false;
		for (int[] pr : layout) {
			if (pr[0] < 300 || pr[0] == pr[1] || pr[1] > 65535) continue;
			boolean dup = false;
			for (int[] q : layout) if (q[0] == pr[0] && q[1] != pr[1]) dup = true;
			if (dup) continue;
			int at = -1, hits = 0;
			for (int i = 0; i + 1 < d.length; i++) if ((((d[i] & 0xFF) << 8) | (d[i + 1] & 0xFF)) == pr[0]) { at = i; hits++; }
			if (hits != 1) continue;
			o[at] = (byte) (pr[1] >> 8);
			o[at + 1] = (byte) pr[1];
			changed = true;
		}
		return changed ? o : null;
	}

	private static boolean isTable(byte[] d) {
		return d.length >= 40 && d[0] == 0 && d[1] == 0 && parse(d, 0, new ArrayList<>(), new int[]{4000});
	}

	/** Plain text runs inside binary data (C-style strings): replaced in place when the translation is not longer. */
	static byte[] patchRuns(byte[] d, Map<String, String> p) {
		if (d.length < 16 || d.length > 700000) return null;
		int c0 = d[0] & 0xFF, c1 = d[1] & 0xFF;
		if (c0 == 0x89 || (c0 == 0xFF && c1 == 0xD8) || (c0 == 'G' && c1 == 'I') || (c0 == 'R' && c1 == 'I') || (c0 == 'M' && c1 == 'T') || (c0 == 'P' && c1 == 'K')) return null;
		byte[] o = d.clone();
		boolean changed = false;
		int n = d.length, i = 0;
		while (i < n) {
			if (!runByte(d[i])) { i++; continue; }
			int j = i, letters = 0, hi = 0, spaces = 0;
			while (j < n && runByte(d[j])) {
				int c = d[j] & 0xFF;
				if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) letters++; else if (c == ' ') spaces++; else if (c >= 0x80) hi++;
				j++;
			}
			int L = j - i;
			if (i >= 1 && L >= 5 && ((((d[i - 1] & 0xFF) << 8) | (d[i] & 0xFF)) == L - 1)) {   // readUTF-style u16 length in front: not part of the text
				int c = d[i] & 0xFF;
				if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) letters--; else if (c == ' ') spaces--; else if (c >= 0x80) hi--;
				i++; L--;
			}
			if (L >= 4 && letters >= 4 && (letters + spaces) * 10 >= L * 7 && hi * 4 <= L) {
				String k = new String(d, i, L, StandardCharsets.ISO_8859_1);
				String rep = p.get(k);
				if (rep != null) {
					byte[] rb = rep.getBytes(StandardCharsets.ISO_8859_1);
					if (rb.length <= L) {
						byte fill = (j < n && d[j] == 0) ? 0 : (byte) ' ';
						for (int x = 0; x < L; x++) o[i + x] = x < rb.length ? rb[x] : fill;
						changed = true;
					}
				}
			}
			i = j;
		}
		return changed ? o : null;
	}

	private static boolean runByte(byte b) {
		int c = b & 0xFF;
		return (c >= 0x20 && c < 0x7F) || c >= 0xA0;
	}

	private static boolean isMedia(String lower) {
		for (String x : new String[]{".png", ".jpg", ".gif", ".mid", ".midi", ".wav", ".amr", ".mp3", ".mp4", ".3gp", ".mf", ".jar"}) if (lower.endsWith(x)) return true;
		return false;
	}

	/** One section of a text table: m u16 offsets at p, text of length L at bs; eof = the last string runs to the end. */
	private static final class Sec { int p, m, bs, L; boolean eof; }

	private static boolean parse(byte[] d, int p, List<Sec> secs, int[] budget) {
		int n = d.length;
		if (p >= n) return true;
		if (p + 4 > n || u16(d, p) != 0) return false;
		int prev = 0;
		for (int m = 2; p + 2 * m <= n && m <= 6000; m++) {
			int b = u16(d, p + 2 * (m - 1));
			if (b < prev) break;
			prev = b;
			int end = p + 2 * m + b;
			if (end <= n && (end == n || (end + 4 <= n && u16(d, end) == 0))) {
				if (--budget[0] < 0) return false;
				Sec sc = new Sec();
				sc.p = p; sc.m = m; sc.bs = p + 2 * m; sc.L = b; sc.eof = false;
				secs.add(sc);
				if (parse(d, end, secs, budget)) return true;
				secs.remove(secs.size() - 1);
			}
		}
		prev = 0;
		for (int k = 2; k < (n - p) / 2 && k <= 6000; k++) {
			int b = u16(d, p + 2 * (k - 1));
			if (b < prev) break;
			prev = b;
			int st = p + 2 * k;
			if (st + 8 > n) break;
			boolean pr = true;
			for (int j = 0; j < 8; j++) if ((d[st + j] & 0xFF) < 32 || (d[st + j] & 0xFF) > 126) { pr = false; break; }
			if (pr && prev <= n - st) {
				Sec sc = new Sec();
				sc.p = p; sc.m = k; sc.bs = st; sc.L = n - st; sc.eof = true;
				secs.add(sc);
				return true;
			}
		}
		return false;
	}

	/**
	 * Text tables of EA-style games: sections of u16 big-endian string start offsets followed by the strings packed back to
	 * back. Returns the file rebuilt with the translations, or null when this is not such a table / nothing matches.
	 */
	static byte[] patchTable(byte[] d, Map<String, String> p, boolean keepSize, List<int[]> layout) {
		int len = d.length;
		if (len < 40 || len > 800000 || d[0] != 0 || d[1] != 0) return null;
		List<Sec> secs = new ArrayList<>();
		if (!parse(d, 0, secs, new int[]{4000}) || secs.isEmpty()) return null;
		boolean hi = false;
		for (Sec sc : secs) for (int i = sc.bs; i < sc.bs + sc.L; i++) if ((d[i] & 0xFF) >= 0x80) { hi = true; break; }
		java.nio.charset.Charset cs = StandardCharsets.ISO_8859_1;
		if (hi) {
			try {
				for (Sec sc : secs) StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(d, sc.bs, sc.L));
				cs = StandardCharsets.UTF_8;
			} catch (CharacterCodingException e) { /* Latin-1 */ }
		}
		ByteArrayOutputStream nd = new ByteArrayOutputStream(len + 256);
		boolean changed = false;
		for (Sec sc : secs) {
			int nStr = sc.eof ? sc.m : sc.m - 1;
			byte[][] out = new byte[nStr][];
			boolean ch = false;
			int total = 0;
			for (int i = 0; i < nStr; i++) {
				int a = u16(d, sc.p + 2 * i);
				int b = (i + 1 < nStr || !sc.eof) ? u16(d, sc.p + 2 * (i + 1)) : sc.L;
				String t = new String(d, sc.bs + a, b - a, cs);
				String rep = p.get(t);
				byte[] rb = rep == null ? null : rep.getBytes(cs);
				if (rb != null && keepSize) { if (rb.length > b - a) rb = null; else { byte[] pd = new byte[b - a]; java.util.Arrays.fill(pd, (byte) ' '); System.arraycopy(rb, 0, pd, 0, rb.length); rb = pd; } }
				if (rb != null) { out[i] = rb; ch = true; }
				else { out[i] = new byte[b - a]; System.arraycopy(d, sc.bs + a, out[i], 0, b - a); }
				total += out[i].length;
			}
			if (!ch || total > 65535) { nd.write(d, sc.p, sc.bs + sc.L - sc.p); continue; }
			changed = true;
			layout.add(new int[]{sc.L, total});
			int off = 0;
			for (int i = 0; i < nStr; i++) { nd.write(off >> 8); nd.write(off); off += out[i].length; }
			if (!sc.eof) { nd.write(off >> 8); nd.write(off); }
			for (byte[] o : out) nd.write(o, 0, o.length);
		}
		return changed ? nd.toByteArray() : null;
	}

	private static int u16(byte[] d, int i) {
		return ((d[i] & 0xFF) << 8) | (d[i + 1] & 0xFF);
	}

	private static byte[] readAll(InputStream in) throws IOException {
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		byte[] b = new byte[8192];
		int n;
		while ((n = in.read(b)) > 0) o.write(b, 0, n);
		return o.toByteArray();
	}

	private static byte[] patchText(byte[] data, Map<String, String> p, List<String> keys) {
		String s;
		try {
			s = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
					.decode(ByteBuffer.wrap(data)).toString();
		} catch (CharacterCodingException e) {
			return null;
		}
		String o = s;
		for (String k : keys) if (k.length() >= 3 && o.contains(k)) o = o.replace(k, p.get(k));
		return o.equals(s) ? null : o.getBytes(StandardCharsets.UTF_8);
	}

	/** Returns the patched class, or null when it holds none of the strings. */
	static byte[] patchClass(byte[] cls, Map<String, String> p, int[] count) throws IOException {
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(cls));
		if (in.readInt() != 0xCAFEBABE) return null;
		in.readUnsignedShort();
		in.readUnsignedShort();
		int n = in.readUnsignedShort();
		int[] tag = new int[n];
		int[] utfStart = new int[n];       // offset of the Utf8 entry (at its tag byte)
		String[] utf = new String[n];
		int[] strIdx = new int[n];          // for tag 8: index of the utf8 entry
		int[] strPos = new int[n];          // for tag 8: offset of the 2-byte index
		int pos = 10;
		for (int i = 1; i < n; i++) {
			int t = in.readUnsignedByte();
			tag[i] = t;
			int entryStart = pos;
			pos += 1;
			switch (t) {
				case 1: {
					int len = in.readUnsignedShort();
					byte[] b = new byte[len];
					in.readFully(b);
					utfStart[i] = entryStart;
					try {
						DataInputStream d = new DataInputStream(new ByteArrayInputStream(concat(len, b)));
						utf[i] = d.readUTF();
					} catch (Exception e) { utf[i] = null; }
					pos += 2 + len;
					break;
				}
				case 3: case 4: in.readInt(); pos += 4; break;
				case 5: case 6: in.readLong(); pos += 8; i++; break;
				case 7: case 19: case 20: in.readUnsignedShort(); pos += 2; break;
				case 8: strPos[i] = pos; strIdx[i] = in.readUnsignedShort(); pos += 2; break;
				case 9: case 10: case 11: case 12: case 17: case 18: in.readInt(); pos += 4; break;
				case 15: in.readUnsignedByte(); in.readUnsignedShort(); pos += 3; break;
				case 16: in.readUnsignedShort(); pos += 2; break;
				default: throw new IOException("bad constant tag " + t);
			}
		}
		int cpEnd = pos;
		// find replacements
		Map<String, Integer> added = new HashMap<>();
		List<byte[]> newEntries = new ArrayList<>();
		int[] newIndex = new int[n];
		int next = n;
		int hits = 0;
		for (int i = 1; i < n; i++) {
			if (tag[i] != 8) continue;
			int u = strIdx[i];
			if (u <= 0 || u >= n || utf[u] == null) continue;
			String rep = p.get(utf[u]);
			if (rep == null) continue;
			Integer idx = added.get(rep);
			if (idx == null) {
				ByteArrayOutputStream bo = new ByteArrayOutputStream();
				DataOutputStream d = new DataOutputStream(bo);
				try {
					d.writeByte(1);
					d.writeUTF(rep);
				} catch (IOException tooLong) { continue; }
				if (next >= 65535) continue;
				newEntries.add(bo.toByteArray());
				idx = next++;
				added.put(rep, idx);
			}
			newIndex[i] = idx;
			hits++;
		}
		if (hits == 0) return null;
		ByteArrayOutputStream bo = new ByteArrayOutputStream(cls.length + 256);
		bo.write(cls, 0, 8);
		bo.write(next >> 8);
		bo.write(next);
		byte[] mod = new byte[cpEnd - 10];
		System.arraycopy(cls, 10, mod, 0, mod.length);
		for (int i = 1; i < n; i++) {
			if (newIndex[i] != 0) {
				int o = strPos[i] - 10;
				mod[o] = (byte) (newIndex[i] >> 8);
				mod[o + 1] = (byte) newIndex[i];
			}
		}
		bo.write(mod, 0, mod.length);
		for (byte[] b : newEntries) bo.write(b, 0, b.length);
		bo.write(cls, cpEnd, cls.length - cpEnd);
		count[0] = hits;
		return bo.toByteArray();
	}

	private static byte[] concat(int len, byte[] b) {
		byte[] r = new byte[2 + len];
		r[0] = (byte) (len >> 8);
		r[1] = (byte) len;
		System.arraycopy(b, 0, r, 2, len);
		return r;
	}
}

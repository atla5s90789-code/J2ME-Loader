package ru.playsoftware.j2meloader.engine.text;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Looks for debug / cheat switches the game already contains. Two signals, found by reading the bytecode (no game code is run):
 * 1. a static flag that guards code which mentions a cheat-like text ("CHEAT", "GOD MODE", "UNLOCK ALL" ... in several languages), and
 * 2. a static flag whose name is itself cheat-like (games that are not obfuscated).
 * Turning a result on simply writes the flag in the running game.
 */
public class CheatScanner {
	public static class Cheat {
		public String cls, field;     // internal class name (a/b/C) and the static field
		public int on;                // value that enables it (1 / 0)
		public String label;          // what the guarded code says or the flag name
		public String where;          // class.method where it was found
		public int score;             // higher = more likely a real cheat/debug switch
		public String id() { return cls + "." + field; }
	}

	private static final String[] WORDS = {"cheat", "debug", "god mode", "godmode", "god-mode", "invincib", "invulner", "immortal", "unlimited", "infinite", "unlock all", "unlock",
			"level select", "select level", "skip level", "all levels", "free money", "add money", "give money", "money", "noclip", "no clip", "test mode", "dev mode", "developer", "secret",
			"trucos", "truco", "triche", "trucchi", "kode", "code cheat", "debug menu", "show fps", "fps", "invincible", "ammo", "full health", "bypass", "hack", "all weapons", "all cars", "all tracks", "all items"};
	private static final String[] NAME_WORDS = {"debug", "cheat", "god", "invinc", "unlimit", "infinite", "unlockall", "unlock", "noclip", "showfps", "testmode", "devmode", "freeplay", "allunlocked", "immortal"};

	public static List<Cheat> scan(File jar) throws Exception {
		Map<String, Cheat> out = new LinkedHashMap<>();
		try (ZipFile z = new ZipFile(jar)) {
			java.util.Enumeration<? extends ZipEntry> en = z.entries();
			List<Cls> all = new ArrayList<>();
			while (en.hasMoreElements()) {
				ZipEntry e = en.nextElement();
				if (!e.getName().endsWith(".class") || e.getSize() > 2_000_000) continue;
				byte[] d;
				try (InputStream in = z.getInputStream(e)) { d = readAll(in); }
				try { Cls c = parse(d); if (c != null) all.add(c); } catch (Throwable t) { /* skip broken class */ }
			}
			Map<String, List<Site>> callers = new HashMap<>();
			for (Cls c : all) for (Meth m : c.methods) for (Site s : m.calls) callers.computeIfAbsent(s.key, k -> new ArrayList<>()).add(new Site(c, m, s.pc, s.key));
			for (Cls c : all) {
				// 1. flags named like cheats
				for (Fld f : c.fields) {
					if ((f.acc & 8) == 0 || !(f.desc.equals("Z") || f.desc.equals("I") || f.desc.equals("B"))) continue;
					String ln = f.name.toLowerCase(Locale.ROOT);
					for (String w : NAME_WORDS) if (ln.contains(w)) { add(out, c.name, f.name, 1, f.name, c.name + " (nama field)", 60); break; }
				}
				// 2. flags guarding code that talks about cheats
				for (Meth m : c.methods) {
					for (Str s : m.strings) {
						int sc = score(s.text);
						if (sc == 0) continue;
						Guard g = guardBefore(c, m, s.pc);
						if (g != null) add(out, g.cls, g.field, g.on, s.text, c.name + "." + m.name, sc + 30);
						else if (m.codeLen > 0) {
							List<Site> cs = callers.get(c.name + "." + m.name + m.desc);
							if (cs != null) for (Site site : cs) {
								Guard g2 = guardBefore(site.cls, site.meth, site.pc);
								if (g2 != null) add(out, g2.cls, g2.field, g2.on, s.text, c.name + "." + m.name + " <- " + site.cls.name + "." + site.meth.name, sc + 20);
							}
						}
					}
				}
			}
		}
		List<Cheat> r = new ArrayList<>(out.values());
		r.sort((a, b) -> b.score - a.score);
		return r;
	}

	public static class Combo {
		public String where; public int[] keys;
		public String text() { StringBuilder b = new StringBuilder(); for (int k : keys) { if (b.length() > 0) b.append(' '); b.append(keyName(k)); } return b.toString(); }
	}

	public static String keyName(int k) {
		switch (k) { case -1: return "↑"; case -2: return "↓"; case -3: return "←"; case -4: return "→"; case -5: return "OK"; case -6: return "SoftL"; case -7: return "SoftR"; case 42: return "*"; case 35: return "#"; }
		return k >= 48 && k <= 57 ? String.valueOf((char) k) : "?" + k;
	}

	/** Key sequences hard-coded in the game (arrays of key codes), the way cheat codes are usually stored. */
	public static List<Combo> combos(File jar) throws Exception {
		List<Combo> out = new ArrayList<>();
		java.util.Set<String> seen = new java.util.HashSet<>();
		try (ZipFile z = new ZipFile(jar)) {
			java.util.Enumeration<? extends ZipEntry> en = z.entries();
			while (en.hasMoreElements()) {
				ZipEntry e = en.nextElement();
				if (!e.getName().endsWith(".class") || e.getSize() > 2_000_000) continue;
				byte[] d;
				try (InputStream in = z.getInputStream(e)) { d = readAll(in); }
				Cls c;
				try { c = parse(d); } catch (Throwable t) { continue; }
				if (c == null) continue;
				boolean keyCls = false;
				for (Meth m : c.methods) if (m.name.startsWith("key") && m.desc.equals("(I)V") || m.name.equals("handleKey")) keyCls = true;
				for (Meth m : c.methods) {
					for (int[] k : m.combos) {
						boolean special = false;
						for (int v : k) if (v < 48 || v == 35 || v == 42) special = true;
						if (!keyCls && !special) continue;   // digits-only arrays outside a key handler are mostly data tables
						Combo cb = new Combo(); cb.keys = k; cb.where = c.name + "." + m.name;
						if (seen.add(cb.text())) out.add(cb);
					}
					boolean keyish = m.name.toLowerCase(Locale.ROOT).contains("key");
					for (Str st : m.strings) {
						String t = st.text;
						if (!keyish || t.length() < 4 || t.length() > 16 || !t.matches("[0-9#*]+")) continue;
						int[] k = new int[t.length()];
						for (int i = 0; i < k.length; i++) k[i] = t.charAt(i);
						Combo cb = new Combo(); cb.keys = k; cb.where = c.name + "." + m.name;
						if (seen.add(cb.text())) out.add(cb);
					}
				}
			}
		}
		return out;
	}

	private static void add(Map<String, Cheat> out, String cls, String field, int on, String label, String where, int score) {
		String id = cls + "." + field;
		Cheat c = out.get(id);
		if (c == null) { c = new Cheat(); c.cls = cls; c.field = field; c.on = on; c.label = label; c.where = where; c.score = score; out.put(id, c); }
		else if (score > c.score) { c.label = label; c.where = where; c.score = score; }
	}

	private static int score(String s) {
		if (s.length() < 3 || s.length() > 48) return 0;
		String l = s.toLowerCase(Locale.ROOT);
		int best = 0;
		for (String w : WORDS) if (l.contains(w)) {
			int v = (w.equals("fps") || w.equals("money") || w.equals("unlock") || w.equals("secret") || w.equals("code") || w.equals("kode") || w.equals("ammo")) ? 10 : 40;
			if (l.equals(w)) v += 5;
			best = Math.max(best, v);
		}
		return best;
	}

	// ---- bytecode ----

	private static class Fld { String name, desc; int acc; }
	private static class Str { String text; int pc; }
	private static class Site { Cls cls; Meth meth; int pc; String key; Site(Cls c, Meth m, int pc, String k) { cls = c; meth = m; this.pc = pc; key = k; } }
	private static class Meth { String name, desc; int acc; byte[] code; int codeLen; List<Str> strings = new ArrayList<>(); List<Site> calls = new ArrayList<>(); List<int[]> combos = new ArrayList<>(); }
	private static class Cls { String name; Object[] cp; int[] tag; List<Fld> fields = new ArrayList<>(); List<Meth> methods = new ArrayList<>(); }
	private static class Guard { String cls, field; int on; }

	private static byte[] readAll(InputStream in) throws Exception {
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		byte[] b = new byte[8192]; int n;
		while ((n = in.read(b)) > 0) o.write(b, 0, n);
		return o.toByteArray();
	}

	private static Cls parse(byte[] d) throws Exception {
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(d));
		if (in.readInt() != 0xCAFEBABE) return null;
		in.readUnsignedShort(); in.readUnsignedShort();
		int n = in.readUnsignedShort();
		Cls c = new Cls();
		c.cp = new Object[n]; c.tag = new int[n];
		for (int i = 1; i < n; i++) {
			int t = in.readUnsignedByte();
			c.tag[i] = t;
			switch (t) {
				case 1: c.cp[i] = in.readUTF(); break;
				case 3: case 4: in.readInt(); break;
				case 5: case 6: in.readLong(); i++; break;
				case 7: case 8: c.cp[i] = in.readUnsignedShort(); break;
				case 9: case 10: case 11: case 12: c.cp[i] = new int[] {in.readUnsignedShort(), in.readUnsignedShort()}; break;
				default: throw new Exception("tag " + t);
			}
		}
		in.readUnsignedShort();
		int self = in.readUnsignedShort();
		in.readUnsignedShort();
		int ni = in.readUnsignedShort();
		for (int i = 0; i < ni; i++) in.readUnsignedShort();
		c.name = className(c, self);
		int nf = in.readUnsignedShort();
		for (int i = 0; i < nf; i++) {
			Fld f = new Fld();
			f.acc = in.readUnsignedShort(); f.name = (String) c.cp[in.readUnsignedShort()]; f.desc = (String) c.cp[in.readUnsignedShort()];
			skipAttrs(in);
			c.fields.add(f);
		}
		int nm = in.readUnsignedShort();
		for (int i = 0; i < nm; i++) {
			Meth m = new Meth();
			m.acc = in.readUnsignedShort(); m.name = (String) c.cp[in.readUnsignedShort()]; m.desc = (String) c.cp[in.readUnsignedShort()];
			int na = in.readUnsignedShort();
			for (int a = 0; a < na; a++) {
				String an = (String) c.cp[in.readUnsignedShort()];
				int len = in.readInt();
				if (an.equals("Code")) {
					in.readUnsignedShort(); in.readUnsignedShort();
					int cl = in.readInt();
					m.code = new byte[cl]; in.readFully(m.code); m.codeLen = cl;
					int ne = in.readUnsignedShort();
					in.skipBytes(ne * 8);
					skipAttrs(in);
					analyse(c, m);
				} else in.skipBytes(len);
			}
			c.methods.add(m);
		}
		return c;
	}

	private static void skipAttrs(DataInputStream in) throws Exception {
		int na = in.readUnsignedShort();
		for (int a = 0; a < na; a++) { in.readUnsignedShort(); in.skipBytes(in.readInt()); }
	}

	private static String className(Cls c, int idx) { return (String) c.cp[(Integer) c.cp[idx]]; }

	private static String[] ref(Cls c, int idx) {   // {class, name, desc}
		int[] r = (int[]) c.cp[idx];
		int[] nt = (int[]) c.cp[r[1]];
		return new String[] {className(c, r[0]), (String) c.cp[nt[0]], (String) c.cp[nt[1]]};
	}

	/** Length of the instruction at pc, or -1 when the opcode is unknown. */
	static int insLen(byte[] code, int pc) {
		int op = code[pc] & 0xFF;
		switch (op) {
			case 16: case 18: case 21: case 22: case 23: case 24: case 25: case 54: case 55: case 56: case 57: case 58: case 169: case 188: return 2;
			case 17: case 19: case 20: case 132: case 178: case 179: case 180: case 181: case 182: case 183: case 184: case 187: case 189: case 192: case 193: return 3;
			case 197: return 4;
			case 185: case 200: case 201: return 5;
			case 196: return (code[pc + 1] & 0xFF) == 132 ? 6 : 4;
			case 170: {
				int p = (pc + 4) & ~3;
				int lo = i32(code, p + 4), hi = i32(code, p + 8);
				return p + 12 + (hi - lo + 1) * 4 - pc;
			}
			case 171: {
				int p = (pc + 4) & ~3;
				int n = i32(code, p + 4);
				return p + 8 + n * 8 - pc;
			}
		}
		if (op >= 153 && op <= 168) return 3;   // branches / jsr
		if (op >= 198 && op <= 199) return 3;
		return 1;
	}

	private static int i32(byte[] c, int p) { return ((c[p] & 0xFF) << 24) | ((c[p + 1] & 0xFF) << 16) | ((c[p + 2] & 0xFF) << 8) | (c[p + 3] & 0xFF); }
	private static int u16(byte[] c, int p) { return ((c[p] & 0xFF) << 8) | (c[p + 1] & 0xFF); }

	/** Collects the text constants and the calls of a method. */
	private static void analyse(Cls c, Meth m) {
		byte[] code = m.code;
		int[] pv = new int[3], po = new int[3];   // the last three instructions: opcode and constant value
		java.util.ArrayList<Integer> run = new java.util.ArrayList<>(); runOp = 0;
		for (int pc = 0; pc < code.length;) {
			int op = code[pc] & 0xFF, len = insLen(code, pc);
			if (len <= 0) break;
			if (op == 79 || op == 84 || op == 85 || op == 86) {   // iastore/bastore/castore/sastore: dup, index, value, store = an array initialiser
				if (po[1] == 1000 && po[0] == 1000 && po[2] == 89) {
					int idx = pv[1], val = pv[0];
					if (idx == 0) { flushRun(m, run); }
					if (run.isEmpty()) runOp = op;
					if (idx == run.size()) run.add(val); else flushRun(m, run);
				} else flushRun(m, run);
			}
			po[2] = po[1]; pv[2] = pv[1]; po[1] = po[0]; pv[1] = pv[0];
			if (op >= 2 && op <= 8) { po[0] = 1000; pv[0] = op - 3; }
			else if (op == 16) { po[0] = 1000; pv[0] = code[pc + 1]; }
			else if (op == 17) { po[0] = 1000; pv[0] = (short) u16(code, pc + 1); }
			else { po[0] = op; pv[0] = 0; }
			if (op == 18 || op == 19) {
				int idx = op == 18 ? code[pc + 1] & 0xFF : u16(code, pc + 1);
				if (idx < c.tag.length && c.tag[idx] == 8) { Str s = new Str(); s.text = (String) c.cp[(Integer) c.cp[idx]]; s.pc = pc; m.strings.add(s); }
			} else if (op >= 182 && op <= 184) {
				int idx = u16(code, pc + 1);
				if (idx < c.tag.length && (c.tag[idx] == 10 || c.tag[idx] == 11)) {
					String[] r = ref(c, idx);
					m.calls.add(new Site(c, m, pc, r[0] + "." + r[1] + r[2]));
				}
			}
			pc += len;
		}
		flushRun(m, run);
	}

	/** A finished array initialiser: kept when it is a plausible key sequence (a cheat code), not a keypad table. */
	private static int runOp;
	private static void flushRun(Meth m, java.util.ArrayList<Integer> run) {
		int n = run.size();
		if (n >= 4 && n <= 24) {
			boolean ok = true, same = true, asc = true, special = false;
			for (int i = 0; i < n; i++) {
				int v = run.get(i);
				if (!((v >= 48 && v <= 57) || v == 35 || v == 42 || (v <= -1 && v >= -7))) { ok = false; break; }
				if (v != run.get(0)) same = false;
				if (v < 48 || v == 35 || v == 42) special = true;
				if (i > 0 && v != run.get(i - 1) + 1) asc = false;
			}
			if (ok && !same && !(asc && n >= 6) && (special || runOp == 79)) {   // plain digits in byte/char arrays are mostly text tables
				int[] k = new int[n];
				for (int i = 0; i < n; i++) k[i] = run.get(i);
				m.combos.add(k);
			}
		}
		run.clear();
	}

	/** The static flag test (getstatic + ifeq/ifne) whose jump skips the code at target, nearest first. */
	private static Guard guardBefore(Cls c, Meth m, int target) {
		byte[] code = m.code;
		int[] pcs = new int[code.length]; int n = 0;
		for (int pc = 0; pc < code.length;) { int len = insLen(code, pc); if (len <= 0) break; pcs[n++] = pc; pc += len; }
		Guard best = null;
		for (int i = 1; i < n; i++) {
			int pc = pcs[i];
			if (pc >= target) break;
			int op = code[pc] & 0xFF;
			if (op != 153 && op != 154) continue;     // ifeq / ifne
			int dest = pc + (short) u16(code, pc + 1);
			if (dest <= target) continue;             // does not jump over the text
			int pp = pcs[i - 1];
			if ((code[pp] & 0xFF) != 178) continue;   // getstatic right before
			String[] f = ref(c, u16(code, pp + 1));
			if (!(f[2].equals("Z") || f[2].equals("I") || f[2].equals("B"))) continue;
			Guard g = new Guard(); g.cls = f[0]; g.field = f[1]; g.on = op == 153 ? 1 : 0;
			best = g;                                 // later candidates are nearer to the text
		}
		return best;
	}
}

package javax.microedition.lcdui;
/** Text buffer with multi-tap keypad input (fallback when no host text dialog is available). */
final class TextEdit {
	static final String[] MAP = {" 0", ".,?!'-@1", "abc2", "def3", "ghi4", "jkl5", "mno6", "pqrs7", "tuv8", "wxyz9"};
	StringBuffer sb = new StringBuffer(); int max, cons, caret, mode, lastKey = -1, tap; long lastT; boolean pending;
	TextEdit(String s, int max, int cons) { this.max = max; this.cons = cons; set(s); }
	void set(String s) { sb.setLength(0); if (s != null) sb.append(s.length() > max ? s.substring(0, max) : s); caret = sb.length(); pending = false; }
	String get() { return sb.toString(); }
	boolean numeric() { int c = cons & 0xFFFF; return c == 2 || c == 3 || c == 5; }
	void ins(char c) { if (sb.length() >= max) return; sb.insert(caret, c); caret++; }
	void back() { if (caret > 0) { sb.deleteCharAt(caret - 1); caret--; } pending = false; lastKey = -1; }
	/** @return true when the key was consumed */
	boolean key(int k) {
		if ((cons & 0x20000) != 0) return false;
		if (k == 42) { back(); return true; }
		if (k == 35) { if (!numeric()) mode = (mode + 1) % 4; return true; }
		if (k == -3) { if (caret > 0) caret--; pending = false; lastKey = -1; return true; }
		if (k == -4) { if (caret < sb.length()) caret++; pending = false; lastKey = -1; return true; }
		if (k < 48 || k > 57) return false;
		int d = k - 48;
		if (numeric() || mode == 3) { ins((char) k); pending = false; lastKey = -1; return true; }
		long now = System.currentTimeMillis();
		String m = MAP[d];
		if (pending && lastKey == d && now - lastT < 900) {
			tap = (tap + 1) % m.length();
			if (caret > 0) sb.setCharAt(caret - 1, cased(m.charAt(tap), sb.length() == 1 || caret - 1 == 0));
		} else {
			tap = 0; int before = sb.length(); ins('x');
			if (sb.length() > before) sb.setCharAt(caret - 1, cased(m.charAt(0), caret - 1 == 0 || prevSpace()));
		}
		pending = true; lastKey = d; lastT = now; return true;
	}
	private boolean prevSpace() { return caret >= 2 && (sb.charAt(caret - 2) == ' ' || sb.charAt(caret - 2) == '.'); }
	private char cased(char c, boolean first) { boolean up = mode == 2 || (mode == 1 && first); return up ? Character.toUpperCase(c) : c; }
	String shown() {
		if ((cons & 0x10000) == 0) return sb.toString();
		StringBuffer p = new StringBuffer(); for (int i = 0; i < sb.length(); i++) p.append('*'); return p.toString();
	}
	String modeName() { return numeric() ? "123" : mode == 0 ? "abc" : mode == 1 ? "Abc" : mode == 2 ? "ABC" : "123"; }
}

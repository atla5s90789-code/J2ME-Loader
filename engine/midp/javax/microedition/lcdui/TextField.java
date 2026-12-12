package javax.microedition.lcdui;
public class TextField extends Item {
	public static final int ANY = 0, EMAILADDR = 1, NUMERIC = 2, PHONENUMBER = 3, URL = 4, DECIMAL = 5, PASSWORD = 0x10000, UNEDITABLE = 0x20000,
		SENSITIVE = 0x40000, NON_PREDICTIVE = 0x80000, INITIAL_CAPS_WORD = 0x100000, INITIAL_CAPS_SENTENCE = 0x200000, CONSTRAINT_MASK = 0xFFFF;
	final TextEdit ed;
	public TextField(String l, String t, int max, int cons) { super(l); ed = new TextEdit(t, max, cons); }
	public String getString() { return ed.get(); }
	public void setString(String s) { ed.set(s); invalidate(); }
	public int getChars(char[] d) { int n = ed.sb.length(); for (int i = 0; i < n; i++) d[i] = ed.sb.charAt(i); return n; }
	public void setChars(char[] d, int o, int n) { ed.set(new String(d, o, n)); invalidate(); }
	public void insert(String s, int pos) { ed.sb.insert(pos, s); if (ed.sb.length() > ed.max) ed.sb.setLength(ed.max); ed.caret = pos + s.length(); invalidate(); }
	public void insert(char[] d, int o, int n, int pos) { insert(new String(d, o, n), pos); }
	public void delete(int o, int n) { ed.sb.delete(o, o + n); ed.caret = o; invalidate(); }
	public int getMaxSize() { return ed.max; }
	public int setMaxSize(int m) { ed.max = m; if (ed.sb.length() > m) ed.sb.setLength(m); return m; }
	public int size() { return ed.sb.length(); }
	public int getCaretPosition() { return ed.caret; }
	public void setConstraints(int c) { ed.cons = c; }
	public int getConstraints() { return ed.cons; }
	public void setInitialInputMode(String m) {}
	int body(int w) { return Font.getDefaultFont().getHeight() + 6; }
	void paintBody(Graphics g, int w, boolean focus) {
		Font f = Font.getDefaultFont(); g.setFont(f); int h = body(w);
		g.setColor(0xFFFFFF); g.fillRect(2, 1, w - 4, h - 2); g.setColor(focus ? 0x3070D0 : 0x606060); g.drawRect(2, 1, w - 5, h - 3);
		if (focus) g.drawRect(3, 2, w - 7, h - 5);
		String s = ed.shown(); int cx = ed.caret < s.length() ? f.stringWidth(s.substring(0, ed.caret)) : f.stringWidth(s);
		int off = cx > w - 14 ? cx - (w - 14) : 0;
		g.clipRect(4, 2, w - 8, h - 4);
		g.setColor(0); g.drawString(s, 6 - off, 3, Graphics.TOP | Graphics.LEFT);
		if (focus && (System.currentTimeMillis() / 500) % 2 == 0) g.drawLine(6 + cx - off, 4, 6 + cx - off, h - 5);
	}
	boolean focusable() { return true; }
	boolean key(int k) {
		if (k == -5) { String r = Display.prompt(label, ed.get(), ed.max, ed.cons); if (r != null) { ed.set(r); invalidate(); notifyStateChanged(); } return true; }
		boolean c = ed.key(k); if (c) { notifyStateChanged(); invalidate(); } return c;
	}
	void tap(int x, int y) { key(-5); }
}

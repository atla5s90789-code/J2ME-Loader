package javax.microedition.lcdui;
public class TextBox extends Screen {
	private final TextEdit ed; private Ticker tk;
	public TextBox(String title, String text, int max, int constraints) { this.title = title; ed = new TextEdit(text, max, constraints); }
	public String getString() { return ed.get(); }
	public void setString(String s) { ed.set(s); Display.requestPaint(); }
	public int getChars(char[] d) { int n = ed.sb.length(); for (int i = 0; i < n; i++) d[i] = ed.sb.charAt(i); return n; }
	public void setChars(char[] d, int o, int n) { ed.set(new String(d, o, n)); Display.requestPaint(); }
	public void insert(String s, int pos) { ed.sb.insert(pos, s); if (ed.sb.length() > ed.max) ed.sb.setLength(ed.max); ed.caret = pos + s.length(); Display.requestPaint(); }
	public void insert(char[] d, int o, int n, int pos) { insert(new String(d, o, n), pos); }
	public void delete(int o, int n) { ed.sb.delete(o, o + n); ed.caret = o; Display.requestPaint(); }
	public int getMaxSize() { return ed.max; }
	public int setMaxSize(int m) { ed.max = m; if (ed.sb.length() > m) ed.sb.setLength(m); return m; }
	public void setConstraints(int c) { ed.cons = c; }
	public int getConstraints() { return ed.cons; }
	public int getCaretPosition() { return ed.caret; }
	public void setInitialInputMode(String m) {}
	public int size() { return ed.sb.length(); }
	private String[] lines(int w) { return Item.wrap(ed.shown(), Font.getDefaultFont(), w - 8); }
	int contentHeight(int w) { return lines(w).length * Font.getDefaultFont().getHeight() + 12; }
	void paintContent(Graphics g, int w, int vh) {
		Font f = Font.getDefaultFont(); g.setFont(f); g.setColor(0); String[] l = lines(w); int y = 4;
		for (int i = 0; i < l.length; i++) { g.drawString(l[i], 4, y, Graphics.TOP | Graphics.LEFT); y += f.getHeight(); }
		g.setColor(0x808080); g.drawString(ed.modeName(), w - 3, 0, Graphics.TOP | Graphics.RIGHT);
	}
	boolean contentKey(int k) {
		if (k == -5) { String r = Display.prompt(title, ed.get(), ed.max, ed.cons); if (r != null) ed.set(r); return true; }
		return ed.key(k);
	}
	void contentTap(int x, int y) { contentKey(-5); }
}

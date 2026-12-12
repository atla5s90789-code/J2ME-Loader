package javax.microedition.lcdui;
public class StringItem extends Item {
	private String text; private int mode; private Font font = Font.getDefaultFont(); private String[] lines; private int lw = -1;
	public StringItem(String l, String t) { this(l, t, PLAIN); }
	public StringItem(String l, String t, int m) { super(l); text = t; mode = m; }
	public String getText() { return text; }
	public void setText(String t) { text = t; lw = -1; invalidate(); }
	public int getAppearanceMode() { return mode; }
	public Font getFont() { return font; }
	public void setFont(Font f) { font = f == null ? Font.getDefaultFont() : f; lw = -1; invalidate(); }
	private void wrapIt(int w) { if (lw != w) { lines = wrap(text, font, mode == BUTTON ? w - 12 : w - 4); lw = w; } }
	int body(int w) { if (text == null || text.length() == 0) return 0; wrapIt(w); return lines.length * font.getHeight() + (mode == BUTTON ? 8 : 2); }
	void paintBody(Graphics g, int w, boolean focus) {
		if (text == null || text.length() == 0) return;
		wrapIt(w); int fh = font.getHeight(), h = lines.length * fh + (mode == BUTTON ? 8 : 2);
		if (focus) { g.setColor(0xBFD7FF); g.fillRect(0, 0, w, h); }
		if (mode == BUTTON) { g.setColor(focus ? 0x8FB3F0 : 0xDDDDDD); g.fillRoundRect(2, 1, w - 4, h - 2, 8, 8); g.setColor(0x606060); g.drawRoundRect(2, 1, w - 5, h - 3, 8, 8); }
		g.setFont(font); g.setColor(mode == HYPERLINK ? 0x0000CC : 0);
		int y = mode == BUTTON ? 4 : 1;
		for (int i = 0; i < lines.length; i++) {
			if (mode == BUTTON) g.drawString(lines[i], w / 2, y, Graphics.TOP | Graphics.HCENTER); else g.drawString(lines[i], 2, y, Graphics.TOP | Graphics.LEFT);
			if (mode == HYPERLINK) g.drawLine(2, y + fh - 2, 2 + font.stringWidth(lines[i]), y + fh - 2);
			y += fh;
		}
	}
	boolean focusable() { return mode != PLAIN || !cmds.isEmpty(); }
}

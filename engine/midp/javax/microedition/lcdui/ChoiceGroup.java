package javax.microedition.lcdui;
public class ChoiceGroup extends Item implements Choice {
	final ChoiceImpl c;
	public ChoiceGroup(String l, int type) { super(l); if (type < 1 || type > 4 || type == IMPLICIT) throw new IllegalArgumentException(); c = new ChoiceImpl(type); }
	public ChoiceGroup(String l, int type, String[] s, Image[] im) { this(l, type); for (int i = 0; i < s.length; i++) c.append(s[i], im == null ? null : im[i]); }
	public int size() { return c.size(); }
	public String getString(int i) { return c.getString(i); }
	public Image getImage(int i) { return c.getImage(i); }
	public int append(String s, Image im) { invalidate(); return c.append(s, im); }
	public void insert(int i, String s, Image im) { c.insert(i, s, im); invalidate(); }
	public void delete(int i) { c.delete(i); invalidate(); }
	public void deleteAll() { c.deleteAll(); invalidate(); }
	public void set(int i, String s, Image im) { c.set(i, s, im); invalidate(); }
	public boolean isSelected(int i) { return c.isSelected(i); }
	public int getSelectedIndex() { return c.getSelectedIndex(); }
	public int getSelectedFlags(boolean[] a) { return c.getSelectedFlags(a); }
	public void setSelectedIndex(int i, boolean b) { c.setSelectedIndex(i, b); }
	public void setSelectedFlags(boolean[] a) { c.setSelectedFlags(a); }
	public void setFitPolicy(int p) { c.fit = p; }
	public int getFitPolicy() { return c.fit; }
	public void setFont(int i, Font f) { c.setFont(i, f); invalidate(); }
	public Font getFont(int i) { return c.getFont(i); }
	private int rowH(int i) { Image im = c.getImage(i); int h = c.getFont(i).getHeight() + 2; return im != null && im.getHeight() + 2 > h ? im.getHeight() + 2 : h; }
	int rowY(int i) { int y = 0; for (int k = 0; k < i; k++) y += rowH(k); return y; }
	int body(int w) {
		if (c.type == POPUP) return c.size() == 0 ? 0 : rowH(0) + 2;
		return rowY(c.size());
	}
	void paintBody(Graphics g, int w, boolean focus) {
		int n = c.size();
		if (c.type == POPUP) {
			if (n == 0) return; int s = c.getSelectedIndex(); if (s < 0) s = 0;
			g.setColor(focus ? 0xBFD7FF : 0xFFFFFF); g.fillRect(2, 1, w - 4, rowH(s)); g.setColor(0x606060); g.drawRect(2, 1, w - 5, rowH(s) - 1);
			g.setFont(c.getFont(s)); g.setColor(0); g.drawString(c.getString(s), 6, 2, Graphics.TOP | Graphics.LEFT);
			g.fillTriangle(w - 14, 6, w - 6, 6, w - 10, 12); return;
		}
		int y = 0;
		for (int i = 0; i < n; i++) {
			int h = rowH(i);
			if (focus && i == c.cur) { g.setColor(0xBFD7FF); g.fillRect(0, y, w, h); }
			g.setColor(0x404040);
			int cx = 10, cy = y + h / 2;
			if (c.type == MULTIPLE) { g.drawRect(cx - 5, cy - 5, 10, 10); if (c.sel[i]) { g.setColor(0); g.fillRect(cx - 3, cy - 3, 7, 7); } }
			else { g.drawArc(cx - 5, cy - 5, 10, 10, 0, 360); if (c.sel[i]) { g.setColor(0); g.fillArc(cx - 3, cy - 3, 7, 7, 0, 360); } }
			int tx = 20; Image im = c.getImage(i);
			if (im != null) { g.drawImage(im, tx, y + 1, Graphics.TOP | Graphics.LEFT); tx += im.getWidth() + 3; }
			g.setFont(c.getFont(i)); g.setColor(0); g.drawString(c.getString(i), tx, y + 1, Graphics.TOP | Graphics.LEFT);
			y += h;
		}
	}
	boolean focusable() { return c.size() > 0; }
	int focusOffset() { return c.type == POPUP ? 0 : rowY(c.cur) ; }
	int focusLen() { return c.type == POPUP ? 0 : rowH(c.cur); }
	boolean key(int k) {
		int n = c.size();
		if (c.type == POPUP) {
			if (k == -3 || k == -4 || k == -5) { int s = c.getSelectedIndex(); if (s < 0) s = 0; s = k == -3 ? (s + n - 1) % n : (s + 1) % n; c.setSelectedIndex(s, true); invalidate(); notifyStateChanged(); return true; }
			return false;
		}
		if (k == -1) { if (c.cur > 0) { c.cur--; Display.requestPaint(); return true; } return false; }
		if (k == -2) { if (c.cur < n - 1) { c.cur++; Display.requestPaint(); return true; } return false; }
		if (k == -5) { if (c.activate(c.cur)) notifyStateChanged(); Display.requestPaint(); return true; }
		return false;
	}
	void tap(int x, int y) {
		int n = c.size(), yy = 0;
		for (int i = 0; i < n; i++) { int h = rowH(i); if (y < yy + h) { c.cur = i; key(-5); return; } yy += h; }
	}
}

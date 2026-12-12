package javax.microedition.lcdui;
import java.util.Vector;
public class List extends Screen implements Choice {
	public static final Command SELECT_COMMAND = new Command("", Command.SCREEN, 0);
	final ChoiceImpl c; Command sel = SELECT_COMMAND;
	public List(String t, int type) { if (type < 1 || type > 3) throw new IllegalArgumentException(); title = t; c = new ChoiceImpl(type); }
	public List(String t, int type, String[] s, Image[] im) { this(t, type); for (int i = 0; i < s.length; i++) c.append(s[i], im == null ? null : im[i]); }
	public int size() { return c.size(); }
	public String getString(int i) { return c.getString(i); }
	public Image getImage(int i) { return c.getImage(i); }
	public int append(String s, Image im) { return c.append(s, im); }
	public void insert(int i, String s, Image im) { c.insert(i, s, im); }
	public void delete(int i) { c.delete(i); }
	public void deleteAll() { c.deleteAll(); }
	public void set(int i, String s, Image im) { c.set(i, s, im); }
	public boolean isSelected(int i) { return c.type == IMPLICIT ? i == c.cur : c.isSelected(i); }
	public int getSelectedIndex() { return c.type == IMPLICIT ? (c.size() == 0 ? -1 : c.cur) : c.getSelectedIndex(); }
	public int getSelectedFlags(boolean[] a) { return c.getSelectedFlags(a); }
	public void setSelectedIndex(int i, boolean b) { if (c.type == IMPLICIT) { if (i < 0 || i >= c.size()) throw new IndexOutOfBoundsException(); c.cur = i; Display.requestPaint(); } else c.setSelectedIndex(i, b); }
	public void setSelectedFlags(boolean[] a) { c.setSelectedFlags(a); }
	public void setFitPolicy(int p) { c.fit = p; }
	public int getFitPolicy() { return c.fit; }
	public void setFont(int i, Font f) { c.setFont(i, f); }
	public Font getFont(int i) { return c.getFont(i); }
	public void setSelectCommand(Command cm) { sel = cm; }
	private int rowH(int i) { Image im = c.getImage(i); int h = c.getFont(i).getHeight() + 4; return im != null && im.getHeight() + 4 > h ? im.getHeight() + 4 : h; }
	private int rowY(int i) { int y = 0; for (int k = 0; k < i; k++) y += rowH(k); return y; }
	int contentHeight(int w) { return rowY(c.size()); }
	void paintContent(Graphics g, int w, int vh) {
		int y = 0;
		for (int i = 0; i < c.size(); i++) {
			int h = rowH(i);
			if (y + h >= scroll && y <= scroll + vh) {
				if (i == c.cur) { g.setColor(0x3070D0); g.fillRect(0, y, w, h); }
				int tx = 4;
				if (c.type != IMPLICIT) {
					g.setColor(i == c.cur ? 0xFFFFFF : 0x404040); int cx = 10, cy = y + h / 2;
					if (c.type == MULTIPLE) { g.drawRect(cx - 5, cy - 5, 10, 10); if (c.sel[i]) g.fillRect(cx - 3, cy - 3, 7, 7); }
					else { g.drawArc(cx - 5, cy - 5, 10, 10, 0, 360); if (c.sel[i]) g.fillArc(cx - 3, cy - 3, 7, 7, 0, 360); }
					tx = 20;
				}
				Image im = c.getImage(i);
				if (im != null) { g.drawImage(im, tx, y + 2, Graphics.TOP | Graphics.LEFT); tx += im.getWidth() + 3; }
				g.setFont(c.getFont(i)); g.setColor(i == c.cur ? 0xFFFFFF : 0); g.drawString(c.getString(i), tx, y + 2, Graphics.TOP | Graphics.LEFT);
			}
			y += h;
		}
	}
	boolean contentKey(int k) {
		int n = c.size(); if (n == 0) return false;
		if (k == -1) { c.cur = (c.cur + n - 1) % n; return true; }
		if (k == -2) { c.cur = (c.cur + 1) % n; return true; }
		if (k == -5) { activate(); return true; }
		return false;
	}
	private void activate() {
		if (c.type == IMPLICIT) { if (listener != null) listener.commandAction(sel, this); }
		else c.activate(c.cur);
	}
	void contentTap(int x, int y) {
		int yy = 0;
		for (int i = 0; i < c.size(); i++) { int h = rowH(i); if (y < yy + h) { c.cur = i; activate(); return; } yy += h; }
	}
	int focusTop() { return c.size() == 0 ? -1 : rowY(c.cur); }
	int focusBottom() { return c.size() == 0 ? -1 : rowY(c.cur) + rowH(c.cur); }
	Command implicitCommand() { return c.type == IMPLICIT && sel != null ? sel : null; }
}

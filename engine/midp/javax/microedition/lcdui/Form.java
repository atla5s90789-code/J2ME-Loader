package javax.microedition.lcdui;
import java.util.Vector;
public class Form extends Screen {
	final Vector items = new Vector(); int[] ys = new int[0]; int focus = -1; ItemStateListener isl; int lw = 0, total;
	public Form(String t) { title = t; }
	public Form(String t, Item[] a) { title = t; if (a != null) for (int i = 0; i < a.length; i++) append(a[i]); }
	private void adopt(Item it) {
		if (it == null) throw new NullPointerException();
		if (it.owner != null) throw new IllegalStateException();
		it.owner = this; it.cacheW = -1;
	}
	public int append(Item it) { adopt(it); items.addElement(it); Display.requestPaint(); return items.size() - 1; }
	public int append(String s) { return append(new StringItem(null, s)); }
	public int append(Image im) { return append(new ImageItem(null, im, Item.LAYOUT_DEFAULT, null)); }
	public void insert(int i, Item it) { adopt(it); items.insertElementAt(it, i); if (focus >= i) focus++; Display.requestPaint(); }
	public void delete(int i) { Item it = (Item) items.elementAt(i); it.owner = null; items.removeElementAt(i); if (focus >= items.size()) focus = items.size() - 1; Display.requestPaint(); }
	public void deleteAll() { for (int i = 0; i < items.size(); i++) ((Item) items.elementAt(i)).owner = null; items.removeAllElements(); focus = -1; scroll = 0; Display.requestPaint(); }
	public void set(int i, Item it) { adopt(it); ((Item) items.elementAt(i)).owner = null; items.setElementAt(it, i); Display.requestPaint(); }
	public Item get(int i) { return (Item) items.elementAt(i); }
	public int size() { return items.size(); }
	public void setItemStateListener(ItemStateListener l) { isl = l; }
	void shown() { super.shown(); if (focus < 0) focus = nextFocus(-1, 1); }
	private int nextFocus(int from, int dir) {
		for (int i = from + dir; i >= 0 && i < items.size(); i += dir) if (((Item) items.elementAt(i)).focusable()) return i;
		return -1;
	}
	private void layout(int w) {
		int n = items.size(); if (ys.length < n + 1) ys = new int[n + 8];
		int y = 0;
		for (int i = 0; i < n; i++) { ys[i] = y; y += ((Item) items.elementAt(i)).height(w) + 2; }
		ys[n] = y; total = y; lw = w;
	}
	int contentHeight(int w) { layout(w); return total; }
	void paintContent(Graphics g, int w, int vh) {
		layout(w);
		int cx = g.getClipX(), cy = g.getClipY(), cw = g.getClipWidth(), ch = g.getClipHeight();
		for (int i = 0; i < items.size(); i++) {
			Item it = (Item) items.elementAt(i); int y = ys[i], h = it.height(w);
			if (y + h < scroll || y > scroll + vh) continue;
			g.translate(0, y); g.clipRect(0, 0, w, h);
			it.paintItem(g, w, i == focus);
			g.translate(0, -y); g.setClip(cx, cy, cw, ch);
		}
	}
	boolean contentKey(int k) {
		if (focus >= 0 && focus < items.size()) {
			Item it = (Item) items.elementAt(focus);
			if (k == -5 && it.fire()) return true;
			if (it.key(k)) return true;
		}
		if (k == -1 || k == -2) {
			int nf = nextFocus(focus, k == -1 ? -1 : 1);
			if (nf >= 0) { focus = nf; return true; }
			return false;
		}
		return false;
	}
	int focusTop() { if (focus < 0 || focus >= items.size()) return -1; layout(lw > 0 ? lw : Display.W - SB); Item it = (Item) items.elementAt(focus);
		int y = ys[focus]; if (it instanceof ChoiceGroup) y += it.labelH() + ((ChoiceGroup) it).focusOffset(); return y; }
	int focusBottom() { if (focus < 0 || focus >= items.size()) return -1; Item it = (Item) items.elementAt(focus);
		if (it instanceof ChoiceGroup && ((ChoiceGroup) it).c.type != Choice.POPUP) return focusTop() + ((ChoiceGroup) it).focusLen(); return ys[focus] + it.height(lw); }
	void contentTap(int x, int y) {
		for (int i = 0; i < items.size(); i++) {
			Item it = (Item) items.elementAt(i);
			if (y >= ys[i] && y < ys[i] + it.height(lw)) {
				if (it.focusable()) { focus = i; int ly = y - ys[i] - it.labelH(); if (ly >= 0) it.tap(x, ly); if (it.icl != null && !(it instanceof ChoiceGroup) && !(it instanceof TextField)) it.fire(); }
				Display.requestPaint(); return;
			}
		}
	}
	Vector extraCommands() { if (focus >= 0 && focus < items.size()) { Item it = (Item) items.elementAt(focus); if (it.cmds.size() > 0) return it.cmds; } return null; }
	void fireExtra(Command c) { Item it = (Item) items.elementAt(focus); if (it.icl != null) it.icl.commandAction(c, it); }
}

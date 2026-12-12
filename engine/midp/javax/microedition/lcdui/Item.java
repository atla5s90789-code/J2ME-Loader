package javax.microedition.lcdui;
import java.util.Vector;
public abstract class Item {
	public static final int LAYOUT_DEFAULT = 0, LAYOUT_LEFT = 1, LAYOUT_RIGHT = 2, LAYOUT_CENTER = 3, LAYOUT_TOP = 0x10, LAYOUT_BOTTOM = 0x20,
		LAYOUT_VCENTER = 0x30, LAYOUT_NEWLINE_BEFORE = 0x100, LAYOUT_NEWLINE_AFTER = 0x200, LAYOUT_SHRINK = 0x400, LAYOUT_EXPAND = 0x800,
		LAYOUT_VSHRINK = 0x1000, LAYOUT_VEXPAND = 0x2000, LAYOUT_2 = 0x4000;
	public static final int PLAIN = 0, HYPERLINK = 1, BUTTON = 2;
	String label; int layout; int pw = -1, ph = -1;
	Vector cmds = new Vector(); Command dflt; ItemCommandListener icl; Screen owner;
	int cacheW = -1, cacheH;
	Item(String l) { label = l; }
	public String getLabel() { return label; }
	public void setLabel(String l) { label = l; invalidate(); }
	public int getLayout() { return layout; }
	public void setLayout(int l) { layout = l; invalidate(); }
	public void addCommand(Command c) { if (c == null) throw new NullPointerException(); if (!cmds.contains(c)) cmds.addElement(c); Display.requestPaint(); }
	public void removeCommand(Command c) { cmds.removeElement(c); if (dflt == c) dflt = null; Display.requestPaint(); }
	public void setItemCommandListener(ItemCommandListener l) { icl = l; }
	public void setDefaultCommand(Command c) { dflt = c; if (c != null) addCommand(c); }
	public int getPreferredWidth() { return pw >= 0 ? pw : Display.W - 8; }
	public int getPreferredHeight() { return ph >= 0 ? ph : height(Display.W - 8); }
	public void setPreferredSize(int w, int h) { pw = w; ph = h; invalidate(); }
	public int getMinimumWidth() { return 8; }
	public int getMinimumHeight() { return 8; }
	public void notifyStateChanged() { if (owner instanceof Form) { ItemStateListener l = ((Form) owner).isl; if (l != null) l.itemStateChanged(this); } }
	void invalidate() { cacheW = -1; Display.requestPaint(); }
	final int height(int w) { if (cacheW != w) { cacheH = labelH() + body(w); cacheW = w; } return cacheH; }
	int labelH() { return label == null || label.length() == 0 ? 0 : Font.getFont(0, Font.STYLE_BOLD, 0).getHeight(); }
	final void paintItem(Graphics g, int w, boolean focus) {
		int lh = labelH();
		if (lh > 0) { g.setColor(0x404040); g.setFont(Font.getFont(0, Font.STYLE_BOLD, 0)); g.drawString(label, 2, 0, Graphics.TOP | Graphics.LEFT); }
		g.translate(0, lh); paintBody(g, w, focus); g.translate(0, -lh);
	}
	abstract int body(int w);
	abstract void paintBody(Graphics g, int w, boolean focus);
	boolean focusable() { return false; }
	boolean key(int k) { return false; }          // return true when consumed
	void tap(int x, int y) {}
	/** fire key: run the default command if there is one */
	boolean fire() {
		if (icl != null) {
			if (dflt != null) { icl.commandAction(dflt, this); return true; }
			if (cmds.size() == 1 && this instanceof StringItem) { icl.commandAction((Command) cmds.elementAt(0), this); return true; }
		}
		return false;
	}
	static String[] wrap(String s, Font f, int w) {
		Vector out = new Vector();
		if (s == null) s = "";
		int n = s.length(), st = 0;
		while (st <= n) {
			int nl = s.indexOf('\n', st); int end = nl < 0 ? n : nl;
			String para = s.substring(st, end);
			int ls = 0, len = para.length();
			if (len == 0) out.addElement("");
			while (ls < len) {
				int x = 0, k = ls, sp = -1;
				while (k < len) {
					int cw = f.charWidth(para.charAt(k));
					if (x + cw > w && k > ls) break;
					x += cw; if (para.charAt(k) == ' ') sp = k; k++;
				}
				if (k < len && sp > ls) k = sp + 1;
				out.addElement(para.substring(ls, k)); ls = k;
			}
			if (nl < 0) break;
			st = nl + 1;
		}
		String[] r = new String[out.size()]; out.copyInto(r); return r;
	}
}

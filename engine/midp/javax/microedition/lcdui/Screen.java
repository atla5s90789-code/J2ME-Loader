package javax.microedition.lcdui;
import java.util.Vector;
public abstract class Screen extends Displayable {
	Ticker ticker;
	int scroll, dragY0, dragS0; boolean dragging; boolean moved;
	boolean menuOpen; int menuSel;
	static final int SB = 4;
	// soft keys computed on paint
	Command left, right; boolean leftIsMenu; Vector menu = new Vector();
	Screen() {}
	public Ticker getTicker() { return ticker; }
	public void setTicker(Ticker t) { ticker = t; Display.requestPaint(); }
	// ---- hooks
	abstract int contentHeight(int w);
	abstract void paintContent(Graphics g, int w, int viewH);
	boolean contentKey(int k) { return false; }
	void contentTap(int x, int y) {}
	Vector extraCommands() { return null; }
	Command implicitCommand() { return null; }
	void fireExtra(Command c) {}
	int focusTop() { return -1; }
	int focusBottom() { return -1; }
	void shown() { scroll = 0; menuOpen = false; }
	boolean tick() { return false; }
	// ---- geometry
	int titleH() { return title == null ? 0 : Font.getDefaultFont().getHeight() + 4; }
	int tickerH() { return ticker == null ? 0 : Font.getDefaultFont().getHeight() + 2; }
	int barH() { return Font.getDefaultFont().getHeight() + 6; }
	int viewTop() { return titleH() + tickerH(); }
	int viewH() { return Display.H - viewTop() - barH(); }
	// ---- commands
	private static boolean isRight(Command c) { int t = c.getCommandType(); return t == Command.BACK || t == Command.CANCEL || t == Command.EXIT || t == Command.STOP; }
	private void layoutSoft() {
		Vector all = new Vector();
		for (int i = 0; i < commands.size(); i++) all.addElement(commands.elementAt(i));
		Vector ex = extraCommands();
		if (ex != null) for (int i = 0; i < ex.size(); i++) if (!all.contains(ex.elementAt(i))) all.addElement(ex.elementAt(i));
		Vector l = new Vector(), r = new Vector();
		for (int i = 0; i < all.size(); i++) { Command c = (Command) all.elementAt(i); sortIn(isRight(c) ? r : l, c); }
		left = null; right = null; leftIsMenu = false; menu.removeAllElements();
		Command imp = implicitCommand();
		if (all.size() <= 2) {
			if (l.size() > 0) left = (Command) l.elementAt(0);
			if (r.size() > 0) right = (Command) r.elementAt(0);
			if (l.size() > 1) { if (right == null) right = (Command) l.elementAt(1); }
			if (r.size() > 1 && left == null) left = (Command) r.elementAt(1);
		} else {
			if (r.size() > 0) { right = (Command) r.elementAt(0); r.removeElementAt(0); }
			else if (l.size() > 0) { right = (Command) l.elementAt(l.size() - 1); l.removeElementAt(l.size() - 1); }
			for (int i = 0; i < l.size(); i++) menu.addElement(l.elementAt(i));
			for (int i = 0; i < r.size(); i++) menu.addElement(r.elementAt(i));
			leftIsMenu = menu.size() > 1;
			if (!leftIsMenu && menu.size() == 1) left = (Command) menu.elementAt(0);
		}
		if (left == null && !leftIsMenu && imp != null) left = imp;
	}
	private static void sortIn(Vector v, Command c) {
		int i = 0; while (i < v.size() && ((Command) v.elementAt(i)).getPriority() <= c.getPriority()) i++;
		v.insertElementAt(c, i);
	}
	void fire(Command c) {
		Vector ex = extraCommands();
		if (ex != null && ex.contains(c)) { fireExtra(c); return; }
		if (listener != null) listener.commandAction(c, this); else defaultAction(c);
	}
	void defaultAction(Command c) {}
	static String label(Command c) { String s = c.getLabel(); return s == null || s.length() == 0 ? "OK" : s; }
	// ---- input
	void handleKey(int type, int k) {
		if (type == 1) return;
		layoutSoft();
		if (menuOpen) {
			int n = menu.size();
			if (k == -1) menuSel = (menuSel + n - 1) % n; else if (k == -2) menuSel = (menuSel + 1) % n;
			else if (k == -5 || k == -6) { menuOpen = false; fire((Command) menu.elementAt(menuSel)); }
			else if (k == -7) menuOpen = false;
			Display.requestPaint(); return;
		}
		if (type == 0 || type == 2) {
			if (k == -6) { softLeft(); return; }
			if (k == -7) { softRight(); return; }
		}
		boolean used = contentKey(k);
		if (!used) {
			if (k == -1 || k == -2) scroll += k == -1 ? -24 : 24;
			if (k == -5 && left != null && left == implicitCommand()) fire(left);
		}
		int ft = focusTop(), fb = focusBottom(), vh = viewH();
		if (ft >= 0) { if (fb - ft > vh || ft < scroll) scroll = ft; else if (fb > scroll + vh) scroll = fb - vh; }
		Display.requestPaint();
	}
	void softLeft() {
		if (leftIsMenu) { menuOpen = true; menuSel = 0; Display.requestPaint(); }
		else if (left != null) fire(left);
	}
	void softRight() { if (right != null) fire(right); }
	void handlePointer(int type, int x, int y) {
		layoutSoft();
		int top = viewTop(), bot = Display.H - barH();
		if (type == 3) { dragging = y >= top && y < bot; dragY0 = y; dragS0 = scroll; moved = false; return; }
		if (type == 5 && dragging) { int d = dragY0 - y; if (d > 6 || d < -6) moved = true; if (moved) { scroll = dragS0 + d; Display.requestPaint(); } return; }
		if (type == 4) {
			if (menuOpen) {
				int fh = Font.getDefaultFont().getHeight() + 4, n = menu.size(), my = Display.H - barH() - n * fh;
				if (y >= my && y < Display.H - barH()) { int i = (y - my) / fh; menuOpen = false; fire((Command) menu.elementAt(i)); }
				else menuOpen = false;
				Display.requestPaint(); return;
			}
			if (y >= bot) { if (x < Display.W / 3) softLeft(); else if (x > Display.W * 2 / 3) softRight(); else if (left == implicitCommand() && left != null) fire(left); return; }
			if (dragging && !moved && y >= top) contentTap(x, y - top + scroll);
			dragging = false; Display.requestPaint();
		}
	}
	// ---- painting
	void paintScreen(Graphics g) {
		Font f = Font.getDefaultFont(); int W = Display.W, H = Display.H;
		layoutSoft();
		g.setClip(0, 0, W, H); g.setColor(0xFFFFFF); g.fillRect(0, 0, W, H);
		int top = viewTop(), vh = viewH(), cw = W - SB, ch = contentHeight(cw);
		int mx = ch - vh; if (mx < 0) mx = 0; if (scroll > mx) scroll = mx; if (scroll < 0) scroll = 0;
		g.setClip(0, top, W, vh); g.translate(0, top - scroll); paintContent(g, cw, vh); g.translate(0, scroll - top);
		g.setClip(0, 0, W, H);
		if (ch > vh) { int bh = vh * vh / ch; if (bh < 8) bh = 8; int by = top + (vh - bh) * scroll / (mx == 0 ? 1 : mx); g.setColor(0xB0B0B0); g.fillRect(W - 3, by, 3, bh); }
		g.setFont(f);
		if (title != null) { g.setColor(0x1F3A6E); g.fillRect(0, 0, W, titleH()); g.setColor(0xFFFFFF); g.drawString(title, 4, 2, Graphics.TOP | Graphics.LEFT); }
		if (ticker != null) {
			int ty = titleH(), th = tickerH(); g.setColor(0xFFF2B0); g.fillRect(0, ty, W, th); g.setColor(0);
			String s = ticker.getString(); int sw = f.stringWidth(s) + W; int off = (int) ((System.currentTimeMillis() / 25) % sw);
			g.clipRect(0, ty, W, th); g.drawString(s, W - off, ty + 1, Graphics.TOP | Graphics.LEFT); g.setClip(0, 0, W, H);
		}
		int bh = barH(), by = H - bh; g.setColor(0xDDDDDD); g.fillRect(0, by, W, bh); g.setColor(0x808080); g.drawLine(0, by, W, by); g.setColor(0);
		if (leftIsMenu) g.drawString("Menu", 4, by + 3, Graphics.TOP | Graphics.LEFT); else if (left != null) g.drawString(label(left), 4, by + 3, Graphics.TOP | Graphics.LEFT);
		if (right != null) g.drawString(label(right), W - 4, by + 3, Graphics.TOP | Graphics.RIGHT);
		if (menuOpen) {
			int fh = f.getHeight() + 4, n = menu.size(), my = by - n * fh, mw = W * 2 / 3;
			g.setColor(0xF4F4F4); g.fillRect(0, my, mw, n * fh); g.setColor(0x404040); g.drawRect(0, my, mw - 1, n * fh - 1);
			for (int i = 0; i < n; i++) {
				if (i == menuSel) { g.setColor(0x3070D0); g.fillRect(1, my + i * fh, mw - 2, fh); g.setColor(0xFFFFFF); } else g.setColor(0);
				g.drawString(label((Command) menu.elementAt(i)), 6, my + i * fh + 2, Graphics.TOP | Graphics.LEFT);
			}
		}
	}
}

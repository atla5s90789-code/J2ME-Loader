package javax.microedition.lcdui;
public abstract class CustomItem extends Item {
	public static final int TRAVERSE_HORIZONTAL = 1, TRAVERSE_VERTICAL = 2, KEY_PRESS = 4, KEY_RELEASE = 8, KEY_REPEAT = 0x10,
		POINTER_PRESS = 0x20, POINTER_RELEASE = 0x40, POINTER_DRAG = 0x80, NONE = 0;
	protected CustomItem(String l) { super(l); }
	public int getGameAction(int k) {
		switch (k) { case -1: case 50: return Canvas.UP; case -2: case 56: return Canvas.DOWN; case -3: case 52: return Canvas.LEFT;
			case -4: case 54: return Canvas.RIGHT; case -5: case 53: return Canvas.FIRE; }
		return 0;
	}
	protected final void invalidate() { super.invalidate(); }
	protected final void repaint() { Display.requestPaint(); }
	protected final void repaint(int x, int y, int w, int h) { Display.requestPaint(); }
	protected abstract int getMinContentWidth();
	protected abstract int getMinContentHeight();
	protected abstract int getPrefContentWidth(int h);
	protected abstract int getPrefContentHeight(int w);
	protected abstract void paint(Graphics g, int w, int h);
	protected int getInteractionModes() { return NONE; }
	protected boolean traverse(int dir, int vw, int vh, int[] inout) { return false; }
	protected void traverseOut() {}
	protected void keyPressed(int k) {}
	protected void keyReleased(int k) {}
	protected void keyRepeated(int k) {}
	protected void pointerPressed(int x, int y) {}
	protected void pointerReleased(int x, int y) {}
	protected void pointerDragged(int x, int y) {}
	protected void showNotify() {}
	protected void hideNotify() {}
	protected void sizeChanged(int w, int h) {}
	private int cw, ch; private boolean inFocus;
	int body(int w) { cw = Math.min(getPrefContentWidth(-1), w); if (cw < getMinContentWidth()) cw = getMinContentWidth(); ch = getPrefContentHeight(cw); if (ch < getMinContentHeight()) ch = getMinContentHeight(); sizeChanged(cw, ch); return ch; }
	void paintBody(Graphics g, int w, boolean focus) {
		int x = (layout & 3) == LAYOUT_CENTER ? (w - cw) / 2 : 0;
		g.translate(x, 0); g.clipRect(0, 0, cw, ch); paint(g, cw, ch); g.translate(-x, 0);
	}
	boolean focusable() { return getInteractionModes() != NONE; }
	boolean key(int k) {
		if (!inFocus) { inFocus = true; int[] io = new int[] {0, 0}; if (traverse(0, cw, ch, io)) { } }
		keyPressed(k); keyReleased(k); return (getInteractionModes() & (KEY_PRESS | TRAVERSE_HORIZONTAL | TRAVERSE_VERTICAL)) != 0;
	}
	void tap(int x, int y) { pointerPressed(x, y); pointerReleased(x, y); }
}

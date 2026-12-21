package javax.microedition.lcdui;
public abstract class Canvas extends Displayable {
	public static final int UP = 1, LEFT = 2, RIGHT = 5, DOWN = 6, FIRE = 8, GAME_A = 9, GAME_B = 10, GAME_C = 11, GAME_D = 12;
	public static final int KEY_NUM0 = 48, KEY_NUM1 = 49, KEY_NUM2 = 50, KEY_NUM3 = 51, KEY_NUM4 = 52, KEY_NUM5 = 53,
		KEY_NUM6 = 54, KEY_NUM7 = 55, KEY_NUM8 = 56, KEY_NUM9 = 57, KEY_STAR = 42, KEY_POUND = 35;
	boolean full;
	protected Canvas() {}
	protected abstract void paint(Graphics g);
	public void setFullScreenMode(boolean f) { full = f; sizeChanged(getWidth(), getHeight()); }
	public boolean isDoubleBuffered() { return true; }
	private static boolean touchHint;
	public boolean hasPointerEvents() {
		if (!touchHint) { touchHint = true; try { jvm.Host.host0("touch.used", null); } catch (Throwable t) { } }
		return true;
	}
	public boolean hasPointerMotionEvents() { return true; }
	public boolean hasRepeatEvents() { return false; }
	public final void repaint() { Display.requestPaint(); }
	public final void repaint(int x, int y, int w, int h) { Display.requestPaint(); }
	public final void serviceRepaints() { Display.servicePaint(); }
	protected void showNotify() {}
	protected void hideNotify() {}
	protected void sizeChanged(int w, int h) {}
	protected void keyPressed(int k) {}
	protected void keyReleased(int k) {}
	protected void keyRepeated(int k) {}
	protected void pointerPressed(int x, int y) {}
	protected void pointerReleased(int x, int y) {}
	protected void pointerDragged(int x, int y) {}
	public int getGameAction(int k) {
		switch (k) {
			case -1: case -59: case KEY_NUM2: return UP;
			case -2: case -60: case KEY_NUM8: return DOWN;
			case -3: case -61: case KEY_NUM4: return LEFT;
			case -4: case -62: case KEY_NUM6: return RIGHT;
			case -5: case -20: case -26: case KEY_NUM5: return FIRE;
			case KEY_NUM1: return GAME_A; case KEY_NUM3: return GAME_B;
			case KEY_NUM7: return GAME_C; case KEY_NUM9: return GAME_D;
		}
		return 0;
	}
	public int getKeyCode(int a) {
		switch (a) { case UP: return -1; case DOWN: return -2; case LEFT: return -3; case RIGHT: return -4; case FIRE: return -5;
			case GAME_A: return KEY_NUM1; case GAME_B: return KEY_NUM3; case GAME_C: return KEY_NUM7; case GAME_D: return KEY_NUM9; }
		return 0;
	}
	public String getKeyName(int k) { return "Key" + k; }
	protected void dispatchKey(int type, int code) { if (type == 0) keyPressed(code); else if (type == 1) keyReleased(code); else keyRepeated(code); }
}

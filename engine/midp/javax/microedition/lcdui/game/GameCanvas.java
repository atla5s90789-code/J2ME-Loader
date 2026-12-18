package javax.microedition.lcdui.game;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
public abstract class GameCanvas extends Canvas {
	public static final int UP_PRESSED = 1 << Canvas.UP, DOWN_PRESSED = 1 << Canvas.DOWN, LEFT_PRESSED = 1 << Canvas.LEFT,
		RIGHT_PRESSED = 1 << Canvas.RIGHT, FIRE_PRESSED = 1 << Canvas.FIRE, GAME_A_PRESSED = 1 << Canvas.GAME_A,
		GAME_B_PRESSED = 1 << Canvas.GAME_B, GAME_C_PRESSED = 1 << Canvas.GAME_C, GAME_D_PRESSED = 1 << Canvas.GAME_D;
	private final Image buf;
	private final boolean suppress;
	private int cur, latched;
	protected GameCanvas(boolean suppressKeyEvents) {
		suppress = suppressKeyEvents;
		buf = Image.createImage(getWidth(), getHeight());
		Graphics g = buf.getGraphics(); g.setColor(0xFFFFFF); g.fillRect(0, 0, buf.getWidth(), buf.getHeight());
	}
	protected Graphics getGraphics() { Graphics g = buf.getGraphics(); g.setColor(0); return g; }
	public void flushGraphics(int x, int y, int w, int h) { flushNow(); }
	public void flushGraphics() { flushNow(); }
	// the spec shows the offscreen buffer directly, whatever paint() was overridden to do
	private void flushNow() { Graphics._flush(); if (!javax.microedition.lcdui.Display._flushImage(this, buf)) serviceRepaintsNow(); }
	private void serviceRepaintsNow() { repaint(); serviceRepaints(); }
	public int getKeyStates() { int r = cur | latched; latched = cur; return r; }
	public void paint(Graphics g) { g.drawImage(buf, 0, 0, Graphics.TOP | Graphics.LEFT); }
	protected void dispatchKey(int type, int code) {
		int a = getGameAction(code);
		if (a != 0) {
			int bit = 1 << a;
			if (type == 0) { cur |= bit; latched |= bit; } else if (type == 1) cur &= ~bit;
		}
		if (!suppress) super.dispatchKey(type, code);
	}
}

package javax.microedition.lcdui;
import javax.microedition.midlet.MIDlet;
public class Display implements Runnable {
	static Display inst;
	static int W = 240, H = 320;
	static Image screen; static Graphics sg;
	static long lastAnim;
	static boolean paintPending; static final Object lock = new Object();
	Displayable current;
	private static native boolean poll0(int[] ev);      // ev = {type, a, b}
	private static native void flush0(int[] pix, int w, int h);
	private static native int prop0(int which);          // 0 = width, 1 = height
	private Display() {
		int w = prop0(0), h = prop0(1);
		if (w > 0) W = w; if (h > 0) H = h;
		int hd = prop0(2);
		while (hd > 1 && (long) W * H * hd * hd > 3500000L) hd--;
		Image.HD = hd < 1 ? 1 : hd; Image.SW = W; Image.SH = H;
		screen = Image.createHd(W, H); sg = new Graphics(screen);
		Thread t = new Thread(this, "EventThread"); t.start();
	}
	public static synchronized Display getDisplay(MIDlet m) { if (inst == null) inst = new Display(); return inst; }
	public Displayable getCurrent() { return current; }
	public void setCurrent(Displayable d) {
		Displayable old = current;
		if (old == d) { requestPaint(); return; }
		if (old instanceof Canvas) ((Canvas) old).hideNotify();
		current = d;
		if (d instanceof Screen) ((Screen) d).shown();
		if (d instanceof Canvas) { Canvas c = (Canvas) d; c.sizeChanged(W, H); c.showNotify(); }
		requestPaint();
	}
	public void setCurrent(Alert a, Displayable d) { if (d == null) throw new NullPointerException(); a.next = d; setCurrent(a); }
	public void setCurrentItem(Item it) {
		Screen o = it.owner; if (o == null) return;
		if (o instanceof Form) { Form f = (Form) o; int i = f.items.indexOf(it); if (i >= 0) f.focus = i; }
		setCurrent(o);
	}
	private static native String prompt0(String title, String init, int max, int cons);
	static String prompt(String title, String init, int max, int cons) { try { return prompt0(title == null ? "" : title, init == null ? "" : init, max, cons); } catch (Throwable t) { return null; } }
	public static final int COLOR_BACKGROUND = 0, COLOR_FOREGROUND = 1, COLOR_HIGHLIGHTED_BACKGROUND = 2, COLOR_HIGHLIGHTED_FOREGROUND = 3,
		COLOR_BORDER = 4, COLOR_HIGHLIGHTED_BORDER = 5, LIST_ELEMENT = 1, CHOICE_GROUP_ELEMENT = 2, ALERT = 3;
	public int getColor(int c) { return (c == COLOR_BACKGROUND || c == COLOR_HIGHLIGHTED_FOREGROUND) ? 0xFFFFFF : 0; }
	public int getBorderStyle(boolean h) { return 0; }
	public int getBestImageWidth(int t) { return 32; }
	public int getBestImageHeight(int t) { return 32; }
	public boolean isColor() { return true; }
	public int numColors() { return 65536; }
	public int numAlphaLevels() { return 256; }
	public void callSerially(Runnable r) { new Thread(r).start(); }
	public boolean vibrate(int ms) { return true; }
	public boolean flashBacklight(int ms) { return true; }
	public static boolean _flushImage(Displayable who, Image buf) {
		Display d = inst; if (d == null || d.current != who) return false;
		synchronized (lock) {
			paintPending = false;
			sg.reset();
			sg.drawImage(buf, 0, 0, Graphics.TOP | Graphics.LEFT);
			drawOverlay();
			flush0(screen.pix, W * Image.HD, H * Image.HD);
		}
		return true;
	}
	/** Platform overlay drawn over the game screen before each flush (camera preview). */
	public interface Overlay { void draw(Graphics g); }
	public static Overlay overlay;
	public static int screenWidth() { return W; }
	public static int screenHeight() { return H; }
	public static void _requestPaint() { paintPending = true; }
	private static void drawOverlay() { Overlay o = overlay; if (o != null) { try { o.draw(sg); } catch (Throwable t) {} } }
	static void requestPaint() { paintPending = true; }
	static void servicePaint() { if (paintPending) doPaint(); }
	private static void doPaint() {
		Display d = inst; if (d == null) return;
		synchronized (lock) {
			paintPending = false;
			Displayable cur = d.current;
			if (cur instanceof Canvas) {
				sg.reset();
				((Canvas) cur).paint(sg);
				Graphics._flush();
				drawOverlay();
				flush0(screen.pix, W * Image.HD, H * Image.HD);
			} else if (cur instanceof Screen) {
				sg.reset();
				((Screen) cur).paintScreen(sg);
				Graphics._flush();
				flush0(screen.pix, W * Image.HD, H * Image.HD);
			}
		}
	}
	public void run() {
		int[] ev = new int[3];
		for (;;) {
			while (poll0(ev)) {
				Displayable cur = current;
				try {
					if (cur instanceof Canvas) {
						Canvas c = (Canvas) cur;
						switch (ev[0]) {
							case 0: case 1: case 2: c.dispatchKey(ev[0], ev[1]); break;
							case 3: c.pointerPressed(ev[1], ev[2]); break;
							case 4: c.pointerReleased(ev[1], ev[2]); break;
							case 5: c.pointerDragged(ev[1], ev[2]); break;
						}
					}
					else if (cur instanceof Screen) {
						Screen sc = (Screen) cur;
						switch (ev[0]) {
							case 0: case 1: case 2: sc.handleKey(ev[0], ev[1]); break;
							case 3: case 4: case 5: sc.handlePointer(ev[0], ev[1], ev[2]); break;
						}
					}
					if (ev[0] == 6 && cur != null) cur.fireCommand(ev[1]);
					if (ev[0] == 7) paintPending = true;
				} catch (Throwable t) { System.err.println("event: " + t); }
			}
			Displayable c2 = current;
			if (c2 instanceof Screen) { try { if (((Screen) c2).tick()) paintPending = true; } catch (Throwable t) {} if (c2 instanceof Form || c2 instanceof Alert || ((Screen) c2).ticker != null) { long now = System.currentTimeMillis(); if (now - lastAnim > 120) { lastAnim = now; paintPending = true; } } }
			if (paintPending) { try { doPaint(); } catch (Throwable t) { System.err.println("paint: " + t); } }
			try { Thread.sleep(8); } catch (InterruptedException e) {}
		}
	}
}

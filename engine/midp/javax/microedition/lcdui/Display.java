package javax.microedition.lcdui;
import javax.microedition.midlet.MIDlet;
public class Display implements Runnable {
	static Display inst;
	static int W = 240, H = 320;
	static Image screen; static Graphics sg;
	static boolean paintPending; static final Object lock = new Object();
	Displayable current;
	private static native boolean poll0(int[] ev);      // ev = {type, a, b}
	private static native void flush0(int[] pix, int w, int h);
	private static native int prop0(int which);          // 0 = width, 1 = height
	private Display() {
		int w = prop0(0), h = prop0(1);
		if (w > 0) W = w; if (h > 0) H = h;
		screen = Image.createImage(W, H); sg = new Graphics(screen);
		Thread t = new Thread(this, "EventThread"); t.start();
	}
	public static synchronized Display getDisplay(MIDlet m) { if (inst == null) inst = new Display(); return inst; }
	public Displayable getCurrent() { return current; }
	public void setCurrent(Displayable d) {
		Displayable old = current;
		if (old == d) { requestPaint(); return; }
		if (old instanceof Canvas) ((Canvas) old).hideNotify();
		current = d;
		if (d instanceof Canvas) { Canvas c = (Canvas) d; c.sizeChanged(W, H); c.showNotify(); }
		requestPaint();
	}
	public void setCurrent(Alert a, Displayable d) { setCurrent(d); }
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
				flush0(screen.pix, W, H);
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
					if (ev[0] == 6 && cur != null) cur.fireCommand(ev[1]);
					if (ev[0] == 7) paintPending = true;
				} catch (Throwable t) { System.err.println("event: " + t); }
			}
			if (paintPending) { try { doPaint(); } catch (Throwable t) { System.err.println("paint: " + t); } }
			try { Thread.sleep(8); } catch (InterruptedException e) {}
		}
	}
}

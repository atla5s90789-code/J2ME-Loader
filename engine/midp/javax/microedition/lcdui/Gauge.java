package javax.microedition.lcdui;
public class Gauge extends Item {
	public static final int INDEFINITE = -1, CONTINUOUS_IDLE = 0, INCREMENTAL_IDLE = 1, CONTINUOUS_RUNNING = 2, INCREMENTAL_UPDATING = 3;
	private int val, max; private final boolean inter;
	public Gauge(String l, boolean interactive, int maxValue, int initial) { super(l); inter = interactive; max = maxValue; val = initial; }
	public void setValue(int v) { if (max > 0) { if (v < 0) v = 0; if (v > max) v = max; } val = v; Display.requestPaint(); }
	public int getValue() { return val; }
	public void setMaxValue(int m) { max = m; if (max > 0 && val > max) val = max; Display.requestPaint(); }
	public int getMaxValue() { return max; }
	public boolean isInteractive() { return inter; }
	int body(int w) { return 16; }
	void paintBody(Graphics g, int w, boolean focus) {
		if (focus) { g.setColor(0xBFD7FF); g.fillRect(0, 0, w, 16); }
		g.setColor(0xFFFFFF); g.fillRect(4, 3, w - 8, 10); g.setColor(0x404040); g.drawRect(4, 3, w - 9, 9);
		g.setColor(0x3070D0);
		if (max > 0) g.fillRect(5, 4, (w - 10) * val / max, 8);
		else { int p = (int) ((System.currentTimeMillis() / 100) % 10); g.fillRect(5 + (w - 20) * p / 10, 4, 10, 8); }
	}
	boolean focusable() { return inter; }
	boolean key(int k) {
		if (!inter || max <= 0) return false;
		if (k == -3 && val > 0) { val--; notifyStateChanged(); return true; }
		if (k == -4 && val < max) { val++; notifyStateChanged(); return true; }
		return k == -3 || k == -4;
	}
}

package javax.microedition.lcdui;
public class Spacer extends Item {
	private int mw, mh;
	public Spacer(int w, int h) { super(null); mw = w; mh = h; }
	public void setMinimumSize(int w, int h) { mw = w; mh = h; invalidate(); }
	public int getMinimumWidth() { return mw; }
	public int getMinimumHeight() { return mh; }
	public void setLabel(String l) { throw new IllegalStateException(); }
	public void addCommand(Command c) { throw new IllegalStateException(); }
	int body(int w) { return mh; }
	void paintBody(Graphics g, int w, boolean focus) {}
}

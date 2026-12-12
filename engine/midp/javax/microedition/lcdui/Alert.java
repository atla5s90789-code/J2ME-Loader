package javax.microedition.lcdui;
import java.util.Vector;
public class Alert extends Screen {
	public static final int FOREVER = -2;
	public static final Command DISMISS_COMMAND = new Command("OK", Command.OK, 0);
	private String text; private Image img; private AlertType type; private int timeout = 2500; private Gauge ind;
	Displayable next; long shownAt; private String[] lines; private int lw = -1;
	public Alert(String t) { this(t, null, null, null); }
	public Alert(String t, String s, Image i, AlertType ty) { title = t; text = s; img = i; type = ty; }
	public int getDefaultTimeout() { return 2500; }
	public int getTimeout() { return timeout; }
	public void setTimeout(int t) { timeout = t; }
	public AlertType getType() { return type; }
	public void setType(AlertType t) { type = t; }
	public String getString() { return text; }
	public void setString(String s) { text = s; lw = -1; Display.requestPaint(); }
	public Image getImage() { return img; }
	public void setImage(Image i) { img = i; Display.requestPaint(); }
	public void setIndicator(Gauge g) { ind = g; }
	public Gauge getIndicator() { return ind; }
	void shown() { super.shown(); shownAt = System.currentTimeMillis(); }
	boolean tick() { if (timeout != FOREVER && timeout > 0 && System.currentTimeMillis() - shownAt >= timeout && commands.size() == 0) { dismiss(); return true; } return false; }
	void dismiss() { Display d = Display.inst; if (d != null && d.current == this) d.setCurrent(next); }
	Vector extraCommands() { if (commands.size() == 0) { Vector v = new Vector(); v.addElement(DISMISS_COMMAND); return v; } return null; }
	void fireExtra(Command c) { if (listener != null) listener.commandAction(c, this); else dismiss(); }
	private void wrapIt(int w) { if (lw != w) { lines = Item.wrap(text, Font.getDefaultFont(), w - 12); lw = w; } }
	int contentHeight(int w) { wrapIt(w); return lines.length * Font.getDefaultFont().getHeight() + (img != null ? img.getHeight() + 6 : 0) + 16; }
	void paintContent(Graphics g, int w, int vh) {
		wrapIt(w); Font f = Font.getDefaultFont(); int y = 8; g.setFont(f); g.setColor(0);
		if (img != null) { g.drawImage(img, w / 2, y, Graphics.TOP | Graphics.HCENTER); y += img.getHeight() + 6; }
		for (int i = 0; i < lines.length; i++) { g.drawString(lines[i], w / 2, y, Graphics.TOP | Graphics.HCENTER); y += f.getHeight(); }
	}
	boolean contentKey(int k) { if (k == -5) { Vector ex = extraCommands(); if (ex != null) fire(DISMISS_COMMAND); return true; } return false; }
	void defaultAction(Command c) { dismiss(); }
}

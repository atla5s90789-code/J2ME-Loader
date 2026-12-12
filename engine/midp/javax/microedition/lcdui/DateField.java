package javax.microedition.lcdui;
import java.util.Date;
public class DateField extends Item {
	public static final int DATE = 1, TIME = 2, DATE_TIME = 3;
	private Date d; private int mode;
	public DateField(String l, int m) { super(l); mode = m; }
	public DateField(String l, int m, java.util.TimeZone z) { this(l, m); }
	public Date getDate() { return d; }
	public void setDate(Date x) { d = x; Display.requestPaint(); }
	public int getInputMode() { return mode; }
	public void setInputMode(int m) { mode = m; }
	int body(int w) { return Font.getDefaultFont().getHeight() + 4; }
	void paintBody(Graphics g, int w, boolean focus) {
		g.setColor(focus ? 0xBFD7FF : 0xFFFFFF); g.fillRect(2, 1, w - 4, body(w) - 2); g.setColor(0x606060); g.drawRect(2, 1, w - 5, body(w) - 3);
		g.setColor(0); g.setFont(Font.getDefaultFont()); g.drawString(d == null ? "" : d.toString(), 5, 3, Graphics.TOP | Graphics.LEFT);
	}
	boolean focusable() { return true; }
}

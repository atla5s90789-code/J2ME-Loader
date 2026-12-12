package javax.microedition.lcdui;
public class Ticker {
	private String s;
	public Ticker(String s) { this.s = s == null ? "" : s; }
	public String getString() { return s; }
	public void setString(String t) { s = t == null ? "" : t; Display.requestPaint(); }
}

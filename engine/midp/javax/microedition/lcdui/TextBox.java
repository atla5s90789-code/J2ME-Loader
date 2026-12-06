package javax.microedition.lcdui;
public class TextBox extends Screen {
	private String text; private int max, constraints;
	public TextBox(String title, String text, int max, int constraints) { this.title = title; this.text = text == null ? "" : text; this.max = max; this.constraints = constraints; }
	public String getString() { return text; }
	public void setString(String s) { text = s == null ? "" : s; }
	public int getMaxSize() { return max; }
	public int setMaxSize(int m) { max = m; return m; }
	public void setConstraints(int c) { constraints = c; }
	public int getConstraints() { return constraints; }
	public int size() { return text.length(); }
}

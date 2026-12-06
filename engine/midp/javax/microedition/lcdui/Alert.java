package javax.microedition.lcdui;
public class Alert extends Screen {
	public Alert(String t) { title = t; }
	public Alert(String t, String s, Image i, AlertType ty) { title = t; }
	public void setTimeout(int t) {}
	public void setString(String s) {}
}

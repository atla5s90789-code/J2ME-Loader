package javax.microedition.lcdui;
import java.util.Vector;
public abstract class Displayable {
	CommandListener listener; Vector commands = new Vector(); String title;
	public void addCommand(Command c) { if (!commands.contains(c)) commands.addElement(c); }
	public void removeCommand(Command c) { commands.removeElement(c); }
	public void setCommandListener(CommandListener l) { listener = l; }
	public boolean isShown() { Display d = Display.inst; return d != null && d.current == this; }
	public String getTitle() { return title; }
	public void setTitle(String t) { title = t; }
	public int getWidth() { return Display.W; }
	public int getHeight() { return Display.H; }
	void fireCommand(int idx) { if (listener != null && idx < commands.size()) listener.commandAction((Command) commands.elementAt(idx), this); }
}

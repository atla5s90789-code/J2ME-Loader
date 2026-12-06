package jvm;
import javax.microedition.midlet.MIDlet;
import javax.microedition.lcdui.Display;
/** Entry thread started by the host: instantiates the MIDlet and runs startApp. */
public class Boot {
	public static MIDlet midlet;
	public static native String appProperty0(String key);
	public static native void exit0(int code);
	public static void main(String[] args) throws Exception {
		Class c = Class.forName(args[0]);
		midlet = (MIDlet) c.newInstance();
		Display.getDisplay(midlet);
		MIDlet.start0(midlet);
	}
}

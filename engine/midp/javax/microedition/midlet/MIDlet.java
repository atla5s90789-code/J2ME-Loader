package javax.microedition.midlet;
public abstract class MIDlet {
	protected MIDlet() {}
	public static void start0(MIDlet m) throws MIDletStateChangeException { m.startApp(); }
	protected abstract void startApp() throws MIDletStateChangeException;
	protected abstract void pauseApp();
	protected abstract void destroyApp(boolean unconditional) throws MIDletStateChangeException;
	public final void notifyDestroyed() { jvm.Boot.exit0(0); }
	public final void notifyPaused() {}
	public final void resumeRequest() {}
	public final String getAppProperty(String key) { return jvm.Boot.appProperty0(key); }
	public final boolean platformRequest(String url) throws javax.microedition.io.ConnectionNotFoundException { return false; }
	public final int checkPermission(String p) { return 1; }
}

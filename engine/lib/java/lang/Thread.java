package java.lang;
public class Thread implements Runnable {
	public static final int MIN_PRIORITY = 1, NORM_PRIORITY = 5, MAX_PRIORITY = 10;
	Runnable target;
	int priority = 5;
	boolean started;
	String name;
	private static int counter;
	public Thread() { name = "Thread-" + (counter++); }
	public Thread(Runnable r) { this(); target = r; }
	public Thread(Runnable r, String n) { target = r; name = n; }
	public Thread(String n) { name = n; }
	public void run() { if (target != null) target.run(); }
	public synchronized void start() {
		if (started) throw new IllegalThreadStateException();
		started = true;
		start0();
	}
	private native void start0();
	public static native Thread currentThread();
	public static native void sleep(long ms) throws InterruptedException;
	public static native void yield();
	public final native boolean isAlive();
	public native void interrupt();
	public final void setPriority(int p) { priority = p; }
	public final int getPriority() { return priority; }
	public final String getName() { return name; }
	public final void join() throws InterruptedException { while (isAlive()) sleep(5); }
	public static int activeCount() { return 1; }
	public String toString() { return "Thread[" + name + "]"; }
}

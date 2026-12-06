package java.lang;
import java.io.PrintStream;
public final class System {
	public static final PrintStream out = new PrintStream(1);
	public static final PrintStream err = new PrintStream(2);
	private System() {}
	public static native long currentTimeMillis();
	public static native void arraycopy(Object src, int sp, Object dst, int dp, int n);
	public static native int identityHashCode(Object o);
	public static native String getProperty(String key);
	public static void exit(int code) { Runtime.getRuntime().exit(code); }
	public static void gc() { Runtime.getRuntime().gc(); }
}

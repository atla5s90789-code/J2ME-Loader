package java.lang;
public class Runtime {
	private static final Runtime rt = new Runtime();
	private Runtime() {}
	public static Runtime getRuntime() { return rt; }
	public native void exit(int code);
	public native void gc();
	public native long freeMemory();
	public native long totalMemory();
}

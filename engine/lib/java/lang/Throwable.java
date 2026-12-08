package java.lang;
public class Throwable {
	String message; String trace;
	private static native String fill0();
	public Throwable() { trace = fill0(); }
	public Throwable(String m) { message = m; trace = fill0(); }
	public String getMessage() { return message; }
	public String toString() { String n = getClass().getName(); return message != null ? n + ": " + message : n; }
	public void printStackTrace() { System.err.println(toString()); if (trace != null) System.err.print(trace); }
}

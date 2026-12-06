package java.io;
public class PrintStream extends OutputStream {
	private final int fd;
	private StringBuffer line = new StringBuffer();
	public PrintStream(int fd) { this.fd = fd; }
	public PrintStream(OutputStream o) { this.fd = 1; }
	private static native void log0(int fd, String s);
	public void write(int b) { print((char) (b & 0xff)); }
	public void flush() { if (line.length() > 0) { log0(fd, line.toString()); line.setLength(0); } }
	public void print(String s) {
		if (s == null) s = "null";
		for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c == '\n') flush(); else line.append(c); }
	}
	public void print(Object o) { print(String.valueOf(o)); }
	public void print(char c) { print(String.valueOf(c)); }
	public void print(char[] c) { print(new String(c)); }
	public void print(boolean b) { print(String.valueOf(b)); }
	public void print(int i) { print(Integer.toString(i)); }
	public void print(long l) { print(Long.toString(l)); }
	public void print(float f) { print(Float.toString(f)); }
	public void print(double d) { print(Double.toString(d)); }
	public void println() { flush(); }
	public void println(String s) { print(s); flush(); }
	public void println(Object o) { print(o); flush(); }
	public void println(char c) { print(c); flush(); }
	public void println(char[] c) { print(c); flush(); }
	public void println(boolean b) { print(b); flush(); }
	public void println(int i) { print(i); flush(); }
	public void println(long l) { print(l); flush(); }
	public void println(float f) { print(f); flush(); }
	public void println(double d) { print(d); flush(); }
}

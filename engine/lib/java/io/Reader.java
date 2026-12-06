package java.io;
public abstract class Reader {
	protected Object lock;
	protected Reader() { lock = this; }
	public int read() throws IOException { char[] c = new char[1]; return read(c, 0, 1) == -1 ? -1 : c[0]; }
	public int read(char[] c) throws IOException { return read(c, 0, c.length); }
	public abstract int read(char[] c, int off, int len) throws IOException;
	public long skip(long n) throws IOException { long k = 0; while (k < n && read() != -1) k++; return k; }
	public boolean ready() throws IOException { return false; }
	public abstract void close() throws IOException;
}

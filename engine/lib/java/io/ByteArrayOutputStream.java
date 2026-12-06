package java.io;
public class ByteArrayOutputStream extends OutputStream {
	protected byte[] buf; protected int count;
	public ByteArrayOutputStream() { buf = new byte[32]; }
	public ByteArrayOutputStream(int n) { buf = new byte[n < 1 ? 1 : n]; }
	public synchronized void write(int b) {
		if (count == buf.length) { byte[] n = new byte[count * 2]; System.arraycopy(buf, 0, n, 0, count); buf = n; }
		buf[count++] = (byte) b;
	}
	public synchronized void write(byte[] b, int off, int len) {
		if (count + len > buf.length) { int c = buf.length * 2; if (c < count + len) c = count + len; byte[] n = new byte[c]; System.arraycopy(buf, 0, n, 0, count); buf = n; }
		System.arraycopy(b, off, buf, count, len); count += len;
	}
	public synchronized void reset() { count = 0; }
	public synchronized byte[] toByteArray() { byte[] r = new byte[count]; System.arraycopy(buf, 0, r, 0, count); return r; }
	public int size() { return count; }
	public String toString() { return new String(buf, 0, count); }
}

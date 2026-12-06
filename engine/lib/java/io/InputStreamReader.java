package java.io;
public class InputStreamReader extends Reader {
	private final char[] buf; private int pos;
	public InputStreamReader(InputStream in) throws IOException { this(in, null); }
	public InputStreamReader(InputStream in, String enc) throws IOException {
		ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[1024]; int n;
		while ((n = in.read(b, 0, b.length)) > 0) bo.write(b, 0, n);
		byte[] d = bo.toByteArray();
		buf = (enc == null ? new String(d) : new String(d, enc)).toCharArray();
	}
	public int read(char[] c, int off, int len) { if (pos >= buf.length) return -1; int n = Math.min(len, buf.length - pos); System.arraycopy(buf, pos, c, off, n); pos += n; return n; }
	public boolean ready() { return pos < buf.length; }
	public void close() {}
}

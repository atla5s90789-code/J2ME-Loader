package java.io;
public class DataInputStream extends InputStream implements DataInput {
	private final InputStream in;
	public DataInputStream(InputStream i) { in = i; }
	public int read() throws IOException { return in.read(); }
	public int read(byte[] b, int off, int len) throws IOException { return in.read(b, off, len); }
	public int available() throws IOException { return in.available(); }
	public void mark(int l) { in.mark(l); }
	public void reset() throws IOException { in.reset(); }
	public boolean markSupported() { return in.markSupported(); }
	public long skip(long n) throws IOException { return in.skip(n); }
	public void close() throws IOException { in.close(); }
	public void readFully(byte[] b) throws IOException { readFully(b, 0, b.length); }
	public void readFully(byte[] b, int off, int len) throws IOException {
		int n = 0;
		while (n < len) { int c = in.read(b, off + n, len - n); if (c < 0) throw new EOFException(); n += c; }
	}
	public int skipBytes(int n) throws IOException { return (int) in.skip(n); }
	public boolean readBoolean() throws IOException { return readUnsignedByte() != 0; }
	public byte readByte() throws IOException { return (byte) readUnsignedByte(); }
	public int readUnsignedByte() throws IOException { int c = in.read(); if (c < 0) throw new EOFException(); return c; }
	public short readShort() throws IOException { return (short) readUnsignedShort(); }
	public int readUnsignedShort() throws IOException { int a = readUnsignedByte(), b = readUnsignedByte(); return (a << 8) | b; }
	public char readChar() throws IOException { return (char) readUnsignedShort(); }
	public int readInt() throws IOException { int a = readUnsignedShort(), b = readUnsignedShort(); return (a << 16) | b; }
	public long readLong() throws IOException { long a = readInt(); long b = readInt() & 0xffffffffL; return (a << 32) | b; }
	public float readFloat() throws IOException { return Float.intBitsToFloat(readInt()); }
	public double readDouble() throws IOException { return Double.longBitsToDouble(readLong()); }
	public String readUTF() throws IOException {
		int n = readUnsignedShort();
		byte[] b = new byte[n]; readFully(b);
		char[] c = new char[n]; int k = 0;
		for (int i = 0; i < n; ) {
			int x = b[i++] & 0xff;
			if (x < 0x80) c[k++] = (char) x;
			else if ((x >> 5) == 6) { if (i >= n) throw new UTFDataFormatException(); c[k++] = (char) (((x & 0x1f) << 6) | (b[i++] & 0x3f)); }
			else { if (i + 1 >= n) throw new UTFDataFormatException(); c[k++] = (char) (((x & 0xf) << 12) | ((b[i] & 0x3f) << 6) | (b[i + 1] & 0x3f)); i += 2; }
		}
		return new String(c, 0, k);
	}
}

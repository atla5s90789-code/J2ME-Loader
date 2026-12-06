package java.lang;
public final class StringBuffer {
	private char[] value;
	private int count;
	public StringBuffer() { value = new char[16]; }
	public StringBuffer(int n) { value = new char[n < 1 ? 1 : n]; }
	public StringBuffer(String s) { value = new char[s.length() + 16]; append(s); }
	public synchronized int length() { return count; }
	public synchronized int capacity() { return value.length; }
	private void ensure(int n) {
		if (n > value.length) {
			int nc = value.length * 2 + 2;
			if (nc < n) nc = n;
			char[] c = new char[nc];
			System.arraycopy(value, 0, c, 0, count);
			value = c;
		}
	}
	public synchronized void ensureCapacity(int n) { ensure(n); }
	public synchronized void setLength(int n) {
		if (n < 0) throw new StringIndexOutOfBoundsException();
		ensure(n);
		for (int i = count; i < n; i++) value[i] = 0;
		count = n;
	}
	public synchronized char charAt(int i) {
		if (i < 0 || i >= count) throw new StringIndexOutOfBoundsException();
		return value[i];
	}
	public synchronized void setCharAt(int i, char c) {
		if (i < 0 || i >= count) throw new StringIndexOutOfBoundsException();
		value[i] = c;
	}
	public synchronized StringBuffer append(String s) {
		if (s == null) s = "null";
		int n = s.length();
		ensure(count + n);
		s.getChars(0, n, value, count);
		count += n;
		return this;
	}
	public StringBuffer append(Object o) { return append(String.valueOf(o)); }
	public synchronized StringBuffer append(char[] c) { return append(c, 0, c.length); }
	public synchronized StringBuffer append(char[] c, int off, int n) {
		ensure(count + n);
		System.arraycopy(c, off, value, count, n);
		count += n;
		return this;
	}
	public StringBuffer append(boolean b) { return append(b ? "true" : "false"); }
	public synchronized StringBuffer append(char c) { ensure(count + 1); value[count++] = c; return this; }
	public StringBuffer append(int i) { return append(Integer.toString(i)); }
	public StringBuffer append(long l) { return append(Long.toString(l)); }
	public StringBuffer append(float f) { return append(Float.toString(f)); }
	public StringBuffer append(double d) { return append(Double.toString(d)); }
	public synchronized StringBuffer insert(int off, String s) {
		if (off < 0 || off > count) throw new StringIndexOutOfBoundsException();
		if (s == null) s = "null";
		int n = s.length();
		ensure(count + n);
		System.arraycopy(value, off, value, off + n, count - off);
		s.getChars(0, n, value, off);
		count += n;
		return this;
	}
	public StringBuffer insert(int off, char c) { return insert(off, String.valueOf(c)); }
	public StringBuffer insert(int off, int i) { return insert(off, Integer.toString(i)); }
	public StringBuffer insert(int off, Object o) { return insert(off, String.valueOf(o)); }
	public synchronized StringBuffer delete(int s, int e) {
		if (e > count) e = count;
		if (s < 0 || s > e) throw new StringIndexOutOfBoundsException();
		System.arraycopy(value, e, value, s, count - e);
		count -= e - s;
		return this;
	}
	public synchronized StringBuffer deleteCharAt(int i) {
		if (i < 0 || i >= count) throw new StringIndexOutOfBoundsException();
		return delete(i, i + 1);
	}
	public synchronized StringBuffer reverse() {
		for (int i = 0, j = count - 1; i < j; i++, j--) { char t = value[i]; value[i] = value[j]; value[j] = t; }
		return this;
	}
	public synchronized void getChars(int sb, int se, char[] dst, int db) { System.arraycopy(value, sb, dst, db, se - sb); }
	public synchronized String toString() { return new String(value, 0, count); }
}

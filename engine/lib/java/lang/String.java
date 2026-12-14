package java.lang;
import java.io.UnsupportedEncodingException;
public final class String {
	char[] value;
	int count;
	public String() { value = new char[0]; }
	public String(String s) { value = s.value; count = s.count; }
	public String(char[] c) { this(c, 0, c.length); }
	public String(char[] c, int off, int n) {
		if (off < 0 || n < 0 || off + n > c.length) throw new StringIndexOutOfBoundsException();
		value = new char[n]; count = n; System.arraycopy(c, off, value, 0, n);
		String t = tr1(this);
		if (t != null) { value = t.value; count = t.count; }
	}
	/** Text capture/translation hook (null = unchanged). */
	static native String tr1(String s);
	public String(StringBuffer sb) { this(sb.toString()); }
	public String(byte[] b) { this(b, 0, b.length); }
	public String(byte[] b, int off, int n) { init(b, off, n, null); }
	public String(byte[] b, String enc) throws UnsupportedEncodingException { init(b, 0, b.length, enc); }
	public String(byte[] b, int off, int n, String enc) throws UnsupportedEncodingException { init(b, off, n, enc); }
	private void init(byte[] b, int off, int n, String enc) {
		if (off < 0 || n < 0 || off + n > b.length) throw new IndexOutOfBoundsException();
		char[] c = decode(b, off, n, enc);
		value = c; count = c.length;
		String t = tr1(this);
		if (t != null) { value = t.value; count = t.count; }
	}
	private static native char[] decode(byte[] b, int off, int n, String enc);
	private static native byte[] encode(char[] c, int n, String enc);
	public byte[] getBytes() { return encode(value, count, null); }
	public byte[] getBytes(String enc) throws UnsupportedEncodingException { return encode(value, count, enc); }
	public int length() { return count; }
	public char charAt(int i) {
		if (i < 0 || i >= count) throw new StringIndexOutOfBoundsException();
		return value[i];
	}
	public void getChars(int sb, int se, char[] dst, int db) {
		if (sb < 0 || se > count || sb > se) throw new StringIndexOutOfBoundsException();
		System.arraycopy(value, sb, dst, db, se - sb);
	}
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof String)) return false;
		String s = (String) o;
		if (s.count != count) return false;
		char[] a = value, b = s.value;
		for (int i = 0; i < count; i++) if (a[i] != b[i]) return false;
		return true;
	}
	public boolean equalsIgnoreCase(String s) {
		if (s == null || s.count != count) return false;
		for (int i = 0; i < count; i++) {
			char a = value[i], b = s.value[i];
			if (a != b && Character.toUpperCase(a) != Character.toUpperCase(b) && Character.toLowerCase(a) != Character.toLowerCase(b)) return false;
		}
		return true;
	}
	public int hashCode() {
		int h = 0;
		for (int i = 0; i < count; i++) h = 31 * h + value[i];
		return h;
	}
	public int compareTo(String o) {
		int n = count < o.count ? count : o.count;
		for (int i = 0; i < n; i++) { int d = value[i] - o.value[i]; if (d != 0) return d; }
		return count - o.count;
	}
	public boolean regionMatches(boolean ic, int to, String o, int oo, int len) {
		if (oo < 0 || to < 0 || to + len > count || oo + len > o.count) return false;
		for (int i = 0; i < len; i++) {
			char a = value[to + i], b = o.value[oo + i];
			if (a == b) continue;
			if (ic && (Character.toUpperCase(a) == Character.toUpperCase(b) || Character.toLowerCase(a) == Character.toLowerCase(b))) continue;
			return false;
		}
		return true;
	}
	public boolean startsWith(String p, int off) { return regionMatches(false, off, p, 0, p.count); }
	public boolean startsWith(String p) { return startsWith(p, 0); }
	public boolean endsWith(String p) { return startsWith(p, count - p.count); }
	public int indexOf(int ch) { return indexOf(ch, 0); }
	public int indexOf(int ch, int from) {
		if (from < 0) from = 0;
		for (int i = from; i < count; i++) if (value[i] == ch) return i;
		return -1;
	}
	public int lastIndexOf(int ch) { return lastIndexOf(ch, count - 1); }
	public int lastIndexOf(int ch, int from) {
		if (from >= count) from = count - 1;
		for (int i = from; i >= 0; i--) if (value[i] == ch) return i;
		return -1;
	}
	public int indexOf(String s) { return indexOf(s, 0); }
	public int indexOf(String s, int from) {
		if (from < 0) from = 0;
		for (int i = from; i + s.count <= count; i++) if (regionMatches(false, i, s, 0, s.count)) return i;
		return -1;
	}
	public String substring(int b) { return substring(b, count); }
	public String substring(int b, int e) {
		if (b < 0 || e > count || b > e) throw new StringIndexOutOfBoundsException();
		if (b == 0 && e == count) return this;
		return new String(value, b, e - b);
	}
	public String concat(String s) {
		if (s.count == 0) return this;
		char[] c = new char[count + s.count];
		System.arraycopy(value, 0, c, 0, count);
		System.arraycopy(s.value, 0, c, count, s.count);
		return new String(c, 0, c.length);
	}
	public String replace(char a, char b) {
		char[] c = new char[count]; boolean ch = false;
		for (int i = 0; i < count; i++) { char x = value[i]; if (x == a) { x = b; ch = true; } c[i] = x; }
		return ch ? new String(c, 0, count) : this;
	}
	public String toLowerCase() {
		char[] c = new char[count];
		for (int i = 0; i < count; i++) c[i] = Character.toLowerCase(value[i]);
		return new String(c, 0, count);
	}
	public String toUpperCase() {
		char[] c = new char[count];
		for (int i = 0; i < count; i++) c[i] = Character.toUpperCase(value[i]);
		return new String(c, 0, count);
	}
	public String trim() {
		int s = 0, e = count;
		while (s < e && value[s] <= ' ') s++;
		while (e > s && value[e - 1] <= ' ') e--;
		return (s == 0 && e == count) ? this : substring(s, e);
	}
	public String toString() { return this; }
	public char[] toCharArray() { char[] c = new char[count]; System.arraycopy(value, 0, c, 0, count); return c; }
	public native String intern();
	public static String valueOf(Object o) { return o == null ? "null" : o.toString(); }
	public static String valueOf(char[] c) { return new String(c); }
	public static String valueOf(char[] c, int o, int n) { return new String(c, o, n); }
	public static String valueOf(boolean b) { return b ? "true" : "false"; }
	public static String valueOf(char c) { return new String(new char[]{c}, 0, 1); }
	public static String valueOf(int i) { return Integer.toString(i); }
	public static String valueOf(long l) { return Long.toString(l); }
	public static String valueOf(float f) { return Float.toString(f); }
	public static String valueOf(double d) { return Double.toString(d); }
}

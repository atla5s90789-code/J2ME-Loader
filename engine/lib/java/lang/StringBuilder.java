package java.lang;
public final class StringBuilder {
	private StringBuffer b;
	public StringBuilder() { b = new StringBuffer(); }
	public StringBuilder(int n) { b = new StringBuffer(n); }
	public StringBuilder(String s) { b = new StringBuffer(s); }
	public int length() { return b.length(); }
	public char charAt(int i) { return b.charAt(i); }
	public StringBuilder append(String s) { b.append(s); return this; }
	public StringBuilder append(Object o) { b.append(o); return this; }
	public StringBuilder append(char[] c) { b.append(c); return this; }
	public StringBuilder append(boolean v) { b.append(v); return this; }
	public StringBuilder append(char v) { b.append(v); return this; }
	public StringBuilder append(int v) { b.append(v); return this; }
	public StringBuilder append(long v) { b.append(v); return this; }
	public StringBuilder append(float v) { b.append(v); return this; }
	public StringBuilder append(double v) { b.append(v); return this; }
	public StringBuilder insert(int o, String s) { b.insert(o, s); return this; }
	public StringBuilder reverse() { b.reverse(); return this; }
	public String toString() { return b.toString(); }
}

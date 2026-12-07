package java.lang;
public final class Long {
	public static final long MIN_VALUE = 0x8000000000000000L, MAX_VALUE = 0x7fffffffffffffffL;
	private final long value;
	public byte byteValue() { return (byte) value; }
	public short shortValue() { return (short) value; }
	public int intValue() { return (int) value; }
	public float floatValue() { return (float) value; }
	public double doubleValue() { return (double) value; }
	public Long(long v) { value = v; }
	public long longValue() { return value; }
	public int hashCode() { return (int) (value ^ (value >>> 32)); }
	public boolean equals(Object o) { return o instanceof Long && ((Long) o).value == value; }
	public String toString() { return toString(value); }
	public static String toString(long l) { return toString(l, 10); }
	public static String toString(long l, int radix) {
		if (l == 0) return "0";
		if (l == MIN_VALUE && radix == 10) return "-9223372036854775808";
		char[] buf = new char[65]; int p = 65; boolean neg = l < 0;
		if (neg) l = -l;
		while (l > 0) { buf[--p] = Character.forDigit((int) (l % radix), radix); l /= radix; }
		if (neg) buf[--p] = '-';
		return new String(buf, p, 65 - p);
	}
	public static long parseLong(String s) throws NumberFormatException {
		if (s == null || s.length() == 0) throw new NumberFormatException(s);
		int i = 0, n = s.length(); boolean neg = false;
		if (s.charAt(0) == '-') { neg = true; i++; } else if (s.charAt(0) == '+') i++;
		if (i >= n) throw new NumberFormatException(s);
		long r = 0;
		for (; i < n; i++) {
			int d = Character.digit(s.charAt(i), 10);
			if (d < 0) throw new NumberFormatException(s);
			r = r * 10 - d;
		}
		return neg ? r : -r;
	}
	public static Long valueOf(String s) { return new Long(parseLong(s)); }
}

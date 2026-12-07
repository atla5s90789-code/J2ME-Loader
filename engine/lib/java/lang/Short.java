package java.lang;
public final class Short {
	public static final short MIN_VALUE = -32768, MAX_VALUE = 32767;
	private final short value;
	public byte byteValue() { return (byte) value; }
	public int intValue() { return (int) value; }
	public long longValue() { return (long) value; }
	public float floatValue() { return (float) value; }
	public double doubleValue() { return (double) value; }
	public Short(short b) { value = b; }
	public short shortValue() { return value; }
	public static short parseShort(String s) { int i = Integer.parseInt(s); if (i < -32768 || i > 32767) throw new NumberFormatException(s); return (short) i; }
	public int hashCode() { return value; }
	public boolean equals(Object o) { return o instanceof Short && ((Short) o).value == value; }
	public String toString() { return Integer.toString(value); }
}

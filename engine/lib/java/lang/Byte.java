package java.lang;
public final class Byte {
	public static final byte MIN_VALUE = -128, MAX_VALUE = 127;
	private final byte value;
	public short shortValue() { return (short) value; }
	public int intValue() { return (int) value; }
	public long longValue() { return (long) value; }
	public float floatValue() { return (float) value; }
	public double doubleValue() { return (double) value; }
	public Byte(byte b) { value = b; }
	public byte byteValue() { return value; }
	public static byte parseByte(String s) { int i = Integer.parseInt(s); if (i < -128 || i > 127) throw new NumberFormatException(s); return (byte) i; }
	public int hashCode() { return value; }
	public boolean equals(Object o) { return o instanceof Byte && ((Byte) o).value == value; }
	public String toString() { return Integer.toString(value); }
}

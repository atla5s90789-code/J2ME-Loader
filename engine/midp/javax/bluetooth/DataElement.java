package javax.bluetooth;
public class DataElement {
	public static final int NULL = 0, U_INT_1 = 8, U_INT_2 = 9, U_INT_4 = 10, U_INT_8 = 11, U_INT_16 = 12, INT_1 = 16, INT_2 = 17, INT_4 = 18, INT_8 = 19, INT_16 = 20, URL = 64, UUID = 24, BOOL = 40, STRING = 32, DATSEQ = 48, DATALT = 56;
	private final int type; private Object val;
	public DataElement(int t) { type = t; } public DataElement(boolean b) { type = BOOL; val = new Boolean(b); } public DataElement(int t, long v) { type = t; val = new Long(v); } public DataElement(int t, Object v) { type = t; val = v; }
	public int getDataType() { return type; } public long getLong() { return val instanceof Long ? ((Long) val).longValue() : 0; } public boolean getBoolean() { return val instanceof Boolean && ((Boolean) val).booleanValue(); } public Object getValue() { return val; }
}

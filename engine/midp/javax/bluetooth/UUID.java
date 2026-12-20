package javax.bluetooth;
public class UUID {
	private final String v;   // 32 hex digits, upper case
	public UUID(long uuidValue) {
		if (uuidValue < 0 || uuidValue > 0xFFFFFFFFL) throw new IllegalArgumentException("uuid");
		String h = Long.toString(uuidValue, 16).toUpperCase(); while (h.length() < 8) h = "0" + h;
		v = h + "00001000800000805F9B34FB";
	}
	public UUID(String uuidValue, boolean shortUUID) {
		if (uuidValue == null) throw new NullPointerException("uuidValue");
		String s = uuidValue.toUpperCase();
		StringBuffer b = new StringBuffer();
		for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c != '-') b.append(c); }
		s = b.toString();
		for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F'))) throw new NumberFormatException("uuid"); }
		if (shortUUID) { if (s.length() > 8 || s.length() == 0) throw new IllegalArgumentException("uuid"); while (s.length() < 8) s = "0" + s; s = s + "00001000800000805F9B34FB"; }
		else if (s.length() != 32) throw new IllegalArgumentException("uuid");
		v = s;
	}
	public String toString() { return (v.endsWith("00001000800000805F9B34FB") && v.startsWith("0000")) ? v.substring(4, 8) : v.endsWith("00001000800000805F9B34FB") ? v.substring(0, 8) : v; }
	public String full() { return v; }
	public boolean equals(Object o) { return o instanceof UUID && ((UUID) o).v.equals(v); }
	public int hashCode() { return v.hashCode(); }
}

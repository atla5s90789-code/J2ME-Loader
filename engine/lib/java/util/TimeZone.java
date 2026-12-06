package java.util;
public class TimeZone {
	private static final TimeZone d = new TimeZone();
	public static TimeZone getDefault() { return d; }
	public static TimeZone getTimeZone(String id) { return d; }
	public String getID() { return "UTC"; }
	public int getRawOffset() { return 0; }
}

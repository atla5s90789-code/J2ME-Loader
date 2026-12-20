package javax.microedition.location;
public class Coordinates {
	public static final int DD_MM_SS = 1, DD_MM = 2;
	private double lat, lon; private float alt;
	public Coordinates(double latitude, double longitude, float altitude) { set(latitude, longitude, altitude); }
	private void set(double la, double lo, float al) {
		if (Double.isNaN(la) || la < -90.0 || la > 90.0) throw new IllegalArgumentException("latitude");
		if (Double.isNaN(lo) || lo < -180.0 || lo >= 180.0) throw new IllegalArgumentException("longitude");
		lat = la; lon = lo; alt = al;
	}
	public double getLatitude() { return lat; } public double getLongitude() { return lon; } public float getAltitude() { return alt; }
	public void setLatitude(double la) { set(la, lon, alt); } public void setLongitude(double lo) { set(lat, lo, alt); } public void setAltitude(float a) { alt = a; }
	public static String convert(double c, int type) {
		if (Double.isNaN(c) || c < -180.0 || c >= 180.0) throw new IllegalArgumentException();
		boolean neg = c < 0; if (neg) c = -c;
		int d = (int) c; double m = (c - d) * 60.0;
		String s = neg ? "-" : "";
		if (type == DD_MM) return s + d + ":" + (((long) (m * 100000.0)) / 100000.0);
		int mi = (int) m; double sec = (m - mi) * 60.0;
		return s + d + ":" + mi + ":" + (((long) (sec * 1000.0)) / 1000.0);
	}
	public static double convert(String c) {
		if (c == null) throw new NullPointerException();
		boolean neg = c.startsWith("-"); if (neg) c = c.substring(1);
		int a = c.indexOf(':'); if (a < 0) throw new IllegalArgumentException();
		double v = Double.parseDouble(c.substring(0, a));
		int b = c.indexOf(':', a + 1);
		if (b < 0) v += Double.parseDouble(c.substring(a + 1)) / 60.0;
		else v += Double.parseDouble(c.substring(a + 1, b)) / 60.0 + Double.parseDouble(c.substring(b + 1)) / 3600.0;
		return neg ? -v : v;
	}
	public float azimuthTo(Coordinates to) {
		double f1 = Math.toRadians(lat), f2 = Math.toRadians(to.lat), dl = Math.toRadians(to.lon - lon);
		double y = Math.sin(dl) * Math.cos(f2), x = Math.cos(f1) * Math.sin(f2) - Math.sin(f1) * Math.cos(f2) * Math.cos(dl);
		double b = Math.toDegrees(Math.atan2(y, x)); if (b < 0) b += 360.0; return (float) b;
	}
	public float distance(Coordinates to) {
		double f1 = Math.toRadians(lat), f2 = Math.toRadians(to.lat), df = f2 - f1, dl = Math.toRadians(to.lon - lon);
		double a = Math.sin(df / 2) * Math.sin(df / 2) + Math.cos(f1) * Math.cos(f2) * Math.sin(dl / 2) * Math.sin(dl / 2);
		return (float) (6371000.0 * 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
	}
}

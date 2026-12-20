package javax.microedition.location;
public class Location {
	public static final int MTA_ASSISTED = 0x00010000, MTA_UNASSISTED = 0x00020000, MTE_SATELLITE = 0x00000001, MTE_TIMEDIFFERENCE = 0x00000002, MTE_TIMEOFARRIVAL = 0x00000004, MTE_CELLID = 0x00000008, MTE_SHORTRANGE = 0x00000010, MTE_ANGLEOFARRIVAL = 0x00000020, MTY_TERMINALBASED = 0x00040000, MTY_NETWORKBASED = 0x00080000;
	private final boolean valid; private final QualifiedCoordinates qc; private final float speed, course; private final long time; private final int method;
	Location(boolean valid, QualifiedCoordinates qc, float speed, float course, long time, int method) { this.valid = valid; this.qc = qc; this.speed = speed; this.course = course; this.time = time; this.method = method; }
	public boolean isValid() { return valid; } public long getTimestamp() { return time; }
	public QualifiedCoordinates getQualifiedCoordinates() { return valid ? qc : null; }
	public float getSpeed() { return speed; } public float getCourse() { return course; } public int getLocationMethod() { return method; }
	public AddressInfo getAddressInfo() { return null; } public String getExtraInfo(String mimeType) { return null; }
}

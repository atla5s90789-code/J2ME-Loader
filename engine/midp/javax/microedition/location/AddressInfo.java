package javax.microedition.location;
public class AddressInfo {
	public static final int EXTENSION = 1, STREET = 2, POSTAL_CODE = 3, CITY = 4, COUNTY = 5, STATE = 6, COUNTRY = 7, COUNTRY_CODE = 8, DISTRICT = 9, BUILDING_NAME = 10, BUILDING_FLOOR = 11, BUILDING_ROOM = 12, BUILDING_ZONE = 13, CROSSING1 = 14, CROSSING2 = 15, URL = 16, PHONE_NUMBER = 17;
	private final String[] f = new String[18];
	public AddressInfo() {}
	public String getField(int field) { if (field < 1 || field > 17) throw new IllegalArgumentException(); return f[field]; }
	public void setField(int field, String value) { if (field < 1 || field > 17) throw new IllegalArgumentException(); f[field] = value; }
}

package javax.bluetooth;
public class DeviceClass {
	private final int rec;
	public DeviceClass(int record) { rec = record; }
	public int getServiceClasses() { return rec & 0xFFE000; } public int getMajorDeviceClass() { return rec & 0x1F00; } public int getMinorDeviceClass() { return rec & 0xFC; }
}

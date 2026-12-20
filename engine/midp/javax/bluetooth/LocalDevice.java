package javax.bluetooth;
import java.io.*;
import jvm.Host;
public class LocalDevice {
	private static LocalDevice inst; private final String name, addr; private DiscoveryAgent agent;
	private LocalDevice(String n, String a) { name = n; addr = a; }
	public static synchronized LocalDevice getLocalDevice() throws BluetoothStateException {
		if (inst == null) {
			try { DataInputStream d = Host.pollIn("bt.info", null, 130000L); String n = d.readUTF(), a = d.readUTF(); inst = new LocalDevice(n, a); }
			catch (IOException e) { throw new BluetoothStateException("Bluetooth unavailable: " + e.getMessage()); }
		}
		return inst;
	}
	public String getFriendlyName() { return name; } public String getBluetoothAddress() { return addr.replace(":", "").toUpperCase(); }
	public DeviceClass getDeviceClass() { return new DeviceClass(0x5A020C); }
	public boolean setDiscoverable(int mode) throws BluetoothStateException { return true; } public int getDiscoverable() { return DiscoveryAgent.NOT_DISCOVERABLE; }
	public static String getProperty(String p) { return System.getProperty(p); }
	public synchronized DiscoveryAgent getDiscoveryAgent() { if (agent == null) agent = new DiscoveryAgent(); return agent; }
	public ServiceRecord getRecord(javax.microedition.io.Connection notifier) { if (notifier instanceof BtOpen.Notifier) return ((BtOpen.Notifier) notifier).rec; throw new IllegalArgumentException("notifier"); }
	public void updateRecord(ServiceRecord r) throws ServiceRegistrationException {}
}

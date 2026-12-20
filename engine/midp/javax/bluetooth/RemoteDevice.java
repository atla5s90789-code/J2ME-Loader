package javax.bluetooth;
import java.io.IOException;
public class RemoteDevice {
	private final String addr, name;
	protected RemoteDevice(String address) { this(address, null); }
	RemoteDevice(String address, String name) { if (address == null) throw new NullPointerException("address"); this.addr = address.replace(':', ' ').replace(" ", "").toUpperCase(); this.name = name; }
	public String getFriendlyName(boolean alwaysAsk) throws IOException { return name != null ? name : addr; }
	public final String getBluetoothAddress() { return addr; }
	public boolean equals(Object o) { return o instanceof RemoteDevice && ((RemoteDevice) o).addr.equals(addr); }
	public int hashCode() { return addr.hashCode(); }
	public boolean isTrustedDevice() { return true; } public boolean isAuthenticated() { return false; } public boolean isEncrypted() { return false; }
	public boolean authenticate() throws IOException { return true; } public boolean authorize(javax.microedition.io.Connection c) throws IOException { return true; } public boolean encrypt(javax.microedition.io.Connection c, boolean on) throws IOException { return true; }
	public boolean isAuthorized(javax.microedition.io.Connection c) throws IOException { return true; }
	public static RemoteDevice getRemoteDevice(javax.microedition.io.Connection c) throws IOException {
		if (c instanceof BtOpen.Stream) return new RemoteDevice(((BtOpen.Stream) c).remote);
		throw new IllegalArgumentException("not a Bluetooth connection");
	}
	String colonAddr() { StringBuffer b = new StringBuffer(); for (int i = 0; i < addr.length(); i += 2) { if (i > 0) b.append(':'); b.append(addr.substring(i, Math.min(addr.length(), i + 2))); } return b.toString(); }
}

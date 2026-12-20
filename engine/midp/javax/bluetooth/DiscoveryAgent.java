package javax.bluetooth;
import java.io.*;
import java.util.*;
import jvm.Host;
public class DiscoveryAgent {
	public static final int NOT_DISCOVERABLE = 0, GIAC = 0x9E8B33, LIAC = 0x9E8B00, CACHED = 0, PREKNOWN = 1;
	private volatile boolean cancel; private int trans = 1;
	DiscoveryAgent() {}
	private static Vector devices(String op) throws IOException {
		DataInputStream d = Host.pollIn(op, null, 180000L); int n = d.readInt(); Vector v = new Vector();
		for (int i = 0; i < n; i++) { String a = d.readUTF(), nm = d.readUTF(); int cls = d.readInt(); v.addElement(new Object[] { new RemoteDevice(a, nm), new DeviceClass(cls) }); }
		return v;
	}
	public RemoteDevice[] retrieveDevices(int option) {
		if (option != CACHED && option != PREKNOWN) throw new IllegalArgumentException("option");
		try { Vector v = devices("bt.paired"); RemoteDevice[] r = new RemoteDevice[v.size()]; for (int i = 0; i < r.length; i++) r[i] = (RemoteDevice) ((Object[]) v.elementAt(i))[0]; return r.length == 0 ? null : r; } catch (IOException e) { return null; }
	}
	public boolean startInquiry(int accessCode, final DiscoveryListener l) throws BluetoothStateException {
		if (l == null) throw new NullPointerException("listener");
		if (accessCode != GIAC && accessCode != LIAC && (accessCode < 0x9E8B00 || accessCode > 0x9E8B3F)) throw new IllegalArgumentException("accessCode");
		cancel = false;
		new Thread(new Runnable() { public void run() {
			int res = DiscoveryListener.INQUIRY_COMPLETED;
			try {
				Vector v = devices("bt.discover");
				for (int i = 0; i < v.size() && !cancel; i++) { Object[] o = (Object[]) v.elementAt(i); l.deviceDiscovered((RemoteDevice) o[0], (DeviceClass) o[1]); }
				if (cancel) res = DiscoveryListener.INQUIRY_TERMINATED;
			} catch (IOException e) { res = DiscoveryListener.INQUIRY_ERROR; }
			l.inquiryCompleted(res);
		} }).start();
		return true;
	}
	public boolean cancelInquiry(DiscoveryListener l) { cancel = true; return true; }
	public synchronized int searchServices(int[] attrSet, UUID[] uuidSet, final RemoteDevice dev, final DiscoveryListener l) throws BluetoothStateException {
		if (uuidSet == null || uuidSet.length == 0 || dev == null || l == null) throw new NullPointerException();
		final int id = trans++; final UUID u = uuidSet[0];
		new Thread(new Runnable() { public void run() {
			// RFCOMM services cannot be browsed from Android, so the first searched UUID is assumed to be offered by the device
			ServiceRecord r = new BtOpen.Record(dev, u, null);
			l.servicesDiscovered(id, new ServiceRecord[] { r });
			l.serviceSearchCompleted(id, DiscoveryListener.SERVICE_SEARCH_COMPLETED);
		} }).start();
		return id;
	}
	public boolean cancelServiceSearch(int transID) { return false; }
	public String selectService(UUID uuid, int security, boolean master) throws BluetoothStateException {
		RemoteDevice[] r = retrieveDevices(PREKNOWN);
		if (r == null || r.length == 0) return null;
		return new BtOpen.Record(r[0], uuid, null).getConnectionURL(security, master);
	}
}

package javax.bluetooth;
import java.io.*;
import javax.microedition.io.*;
import jvm.Host;
/** btspp:// connections (RFCOMM) for the Android Bluetooth stack. The service is addressed by its UUID: btspp://ADDRESS:UUID and btspp://localhost:UUID. */
public final class BtOpen {
	private BtOpen() {}
	public static Connection open(String url, int mode) throws IOException {
		if (!url.startsWith("btspp://")) throw new ConnectionNotFoundException("only btspp:// is supported: " + url);
		String u = url.substring(8); int semi = u.indexOf(';'); String params = semi >= 0 ? u.substring(semi) : ""; if (semi >= 0) u = u.substring(0, semi);
		int c = u.indexOf(':'); if (c < 0) throw new IllegalArgumentException(url);
		String host = u.substring(0, c), svc = u.substring(c + 1);
		String name = ""; int n = params.indexOf("name="); if (n >= 0) { int e = params.indexOf(';', n); name = params.substring(n + 5, e < 0 ? params.length() : e); }
		if (svc.length() < 4) throw new BluetoothConnectionException(BluetoothConnectionException.UNKNOWN_PSM, "services must be addressed by UUID in this emulator");
		UUID uuid = new UUID(svc, svc.length() <= 8);
		if (host.equals("localhost")) {
			DataInputStream d = Host.pollIn("bt.listen", new Host.W().s(uuid.full()).s(name).done(), 130000L);
			return new Notifier(d.readInt(), uuid, name);
		}
		DataInputStream d = Host.pollIn("bt.connect", new Host.W().s(host).s(uuid.full()).done(), 130000L);
		return new Stream(d.readInt(), host);
	}
	static final class Record implements ServiceRecord {
		final RemoteDevice dev; final UUID uuid; final String name;
		Record(RemoteDevice d, UUID u, String n) { dev = d; uuid = u; name = n; }
		public DataElement getAttributeValue(int id) { return id == 0x0100 && name != null ? new DataElement(DataElement.STRING, name) : null; }
		public RemoteDevice getHostDevice() { return dev; } public int[] getAttributeIDs() { return new int[] { 0x0100 }; }
		public boolean populateRecord(int[] a) { return true; }
		public String getConnectionURL(int sec, boolean master) { return "btspp://" + (dev == null ? "localhost" : dev.getBluetoothAddress()) + ":" + uuid.full() + ";authenticate=false;encrypt=false;master=" + master; }
		public void setDeviceServiceClasses(int c) {} public boolean setAttributeValue(int id, DataElement v) { return true; }
	}
	public static final class Notifier implements StreamConnectionNotifier {
		final int h; final UUID uuid; final String name; final ServiceRecord rec; boolean closed;
		Notifier(int h, UUID u, String n) { this.h = h; uuid = u; name = n; rec = new Record(null, u, n); }
		public StreamConnection acceptAndOpen() throws IOException {
			if (closed) throw new IOException("closed");
			DataInputStream d = Host.pollIn("bt.accept", new Host.W().i(h).done(), 86400000L);
			int sh = d.readInt(); String remote = d.readUTF();
			return new Stream(sh, remote);
		}
		public void close() throws IOException { if (!closed) { closed = true; try { Host.call("bt.close", new Host.W().i(h).done()); } catch (IOException e) {} } }
	}
	public static final class Stream implements StreamConnection {
		final int h; final String remote; boolean closed, inOpen, outOpen;
		Stream(int h, String remote) { this.h = h; this.remote = remote; }
		public InputStream openInputStream() throws IOException { if (inOpen) throw new IOException("already open"); inOpen = true; return new In(this); }
		public DataInputStream openDataInputStream() throws IOException { return new DataInputStream(openInputStream()); }
		public OutputStream openOutputStream() throws IOException { if (outOpen) throw new IOException("already open"); outOpen = true; return new Out(this); }
		public DataOutputStream openDataOutputStream() throws IOException { return new DataOutputStream(openOutputStream()); }
		public void close() throws IOException { if (!closed) { closed = true; try { Host.call("bt.close", new Host.W().i(h).done()); } catch (IOException e) {} } }
	}
	private static final class In extends InputStream {
		final Stream s; byte[] buf = new byte[0]; int p;
		In(Stream s) { this.s = s; }
		private boolean fill() throws IOException {
			if (s.closed) throw new IOException("closed");
			byte[] r = Host.poll("bt.read", new Host.W().i(s.h).i(2048).done(), 86400000L);
			if (r.length == 0) return false;   // end of stream
			buf = r; p = 0; return true;
		}
		public int read() throws IOException { if (p >= buf.length && !fill()) return -1; return buf[p++] & 0xFF; }
		public int read(byte[] b, int off, int len) throws IOException { if (len == 0) return 0; if (p >= buf.length && !fill()) return -1; int n = Math.min(len, buf.length - p); System.arraycopy(buf, p, b, off, n); p += n; return n; }
		public int available() throws IOException { try { return buf.length - p + Host.callIn("bt.avail", new Host.W().i(s.h).done()).readInt(); } catch (IOException e) { return buf.length - p; } }
		public void close() { s.inOpen = false; }
	}
	private static final class Out extends OutputStream {
		final Stream s; Out(Stream s) { this.s = s; }
		public void write(int b) throws IOException { write(new byte[] { (byte) b }, 0, 1); }
		public void write(byte[] b, int off, int len) throws IOException { if (s.closed) throw new IOException("closed"); Host.call("bt.write", new Host.W().i(s.h).b(b, off, len).done()); }
		public void close() { s.outOpen = false; }
	}
}

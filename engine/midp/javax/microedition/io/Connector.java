package javax.microedition.io;
import java.io.*;
public class Connector {
	public static final int READ = 1, WRITE = 2, READ_WRITE = 3;
	private Connector() {}
	public static Connection open(String name) throws IOException { return open(name, READ_WRITE); }
	public static Connection open(String name, int mode) throws IOException {
		if (name == null) throw new IllegalArgumentException("null");
		if (name.startsWith("file:")) return javax.microedition.io.file.FileConnOpen.open(name, mode);
		if (name.startsWith("sms:") || name.startsWith("cbs:")) return javax.wireless.messaging.SmsOpen.open(name, mode);
		if (name.startsWith("btspp:") || name.startsWith("btl2cap:") || name.startsWith("btgoep:")) return javax.bluetooth.BtOpen.open(name, mode);
		throw new ConnectionNotFoundException("network unavailable: " + name);
	}
	public static Connection open(String name, int mode, boolean t) throws IOException { return open(name, mode); }
	public static InputStream openInputStream(String name) throws IOException { return ((InputConnection) open(name, READ)).openInputStream(); }
	public static DataInputStream openDataInputStream(String name) throws IOException { return ((InputConnection) open(name, READ)).openDataInputStream(); }
	public static OutputStream openOutputStream(String name) throws IOException { return ((OutputConnection) open(name, WRITE)).openOutputStream(); }
	public static DataOutputStream openDataOutputStream(String name) throws IOException { return ((OutputConnection) open(name, WRITE)).openDataOutputStream(); }
}

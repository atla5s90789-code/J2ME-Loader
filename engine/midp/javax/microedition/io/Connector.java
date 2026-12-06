package javax.microedition.io;
import java.io.*;
public class Connector {
	public static final int READ = 1, WRITE = 2, READ_WRITE = 3;
	private Connector() {}
	public static Connection open(String name) throws IOException { throw new ConnectionNotFoundException("network unavailable: " + name); }
	public static Connection open(String name, int mode) throws IOException { return open(name); }
	public static Connection open(String name, int mode, boolean t) throws IOException { return open(name); }
	public static InputStream openInputStream(String name) throws IOException { return ((InputConnection) open(name)).openInputStream(); }
	public static DataInputStream openDataInputStream(String name) throws IOException { return ((InputConnection) open(name)).openDataInputStream(); }
	public static OutputStream openOutputStream(String name) throws IOException { return ((OutputConnection) open(name)).openOutputStream(); }
}

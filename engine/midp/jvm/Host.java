package jvm;
import java.io.*;
/** Bridge to the Android side (files, camera, GPS, SMS, Bluetooth ...). Replies start with a status byte: 0 = ok, otherwise an error text follows. */
public final class Host {
	private Host() {}
	public static native byte[] host0(String op, byte[] in);
	public static native int host1(String op, byte[] in, int[] out);
	public static boolean available(String op) { try { return host0("ping", null) != null; } catch (Throwable t) { return false; } }
	private static byte[] parse(byte[] r, String op) throws IOException {
		if (r == null) throw new IOException("not supported: " + op);
		if (r.length < 1) throw new IOException("empty reply: " + op);
		if (r[0] != 0) throw new IOException(r.length > 1 ? new String(r, 1, r.length - 1) : "error");
		byte[] p = new byte[r.length - 1];
		System.arraycopy(r, 1, p, 0, p.length);
		return p;
	}
	public static byte[] call(String op, byte[] in) throws IOException { return parse(host0(op, in), op); }
	/** For slow operations (permission dialogs, GPS, Bluetooth, SMS): the Android side answers "pending" (status 2) and the VM keeps running other threads in between. */
	public static byte[] poll(String op, byte[] in, long timeoutMs) throws IOException {
		long end = System.currentTimeMillis() + timeoutMs;
		for (;;) {
			byte[] r = host0(op, in);
			if (r != null && r.length > 0 && r[0] == 2) {
				if (System.currentTimeMillis() > end) throw new IOException("timeout: " + op);
				try { Thread.sleep(30); } catch (InterruptedException e) { throw new InterruptedIOException(op); }
				continue;
			}
			return parse(r, op);
		}
	}
	public static DataInputStream pollIn(String op, byte[] in, long timeoutMs) throws IOException { return new DataInputStream(new ByteArrayInputStream(poll(op, in, timeoutMs))); }
	public static DataInputStream callIn(String op, byte[] in) throws IOException { return new DataInputStream(new ByteArrayInputStream(call(op, in))); }
	/** Small builder for request payloads. */
	public static final class W {
		private final ByteArrayOutputStream bo = new ByteArrayOutputStream();
		private final DataOutputStream o = new DataOutputStream(bo);
		public W s(String v) { try { o.writeUTF(v == null ? "" : v); } catch (IOException e) {} return this; }
		public W i(int v) { try { o.writeInt(v); } catch (IOException e) {} return this; }
		public W l(long v) { try { o.writeLong(v); } catch (IOException e) {} return this; }
		public W d(double v) { try { o.writeDouble(v); } catch (IOException e) {} return this; }
		public W b(byte[] v, int off, int len) { try { o.writeInt(len); o.write(v, off, len); } catch (IOException e) {} return this; }
		public W b(byte[] v) { return b(v, 0, v.length); }
		public W z(boolean v) { try { o.writeByte(v ? 1 : 0); } catch (IOException e) {} return this; }
		public byte[] done() { return bo.toByteArray(); }
	}
	public static byte[] readBytes(DataInputStream in) throws IOException { int n = in.readInt(); byte[] b = new byte[n]; in.readFully(b); return b; }
}

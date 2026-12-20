package javax.wireless.messaging;
import java.io.*;
import java.util.Date;
import jvm.Host;
/** sms://number or sms://:port. Sending asks the user for confirmation on the Android side (it can cost money). */
public final class SmsOpen {
	private SmsOpen() {}
	public static javax.microedition.io.Connection open(String url, int mode) throws IOException { return new Conn(url, mode); }
	static final class Msg implements TextMessage, BinaryMessage {
		String addr, text; byte[] data; boolean bin; Date ts = new Date();
		Msg(boolean bin, String a) { this.bin = bin; addr = a; }
		public String getAddress() { return addr; } public void setAddress(String a) { addr = a; }
		public Date getTimestamp() { return ts; }
		public String getPayloadText() { return text; } public void setPayloadText(String d) { text = d; }
		public byte[] getPayloadData() { return data; } public void setPayloadData(byte[] d) { data = d; }
	}
	static final class Conn implements MessageConnection {
		final String addr; final boolean server; final int port; boolean closed; MessageListener ls;
		Conn(String url, int mode) throws IOException {
			String u = url.substring(url.indexOf(':') + 1);
			while (u.startsWith("/")) u = u.substring(1);
			int c = u.indexOf(':');
			String a = c >= 0 ? u.substring(0, c) : u, p = c >= 0 ? u.substring(c + 1) : "";
			server = a.length() == 0;
			addr = a; int pt = 0; try { if (p.length() > 0) pt = Integer.parseInt(p); } catch (NumberFormatException e) { throw new IllegalArgumentException(url); }
			port = pt;
		}
		public Message newMessage(String type) { return newMessage(type, server ? null : "sms://" + addr + (port > 0 ? ":" + port : "")); }
		public Message newMessage(String type, String address) {
			if (TEXT_MESSAGE.equals(type)) return new Msg(false, address);
			if (BINARY_MESSAGE.equals(type)) return new Msg(true, address);
			throw new IllegalArgumentException("type");
		}
		public void send(Message m) throws IOException {
			if (closed) throw new IOException("closed");
			Msg g = (Msg) m;
			String to = g.addr; if (to == null) throw new IllegalArgumentException("no address");
			to = to.startsWith("sms://") ? to.substring(6) : to;
			int c = to.indexOf(':'); int pt = 0; if (c >= 0) { try { pt = Integer.parseInt(to.substring(c + 1)); } catch (NumberFormatException e) {} to = to.substring(0, c); }
			Host.W w = new Host.W().s(to).z(g.bin).i(pt);
			if (g.bin) w.b(g.data == null ? new byte[0] : g.data); else w.s(g.text == null ? "" : g.text);
			Host.poll("sms.send", w.done(), 300000L);
		}
		public synchronized Message receive() throws IOException {
			while (!closed) { try { wait(500); } catch (InterruptedException e) { throw new InterruptedIOException(); } }
			throw new InterruptedIOException("closed");
		}
		public void setMessageListener(MessageListener l) { ls = l; }
		public int numberOfSegments(Message m) {
			Msg g = (Msg) m;
			if (g.bin) { int n = g.data == null ? 0 : g.data.length; return n <= 140 ? 1 : (n + 133) / 134; }
			int n = g.text == null ? 0 : g.text.length();
			return n <= 160 ? 1 : (n + 152) / 153;
		}
		public synchronized void close() { closed = true; notifyAll(); }
	}
}

package javax.microedition.io.file;
import java.io.*;
import java.util.*;
import jvm.Host;
/** FileConnection backed by the Android side: all paths live below one sandbox folder ("root1/"). */
final class FileConnImpl implements FileConnection, javax.microedition.io.InputConnection, javax.microedition.io.OutputConnection {
	private String path;   // "root1/dir/file.txt" or "root1/dir/" (no leading slash; "" = list of roots)
	private boolean open = true;
	private final int mode;
	FileConnImpl(String url, int mode) throws IOException {
		this.mode = mode;
		set(url);
	}
	private void set(String url) throws IOException {
		String u = url;
		if (u.startsWith("file://")) u = u.substring(7);
		while (u.startsWith("/")) u = u.substring(1);
		int q = u.indexOf(';'); if (q >= 0) u = u.substring(0, q);
		if (u.indexOf("..") >= 0) throw new IllegalArgumentException("bad path " + url);
		path = u;
	}
	private void chk() throws IOException { if (!open) throw new ConnectionClosedException(); }
	private boolean root() { return path.length() == 0; }
	private DataInputStream stat() {
		try { return Host.callIn("file.stat", new Host.W().s(path).done()); } catch (IOException e) { return null; }
	}
	public boolean isOpen() { return open; }
	public boolean exists() { if (!open) return false; if (root()) return true; DataInputStream d = stat(); try { return d != null && d.readByte() != 0; } catch (IOException e) { return false; } }
	public boolean isDirectory() { if (root()) return true; DataInputStream d = stat(); try { if (d == null || d.readByte() == 0) return path.endsWith("/"); return d.readByte() != 0; } catch (IOException e) { return false; } }
	private long field(int n) throws IOException { DataInputStream d = stat(); if (d == null) throw new IOException("stat"); if (d.readByte() == 0) throw new IOException("file not found"); d.readByte(); long size = d.readLong(), mod = d.readLong(); return n == 0 ? size : mod; }
	public long fileSize() throws IOException { chk(); if (isDirectory()) return -1; return field(0); }
	public long lastModified() { try { return field(1); } catch (IOException e) { return 0; } }
	public boolean canRead() { return exists(); }
	public boolean canWrite() { return open && (mode & 2) != 0 || exists(); }
	public boolean isHidden() { String n = getName(); return n.startsWith("."); }
	public void setReadable(boolean r) {} public void setWritable(boolean w) {} public void setHidden(boolean h) {}
	private long[] space() { try { DataInputStream d = Host.callIn("file.space", null); return new long[] { d.readLong(), d.readLong() }; } catch (IOException e) { return new long[] { 0, 0 }; } }
	public long totalSize() { return space()[0]; }
	public long availableSize() { return space()[1]; }
	public long usedSize() { long[] s = space(); return s[0] - s[1]; }
	public long directorySize(boolean sub) throws IOException {
		chk(); long t = 0; Enumeration e = list();
		while (e.hasMoreElements()) { String n = (String) e.nextElement(); FileConnImpl c = new FileConnImpl(path + (path.endsWith("/") ? "" : "/") + n, 1); if (n.endsWith("/")) { if (sub) t += c.directorySize(true); } else t += c.fileSize(); }
		return t;
	}
	public Enumeration list() throws IOException { return list(null, false); }
	public Enumeration list(String filter, boolean hidden) throws IOException {
		chk();
		Vector v = new Vector();
		if (root()) { v.addElement("root1/"); return v.elements(); }
		DataInputStream d = Host.callIn("file.list", new Host.W().s(path).done());
		int n = d.readInt();
		for (int i = 0; i < n; i++) {
			String name = d.readUTF();
			if (!hidden && name.startsWith(".")) continue;
			if (filter != null && !match(filter, name.endsWith("/") ? name.substring(0, name.length() - 1) : name)) continue;
			v.addElement(name);
		}
		return v.elements();
	}
	private static boolean match(String f, String s) { return match(f.toLowerCase(), 0, s.toLowerCase(), 0); }
	private static boolean match(String f, int fi, String s, int si) {
		while (fi < f.length()) {
			char c = f.charAt(fi);
			if (c == '*') { for (int k = si; k <= s.length(); k++) if (match(f, fi + 1, s, k)) return true; return false; }
			if (si >= s.length() || (c != '?' && c != s.charAt(si))) return false;
			fi++; si++;
		}
		return si == s.length();
	}
	public void create() throws IOException { chk(); Host.call("file.create", new Host.W().s(path).done()); }
	public void mkdir() throws IOException { chk(); Host.call("file.mkdir", new Host.W().s(path).done()); }
	public void delete() throws IOException { chk(); Host.call("file.delete", new Host.W().s(path).done()); }
	public void rename(String newName) throws IOException { chk(); Host.call("file.rename", new Host.W().s(path).s(newName).done()); String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path; int i = p.lastIndexOf('/'); path = (i >= 0 ? p.substring(0, i + 1) : "") + newName + (path.endsWith("/") ? "/" : ""); }
	public void truncate(long off) throws IOException { chk(); Host.call("file.truncate", new Host.W().s(path).l(off).done()); }
	public void setFileConnection(String name) throws IOException {
		chk();
		if (name.equals("..")) { String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path; int i = p.lastIndexOf('/'); path = i >= 0 ? p.substring(0, i + 1) : ""; return; }
		if (name.indexOf("..") >= 0) throw new IllegalArgumentException(name);
		if (path.length() > 0 && !path.endsWith("/")) path = path + "/";
		path = path + name;
	}
	public String getName() { String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path; int i = p.lastIndexOf('/'); String n = p.substring(i + 1); return path.endsWith("/") && n.length() > 0 ? n + "/" : n; }
	public String getPath() { String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path; int i = p.lastIndexOf('/'); return "/" + (i >= 0 ? p.substring(0, i + 1) : ""); }
	public String getURL() { return "file:///" + path; }
	public InputStream openInputStream() throws IOException {
		chk(); if ((mode & 1) == 0) throw new IllegalModeException("not opened for reading");
		if (!exists()) throw new IOException("file not found");
		return new In(path);
	}
	public DataInputStream openDataInputStream() throws IOException { return new DataInputStream(openInputStream()); }
	public OutputStream openOutputStream() throws IOException { return openOutputStream(0); }
	public OutputStream openOutputStream(long off) throws IOException {
		chk(); if ((mode & 2) == 0) throw new IllegalModeException("not opened for writing");
		if (!exists()) throw new IOException("file does not exist");
		return new Out(path, off);
	}
	public DataOutputStream openDataOutputStream() throws IOException { return new DataOutputStream(openOutputStream()); }
	public void close() throws IOException { open = false; }

	private static final class In extends InputStream {
		final String p; long pos; byte[] buf = new byte[0]; int bp, bl; boolean eof;
		In(String p) { this.p = p; }
		private boolean fill() throws IOException {
			if (eof) return false;
			byte[] r = Host.call("file.read", new Host.W().s(p).l(pos).i(8192).done());
			if (r.length == 0) { eof = true; return false; }
			buf = r; bp = 0; bl = r.length; pos += r.length; return true;
		}
		public int read() throws IOException { if (bp >= bl && !fill()) return -1; return buf[bp++] & 0xFF; }
		public int read(byte[] b, int off, int len) throws IOException {
			if (len == 0) return 0;
			if (bp >= bl && !fill()) return -1;
			int n = Math.min(len, bl - bp); System.arraycopy(buf, bp, b, off, n); bp += n; return n;
		}
		public int available() throws IOException { return bl - bp; }
	}
	private static final class Out extends OutputStream {
		final String p; long pos; byte[] buf = new byte[4096]; int n;
		Out(String p, long off) { this.p = p; pos = off; }
		public void write(int b) throws IOException { if (n == buf.length) flush(); buf[n++] = (byte) b; }
		public void write(byte[] b, int off, int len) throws IOException {
			if (len > buf.length) { flush(); Host.call("file.write", new Host.W().s(p).l(pos).b(b, off, len).done()); pos += len; return; }
			if (n + len > buf.length) flush();
			System.arraycopy(b, off, buf, n, len); n += len;
		}
		public void flush() throws IOException { if (n > 0) { Host.call("file.write", new Host.W().s(p).l(pos).b(buf, 0, n).done()); pos += n; n = 0; } }
		public void close() throws IOException { flush(); }
	}
}

package javax.microedition.rms;
import java.io.*;
import java.util.*;
public class RecordStore {
	private static final Hashtable open = new Hashtable();
	private final String name; private Vector recs = new Vector(); private int nextId = 1, version; private long modified; private int refs; private boolean closed; private int gen;
	private RecordStore(String n) { name = n; }
	private static native byte[] load0(String name);
	private static native void save0(String name, byte[] data);
	private static native void delete0(String name);
	private static native String[] list0();
	private static native int gen0();
	/** After a save-state load / rewind the in-memory copy is stale: the files on disk are the truth. */
	private void sync() {
		int g = gen0();
		if (g == gen) return;
		gen = g;
		byte[] d = load0(name);
		if (d == null) return;
		try { load(d); } catch (IOException e) {}
	}
	private void load(byte[] d) throws IOException {
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(d));
		version = in.readInt(); nextId = in.readInt(); int n = in.readInt();
		recs = new Vector();
		for (int i = 0; i < n; i++) {
			int len = in.readInt();
			if (len < 0) { recs.addElement(null); continue; }
			byte[] b = new byte[len]; in.readFully(b); recs.addElement(b);
		}
	}
	private void persist() {
		try {
			ByteArrayOutputStream bo = new ByteArrayOutputStream(); DataOutputStream o = new DataOutputStream(bo);
			o.writeInt(version); o.writeInt(nextId); o.writeInt(recs.size());
			for (int i = 0; i < recs.size(); i++) {
				byte[] b = (byte[]) recs.elementAt(i);
				if (b == null) o.writeInt(-1); else { o.writeInt(b.length); o.write(b, 0, b.length); }
			}
			save0(name, bo.toByteArray());
		} catch (IOException e) {}
	}
	public static synchronized RecordStore openRecordStore(String name, boolean create) throws RecordStoreException {
		if (name == null || name.length() == 0 || name.length() > 32) throw new IllegalArgumentException();
		RecordStore s = (RecordStore) open.get(name);
		if (s == null) {
			byte[] d = load0(name);
			s = new RecordStore(name);
			if (d != null) { try { s.load(d); } catch (IOException e) { throw new RecordStoreException("corrupt " + name); } }
			else if (!create) throw new RecordStoreNotFoundException(name);
			else s.persist();
			open.put(name, s);
		}
		s.sync(); s.refs++; s.closed = false;
		return s;
	}
	public static RecordStore openRecordStore(String name, boolean create, int auth, boolean writable) throws RecordStoreException { return openRecordStore(name, create); }
	public static RecordStore openRecordStore(String name, String vendor, String suite) throws RecordStoreException { return openRecordStore(name, false); }
	public static synchronized void deleteRecordStore(String name) throws RecordStoreException {
		if (open.get(name) != null) throw new RecordStoreException("open");
		if (load0(name) == null) throw new RecordStoreNotFoundException(name);
		delete0(name);
	}
	public static String[] listRecordStores() { return list0(); }
	public synchronized void closeRecordStore() throws RecordStoreException {
		if (closed) throw new RecordStoreNotOpenException();
		if (--refs <= 0) { closed = true; open.remove(name); }
	}
	private void chk() throws RecordStoreNotOpenException { if (closed) throw new RecordStoreNotOpenException(); sync(); }
	public String getName() throws RecordStoreNotOpenException { chk(); return name; }
	public int getVersion() throws RecordStoreNotOpenException { chk(); return version; }
	public long getLastModified() throws RecordStoreNotOpenException { chk(); return modified; }
	public int getNextRecordID() throws RecordStoreNotOpenException { chk(); return nextId; }
	public synchronized int getNumRecords() throws RecordStoreNotOpenException {
		chk(); int n = 0; for (int i = 0; i < recs.size(); i++) if (recs.elementAt(i) != null) n++; return n;
	}
	public synchronized int getSize() throws RecordStoreNotOpenException {
		chk(); int n = 0; for (int i = 0; i < recs.size(); i++) { byte[] b = (byte[]) recs.elementAt(i); if (b != null) n += b.length; } return n + 16;
	}
	public int getSizeAvailable() throws RecordStoreNotOpenException { chk(); return 4 * 1024 * 1024; }
	public synchronized int addRecord(byte[] data, int off, int len) throws RecordStoreException {
		chk();
		byte[] b = new byte[len]; if (data != null) System.arraycopy(data, off, b, 0, len);
		while (recs.size() < nextId - 1) recs.addElement(null);
		recs.addElement(b); version++; modified = System.currentTimeMillis(); persist();
		return nextId++;
	}
	private byte[] rec(int id) throws RecordStoreException {
		chk();
		if (id < 1 || id > recs.size() || recs.elementAt(id - 1) == null) throw new InvalidRecordIDException("" + id);
		return (byte[]) recs.elementAt(id - 1);
	}
	public synchronized void deleteRecord(int id) throws RecordStoreException { rec(id); recs.setElementAt(null, id - 1); version++; persist(); }
	public synchronized int getRecordSize(int id) throws RecordStoreException { return rec(id).length; }
	public synchronized int getRecord(int id, byte[] buf, int off) throws RecordStoreException { byte[] b = rec(id); System.arraycopy(b, 0, buf, off, b.length); return b.length; }
	public synchronized byte[] getRecord(int id) throws RecordStoreException { byte[] b = rec(id); byte[] r = new byte[b.length]; System.arraycopy(b, 0, r, 0, b.length); return r; }
	public synchronized void setRecord(int id, byte[] data, int off, int len) throws RecordStoreException {
		rec(id); byte[] b = new byte[len]; if (data != null) System.arraycopy(data, off, b, 0, len);
		recs.setElementAt(b, id - 1); version++; modified = System.currentTimeMillis(); persist();
	}
	public void addRecordListener(RecordListener l) {}
	public void removeRecordListener(RecordListener l) {}
	public synchronized RecordEnumeration enumerateRecords(RecordFilter f, RecordComparator c, boolean keep) throws RecordStoreNotOpenException {
		chk(); return new Enum(this, f, c);
	}
	private static class Enum implements RecordEnumeration {
		final RecordStore s; final RecordFilter f; final RecordComparator c; int[] ids; int pos;
		Enum(RecordStore s, RecordFilter f, RecordComparator c) { this.s = s; this.f = f; this.c = c; rebuild(); }
		public void rebuild() {
			Vector v = new Vector();
			for (int i = 1; i <= s.recs.size(); i++) {
				byte[] b = (byte[]) s.recs.elementAt(i - 1);
				if (b != null && (f == null || f.matches(b))) v.addElement(new Integer(i));
			}
			ids = new int[v.size()];
			for (int i = 0; i < ids.length; i++) ids[i] = ((Integer) v.elementAt(i)).intValue();
			if (c != null) for (int i = 1; i < ids.length; i++) {
				int k = ids[i], j = i - 1;
				while (j >= 0 && c.compare((byte[]) s.recs.elementAt(ids[j] - 1), (byte[]) s.recs.elementAt(k - 1)) > 0) { ids[j + 1] = ids[j]; j--; }
				ids[j + 1] = k;
			}
			pos = 0;
		}
		public int numRecords() { return ids.length; }
		public byte[] nextRecord() throws RecordStoreException { return s.getRecord(nextRecordId()); }
		public int nextRecordId() throws RecordStoreException { if (pos >= ids.length) throw new InvalidRecordIDException(); return ids[pos++]; }
		public byte[] previousRecord() throws RecordStoreException { return s.getRecord(previousRecordId()); }
		public int previousRecordId() throws RecordStoreException { if (pos <= 0) throw new InvalidRecordIDException(); return ids[--pos]; }
		public boolean hasNextElement() { return pos < ids.length; }
		public boolean hasPreviousElement() { return pos > 0; }
		public void reset() { pos = 0; }
		public void keepUpdated(boolean k) {}
		public boolean isKeptUpdated() { return false; }
		public void destroy() {}
	}
}

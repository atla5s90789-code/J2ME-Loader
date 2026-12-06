package java.util;
public class Hashtable {
	private static class Entry { int hash; Object key, value; Entry next; }
	private Entry[] table; private int count;
	public Hashtable() { this(11); }
	public Hashtable(int n) { if (n < 0) throw new IllegalArgumentException(); table = new Entry[n < 1 ? 1 : n]; }
	public int size() { return count; }
	public boolean isEmpty() { return count == 0; }
	public synchronized Enumeration keys() { return enumerate(true); }
	public synchronized Enumeration elements() { return enumerate(false); }
	private Enumeration enumerate(final boolean keys) {
		final Hashtable self = this;
		return new Enumeration() {
			int idx = self.table.length; Entry e;
			public boolean hasMoreElements() {
				synchronized (self) {
					while (e == null && idx > 0) e = self.table[--idx];
					return e != null;
				}
			}
			public Object nextElement() {
				synchronized (self) {
					if (hasMoreElements()) { Entry r = e; e = e.next; return keys ? r.key : r.value; }
				}
				throw new NoSuchElementException("Hashtable Enumerator");
			}
		};
	}
	public synchronized boolean contains(Object v) {
		if (v == null) throw new NullPointerException();
		for (int i = table.length; i-- > 0;) for (Entry e = table[i]; e != null; e = e.next) if (e.value.equals(v)) return true;
		return false;
	}
	public boolean containsKey(Object k) { return get(k) != null; }
	public synchronized Object get(Object k) {
		int h = k.hashCode();
		for (Entry e = table[(h & 0x7fffffff) % table.length]; e != null; e = e.next) if (e.hash == h && e.key.equals(k)) return e.value;
		return null;
	}
	private void rehash() {
		Entry[] old = table; Entry[] n = new Entry[old.length * 2 + 1];
		for (int i = old.length; i-- > 0;) for (Entry e = old[i]; e != null;) {
			Entry nx = e.next; int j = (e.hash & 0x7fffffff) % n.length; e.next = n[j]; n[j] = e; e = nx;
		}
		table = n;
	}
	public synchronized Object put(Object k, Object v) {
		if (v == null) throw new NullPointerException();
		int h = k.hashCode(); int i = (h & 0x7fffffff) % table.length;
		for (Entry e = table[i]; e != null; e = e.next) if (e.hash == h && e.key.equals(k)) { Object o = e.value; e.value = v; return o; }
		if (count >= table.length * 3 / 4) { rehash(); i = (h & 0x7fffffff) % table.length; }
		Entry e = new Entry(); e.hash = h; e.key = k; e.value = v; e.next = table[i]; table[i] = e; count++;
		return null;
	}
	public synchronized Object remove(Object k) {
		int h = k.hashCode(); int i = (h & 0x7fffffff) % table.length;
		for (Entry e = table[i], p = null; e != null; p = e, e = e.next) if (e.hash == h && e.key.equals(k)) {
			if (p != null) p.next = e.next; else table[i] = e.next;
			count--; return e.value;
		}
		return null;
	}
	public synchronized void clear() { for (int i = table.length; --i >= 0;) table[i] = null; count = 0; }
	public synchronized String toString() {
		StringBuffer sb = new StringBuffer("{"); Enumeration k = keys(); boolean first = true;
		while (k.hasMoreElements()) { Object key = k.nextElement(); if (!first) sb.append(", "); first = false; sb.append(key).append("=").append(get(key)); }
		return sb.append("}").toString();
	}
}

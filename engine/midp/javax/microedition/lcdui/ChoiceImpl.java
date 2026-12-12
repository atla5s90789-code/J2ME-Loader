package javax.microedition.lcdui;
import java.util.Vector;
/** Shared storage for List and ChoiceGroup. */
final class ChoiceImpl {
	final Vector str = new Vector(), img = new Vector(), fnt = new Vector();
	boolean[] sel = new boolean[8];
	int type, fit, cur;
	ChoiceImpl(int type) { this.type = type; }
	int size() { return str.size(); }
	private void chk(int i) { if (i < 0 || i >= str.size()) throw new IndexOutOfBoundsException(); }
	String getString(int i) { chk(i); return (String) str.elementAt(i); }
	Image getImage(int i) { chk(i); return (Image) img.elementAt(i); }
	int append(String s, Image im) { insert(str.size(), s, im); return str.size() - 1; }
	void insert(int i, String s, Image im) {
		if (i < 0 || i > str.size()) throw new IndexOutOfBoundsException();
		if (s == null) throw new NullPointerException();
		int n = str.size();
		if (n + 1 > sel.length) { boolean[] ns = new boolean[sel.length * 2]; System.arraycopy(sel, 0, ns, 0, n); sel = ns; }
		for (int k = n; k > i; k--) sel[k] = sel[k - 1];
		sel[i] = false;
		str.insertElementAt(s, i); img.insertElementAt(im, i); fnt.insertElementAt(null, i);
		if (n == 0 && type != Choice.MULTIPLE) sel[0] = true;
		else if (type == Choice.IMPLICIT && cur >= i && n > 0) cur++;
		Display.requestPaint();
	}
	void delete(int i) {
		chk(i);
		int n = str.size(); boolean was = sel[i];
		for (int k = i; k < n - 1; k++) sel[k] = sel[k + 1];
		sel[n - 1] = false;
		str.removeElementAt(i); img.removeElementAt(i); fnt.removeElementAt(i);
		if (was && type != Choice.MULTIPLE && n > 1) sel[0] = true;
		if (cur >= n - 1) cur = n - 2 < 0 ? 0 : n - 2;
		Display.requestPaint();
	}
	void deleteAll() { str.removeAllElements(); img.removeAllElements(); fnt.removeAllElements(); for (int k = 0; k < sel.length; k++) sel[k] = false; cur = 0; Display.requestPaint(); }
	void set(int i, String s, Image im) { chk(i); if (s == null) throw new NullPointerException(); str.setElementAt(s, i); img.setElementAt(im, i); Display.requestPaint(); }
	boolean isSelected(int i) { chk(i); return sel[i]; }
	int getSelectedIndex() { if (type == Choice.MULTIPLE) return -1; for (int k = 0; k < str.size(); k++) if (sel[k]) return k; return -1; }
	int getSelectedFlags(boolean[] a) { int c = 0; for (int k = 0; k < str.size(); k++) { a[k] = sel[k]; if (sel[k]) c++; } for (int k = str.size(); k < a.length; k++) a[k] = false; return c; }
	void setSelectedIndex(int i, boolean b) {
		chk(i);
		if (type == Choice.MULTIPLE) sel[i] = b;
		else if (b) { for (int k = 0; k < str.size(); k++) sel[k] = false; sel[i] = true; cur = i; }
		Display.requestPaint();
	}
	void setSelectedFlags(boolean[] a) {
		int n = str.size();
		if (type == Choice.MULTIPLE) { for (int k = 0; k < n; k++) sel[k] = a[k]; }
		else { int f = -1; for (int k = 0; k < n; k++) { sel[k] = false; if (f < 0 && a[k]) f = k; } if (f < 0 && n > 0) f = 0; if (f >= 0) { sel[f] = true; cur = f; } }
		Display.requestPaint();
	}
	void setFont(int i, Font f) { chk(i); fnt.setElementAt(f, i); }
	Font getFont(int i) { chk(i); Font f = (Font) fnt.elementAt(i); return f == null ? Font.getDefaultFont() : f; }
	/** activate element i by the fire key; returns true when the selection changed */
	boolean activate(int i) {
		if (i < 0 || i >= str.size()) return false;
		if (type == Choice.MULTIPLE) { sel[i] = !sel[i]; return true; }
		boolean ch = !sel[i]; setSelectedIndex(i, true); return ch;
	}
}

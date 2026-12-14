package javax.microedition.lcdui;
public final class Font {
	public static final int FACE_SYSTEM = 0, FACE_MONOSPACE = 32, FACE_PROPORTIONAL = 64;
	public static final int STYLE_PLAIN = 0, STYLE_BOLD = 1, STYLE_ITALIC = 2, STYLE_UNDERLINED = 4;
	public static final int SIZE_MEDIUM = 0, SIZE_SMALL = 8, SIZE_LARGE = 16;
	public static final int FONT_STATIC_TEXT = 0, FONT_INPUT_TEXT = 1;
	private static Font dflt;
	final int face, style, size, px;
	private Font(int f, int st, int sz) {
		face = f; style = st; size = sz;
		px = sz == SIZE_SMALL ? 12 : sz == SIZE_LARGE ? 20 : 16;
	}
	public static Font getDefaultFont() { if (dflt == null) dflt = new Font(0, 0, 0); return dflt; }
	public static Font getFont(int face, int style, int size) { return new Font(face, style, size); }
	public static Font getFont(int spec) { return getDefaultFont(); }
	public int getStyle() { return style; }
	public int getSize() { return size; }
	public int getFace() { return face; }
	public boolean isPlain() { return style == 0; }
	public boolean isBold() { return (style & STYLE_BOLD) != 0; }
	public boolean isItalic() { return (style & STYLE_ITALIC) != 0; }
	public boolean isUnderlined() { return (style & STYLE_UNDERLINED) != 0; }
	public int getHeight() { return px + 2; }
	public int getBaselinePosition() { return px - 1; }
	static native int advance0(int px, boolean bold, char c);
	public int charWidth(char c) { return advance0(px, isBold(), c); }
	public int charsWidth(char[] ch, int off, int len) { int w = 0; for (int i = 0; i < len; i++) w += charWidth(ch[off + i]); return w; }
	int rawWidth(String s, int off, int len) { int w = 0; for (int i = off, n = off + len; i < n; i++) w += charWidth(s.charAt(i)); return w; }
	public int stringWidth(String s) {
		String t = Graphics.tr0(s, false);
		if (t != null) s = t;
		return rawWidth(s, 0, s.length());
	}
	public int substringWidth(String s, int off, int len) {
		if (off < 0 || len < 0 || off + len > s.length()) throw new StringIndexOutOfBoundsException();
		String sub = s.substring(off, off + len);
		String t = Graphics.tr0(sub, false);
		if (t != null) sub = t;
		return rawWidth(sub, 0, sub.length());
	}
}

package javax.microedition.lcdui;
public class ImageItem extends Item {
	private Image img; private String alt; private int mode;
	public ImageItem(String l, Image i, int lay, String alt) { this(l, i, lay, alt, PLAIN); }
	public ImageItem(String l, Image i, int lay, String alt, int m) { super(l); img = i; layout = lay; this.alt = alt; mode = m; }
	public Image getImage() { return img; }
	public void setImage(Image i) { img = i; invalidate(); }
	public String getAltText() { return alt; }
	public void setAltText(String a) { alt = a; }
	public int getAppearanceMode() { return mode; }
	int body(int w) { return img == null ? 0 : img.getHeight() + 2; }
	void paintBody(Graphics g, int w, boolean focus) {
		if (img == null) return;
		if (focus) { g.setColor(0xBFD7FF); g.fillRect(0, 0, w, img.getHeight() + 2); }
		int lay = layout & 3, x = lay == LAYOUT_CENTER ? w / 2 : lay == LAYOUT_RIGHT ? w - 2 : 2;
		g.drawImage(img, x, 1, Graphics.TOP | (lay == LAYOUT_CENTER ? Graphics.HCENTER : lay == LAYOUT_RIGHT ? Graphics.RIGHT : Graphics.LEFT));
	}
	boolean focusable() { return mode != PLAIN || !cmds.isEmpty(); }
}

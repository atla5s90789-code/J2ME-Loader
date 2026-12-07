package javax.microedition.lcdui.game;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
public class TiledLayer extends Layer {
	private int cols, rows, tw, th, nTiles;
	private int[][] cells;
	private Image img;
	private int[] anim = new int[4];
	private int nAnim;
	public TiledLayer(int cols, int rows, Image image, int tileW, int tileH) {
		super(cols * tileW, rows * tileH);
		if (cols < 1 || rows < 1 || tileW < 1 || tileH < 1) throw new IllegalArgumentException();
		this.cols = cols; this.rows = rows; cells = new int[rows][cols];
		setStaticTileSet(image, tileW, tileH);
	}
	public void setStaticTileSet(Image image, int tileW, int tileH) {
		img = image; tw = tileW; th = tileH;
		nTiles = (image.getWidth() / tileW) * (image.getHeight() / tileH);
		w = cols * tw; h = rows * th;
	}
	public int createAnimatedTile(int staticIndex) {
		if (nAnim + 1 >= anim.length) { int[] n = new int[anim.length * 2]; System.arraycopy(anim, 0, n, 0, anim.length); anim = n; }
		nAnim++; anim[nAnim] = staticIndex; return -nAnim;
	}
	public int getAnimatedTile(int idx) { return anim[-idx]; }
	public void setAnimatedTile(int idx, int staticIndex) { anim[-idx] = staticIndex; }
	public int getCell(int c, int r) { return cells[r][c]; }
	public void setCell(int c, int r, int t) { cells[r][c] = t; }
	public void fillCells(int c, int r, int nc, int nr, int t) {
		for (int j = r; j < r + nr; j++) for (int i = c; i < c + nc; i++) cells[j][i] = t;
	}
	public final int getCellWidth() { return tw; }
	public final int getCellHeight() { return th; }
	public final int getColumns() { return cols; }
	public final int getRows() { return rows; }
	int tileAt(int c, int r) { int t = cells[r][c]; if (t < 0) t = anim[-t]; return t; }
	public final void paint(Graphics g) {
		if (!visible) return;
		int cx = g.getClipX(), cy = g.getClipY(), cw = g.getClipWidth(), ch = g.getClipHeight();
		int c0 = Math.max(0, (cx - x) / tw), r0 = Math.max(0, (cy - y) / th);
		int c1 = Math.min(cols - 1, (cx + cw - 1 - x) / tw), r1 = Math.min(rows - 1, (cy + ch - 1 - y) / th);
		int per = img.getWidth() / tw;
		for (int r = r0; r <= r1; r++) {
			for (int c = c0; c <= c1; c++) {
				int t = tileAt(c, r);
				if (t <= 0) continue;
				t--;
				g.drawRegion(img, (t % per) * tw, (t / per) * th, tw, th, 0, x + c * tw, y + r * th, Graphics.TOP | Graphics.LEFT);
			}
		}
	}
	boolean opaqueAt(int px, int py) { // px,py relative to layer
		if (px < 0 || py < 0 || px >= w || py >= h) return false;
		int t = tileAt(px / tw, py / th);
		if (t <= 0) return false;
		t--;
		int per = img.getWidth() / tw;
		int[] a = new int[1];
		img.getRGB(a, 0, 1, (t % per) * tw + px % tw, (t / per) * th + py % th, 1, 1);
		return (a[0] >>> 24) != 0;
	}
}

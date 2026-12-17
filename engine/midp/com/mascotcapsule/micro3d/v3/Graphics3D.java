package com.mascotcapsule.micro3d.v3;

import java.util.Vector;
import javax.microedition.lcdui.Graphics;

public class Graphics3D {
	public static final int COMMAND_AFFINE_INDEX = 0x87000000;
	public static final int COMMAND_AMBIENT_LIGHT = 0xA0000000;
	public static final int COMMAND_ATTRIBUTE = 0x83000000;
	public static final int COMMAND_CENTER = 0x85000000;
	public static final int COMMAND_CLIP = 0x84000000;
	public static final int COMMAND_DIRECTION_LIGHT = 0xA1000000;
	public static final int COMMAND_END = 0x80000000;
	public static final int COMMAND_FLUSH = 0x82000000;
	public static final int COMMAND_LIST_VERSION_1_0 = 0xFE000001;
	public static final int COMMAND_NOP = 0x81000000;
	public static final int COMMAND_PARALLEL_SCALE = 0x90000000;
	public static final int COMMAND_PARALLEL_SIZE = 0x91000000;
	public static final int COMMAND_PERSPECTIVE_FOV = 0x92000000;
	public static final int COMMAND_PERSPECTIVE_WH = 0x93000000;
	public static final int COMMAND_TEXTURE_INDEX = 0x86000000;
	public static final int COMMAND_THRESHOLD = 0xAF000000;
	public static final int ENV_ATTR_LIGHTING = 1;
	public static final int ENV_ATTR_SEMI_TRANSPARENT = 8;
	public static final int ENV_ATTR_SPHERE_MAP = 2;
	public static final int ENV_ATTR_TOON_SHADING = 4;
	public static final int PATTR_BLEND_ADD = 64;
	public static final int PATTR_BLEND_HALF = 32;
	public static final int PATTR_BLEND_NORMAL = 0;
	public static final int PATTR_BLEND_SUB = 96;
	public static final int PATTR_COLORKEY = 16;
	public static final int PATTR_LIGHTING = 1;
	public static final int PATTR_SPHERE_MAP = 2;
	public static final int PDATA_COLOR_NONE = 0;
	public static final int PDATA_COLOR_PER_COMMAND = 1024;
	public static final int PDATA_COLOR_PER_FACE = 2048;
	public static final int PDATA_NORMAL_NONE = 0;
	public static final int PDATA_NORMAL_PER_FACE = 512;
	public static final int PDATA_NORMAL_PER_VERTEX = 768;
	public static final int PDATA_POINT_SPRITE_PARAMS_PER_CMD = 4096;
	public static final int PDATA_POINT_SPRITE_PARAMS_PER_FACE = 8192;
	public static final int PDATA_POINT_SPRITE_PARAMS_PER_VERTEX = 12288;
	public static final int PDATA_TEXURE_COORD = 12288;
	public static final int PDATA_TEXURE_COORD_NONE = 0;
	public static final int POINT_SPRITE_LOCAL_SIZE = 0;
	public static final int POINT_SPRITE_NO_PERS = 2;
	public static final int POINT_SPRITE_PERSPECTIVE = 0;
	public static final int POINT_SPRITE_PIXEL_SIZE = 1;
	public static final int PRIMITVE_LINES = 0x2000000;
	public static final int PRIMITVE_POINTS = 0x1000000;
	public static final int PRIMITVE_POINT_SPRITES = 0x5000000;
	public static final int PRIMITVE_QUADS = 0x4000000;
	public static final int PRIMITVE_TRIANGLES = 0x3000000;


	private Graphics graphics;
	private int[] pix, clip; private int pw, ph, gtx, gty, hd = 1;   // hd: HD factor of the bound surface (positions in command lists stay logical)
	private float[] zb;
	private int div = 1, rw, rh, sw, sh; private int[] rpix, spix; private float hdf = 1f;   // div > 1: 3D is drawn into a smaller buffer (engine.render3d) and enlarged on release
	private boolean bound;
	private final Vector queue = new Vector();
	private final Object[] texA = new Object[16], texO = new Object[16];

	// state used by command lists
	private static final class Env {
		AffineTrans[] affines; AffineTrans view; int cx, cy;
		int proj, sx, sy, pw, ph, near, far, angle;
		boolean light; int amb, dirI, lx, ly, lz;
		boolean toon, semi; int thr, high, low;
		int texIdx; Texture sphere;
	}

	/** One prepared draw call (model arrays + rasteriser parameters). */
	private static final class Item {
		int[] ip = new int[64]; float[] fp = new float[32];
		float[] sv, sn, uv; int[] tri, tflag, tcol, tpat;
		Object[] ta = new Object[16], to = new Object[16]; Texture sphere;
	}

	public Graphics3D() {}

	public final synchronized void bind(Graphics g) {
		if (g == null) throw new NullPointerException("Argument 'Graphics' is NULL");
		if (bound) throw new IllegalStateException("Target already bound");
		graphics = g; pix = g._pix(); pw = g._pw(); ph = g._ph(); gtx = g._tx(); gty = g._ty(); clip = g._clip(); hd = g._scale();
		div = 1;
		try { String v = System.getProperty("engine.render3d"); if (v != null) div = Integer.parseInt(v); } catch (Exception e) { div = 1; }
		if (div == 0) div = hd >= 3 ? 2 : 1;   // automatic: 3x HD draws 3D at 1.5x
		if (div < 1 || div > 4) div = 1;
		hdf = hd;
		if (div > 1) {
			rpix = pix; rw = pw; rh = ph;
			sw = (rw + div - 1) / div; sh = (rh + div - 1) / div;
			if (spix == null || spix.length != sw * sh) spix = new int[sw * sh];
			Rast.down0(rpix, rw, rh, spix, sw, sh, div, 0, 0, rw, rh);   // the picture drawn so far is the background of the 3D scene
			pix = spix; pw = sw; ph = sh; gtx = gtx / div; gty = gty / div; hdf = (float) hd / div;
			clip = new int[] {clip[0] / div, clip[1] / div, Math.min(sw, (clip[2] + div - 1) / div), Math.min(sh, (clip[3] + div - 1) / div)};
		}
		if (zb == null || zb.length != pw * ph) zb = new float[pw * ph];
		Rast.clearZ0(zb, 0, zb.length);
		queue.removeAllElements();
		bound = true;
	}

	public final void dispose() {}

	public final synchronized void release(Graphics g) {
		if (g == null) throw new NullPointerException("Argument 'Graphics' is NULL");
		if (bound) {
			flushQueue();
			if (div > 1) {
				Rast.up0(spix, sw, sh, rpix, rw, rh, div, clip[0] * div, clip[1] * div, clip[2] * div, clip[3] * div);
				rpix = null;
			}
		}
		bound = false; graphics = null; pix = null; div = 1;
	}

	private void check() { if (!bound) throw new IllegalStateException("No target is bound"); }

	public final synchronized void flush() { check(); flushQueue(); }

	private void flushQueue() {
		int n = queue.size();
		for (int pass = 0; pass < 2; pass++)
			for (int i = 0; i < n; i++) run((Item) queue.elementAt(i), pass);
		queue.removeAllElements();
		Rast.clearZ0(zb, 0, zb.length);
	}

	private void run(Item it, int pass) {
		it.ip[6] = pass;
		Rast.draw0(pix, zb, it.ip, it.fp, it.sv, it.sn, it.tri, it.uv, it.tflag, it.tcol, it.tpat, it.ta, it.to);
	}

	private Env env(FigureLayout l, Effect3D e, int x, int y) {
		Env v = new Env();
		v.view = l.affine; v.affines = l.affineArray;
		v.cx = l.centerX + x; v.cy = l.centerY + y;
		v.proj = l.projection; v.sx = l.scaleX; v.sy = l.scaleY; v.pw = l.parallelWidth; v.ph = l.parallelHeight;
		if (v.proj == COMMAND_PERSPECTIVE_FOV) { v.near = l.near; v.far = l.far; v.angle = l.angle; }
		else if (v.proj == COMMAND_PERSPECTIVE_WH) { v.near = l.near; v.far = l.far; v.pw = l.perspectiveWidth; v.ph = l.perspectiveHeight; }
		Light li = e.light;
		if (li != null) { v.light = true; v.amb = li.ambIntensity; v.dirI = li.dirIntensity; v.lx = li.direction.x; v.ly = li.direction.y; v.lz = li.direction.z; }
		v.semi = e.isTransparency; v.sphere = e.texture;
		if (e.shading == Effect3D.TOON_SHADING) { v.toon = true; v.thr = e.toonThreshold; v.high = e.toonHigh; v.low = e.toonLow; }
		return v;
	}

	/** Fill rasteriser parameters (everything except the model arrays). */
	private void setup(Item it, Env v) {
		int[] ip = it.ip; float[] fp = it.fp;
		for (int i = 0; i < ip.length; i++) ip[i] = 0;
		ip[0] = pw; ip[1] = ph; ip[2] = clip[0]; ip[3] = clip[1]; ip[4] = clip[2]; ip[5] = clip[3];
		ip[7] = v.light ? 1 : 0; ip[8] = v.toon ? 1 : 0; ip[9] = v.thr; ip[10] = v.high; ip[11] = v.low; ip[14] = v.semi ? 1 : 0;
		it.sphere = v.sphere;
		AffineTrans a = v.view;
		fp[0] = a.m00 / 4096f; fp[1] = a.m01 / 4096f; fp[2] = a.m02 / 4096f; fp[3] = a.m03;
		fp[4] = a.m10 / 4096f; fp[5] = a.m11 / 4096f; fp[6] = a.m12 / 4096f; fp[7] = a.m13;
		fp[8] = a.m20 / 4096f; fp[9] = a.m21 / 4096f; fp[10] = a.m22 / 4096f; fp[11] = a.m23;
		fp[15] = v.cx * hdf + gtx; fp[16] = v.cy * hdf + gty;
		switch (v.proj) {
			case COMMAND_PARALLEL_SIZE:
				fp[12] = 0; fp[13] = v.pw > 0 ? (float) pw / v.pw : 1f; fp[14] = v.ph > 0 ? (float) ph / v.ph : 1f; break;
			case COMMAND_PERSPECTIVE_FOV: {
				fp[12] = 1; fp[17] = v.near; fp[18] = v.far;
				float half = v.angle * (float) Math.PI / 4096f;
				if (half < 0.001f) half = 0.001f; if (half > 1.5f) half = 1.5f;
				fp[13] = fp[14] = (pw * 0.5f) / (float) Math.tan(half); break;
			}
			case COMMAND_PERSPECTIVE_WH:
				fp[12] = 1; fp[17] = v.near; fp[18] = v.far;
				fp[13] = v.pw != 0 ? pw * (float) v.near * 4096f / v.pw : 1f; fp[14] = v.ph != 0 ? ph * (float) v.near * 4096f / v.ph : fp[13]; break;   // width/height are 20.12 fixed point
			default:
				fp[12] = 0; fp[13] = v.sx / 4096f * hdf; fp[14] = v.sy / 4096f * hdf; break;
		}
		if (fp[12] != 0 && !(fp[18] > fp[17])) { fp[17] = 1; fp[18] = 32767; }
		float lx = -v.lx, ly = -v.ly, lz = -v.lz;
		float l = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
		if (l > 0) { lx /= l; ly /= l; lz /= l; }
		fp[19] = lx; fp[20] = ly; fp[21] = lz;
		fp[22] = Math.max(0, Math.min(16384, v.dirI)) / 4096f; fp[23] = Math.max(0, Math.min(4096, v.amb)) / 4096f;
	}

	private void texSlots(Item it, Texture[] t, int sel) {
		int[] ip = it.ip;
		for (int i = 0; i < 16; i++) { it.ta[i] = null; it.to[i] = null; ip[48 + i] = -1; }
		if (t == null) { if (it.sphere != null) { it.to[15] = it.sphere.pxO; ip[31] = it.sphere.w; ip[47] = it.sphere.h; ip[17] = 1; } return; }
		int n = Math.min(15, t.length);
		for (int i = 0; i < n; i++) {
			Texture x = t[i];
			if (x == null) continue;
			it.ta[i] = x.pxA; it.to[i] = x.pxO; ip[16 + i] = x.w; ip[32 + i] = x.h;
		}
		if (it.sphere != null) { it.to[15] = it.sphere.pxO; ip[31] = it.sphere.w; ip[47] = it.sphere.h; ip[17] = 1; }
		for (int f = 0; f < 16; f++) ip[48 + f] = sel >= 0 ? (sel < n ? sel : -1) : (f < n ? f : -1);
	}

	private Item figItem(Figure f, Env v, boolean copy) {
		Item it = new Item();
		setup(it, v);
		Model m = f.model;
		it.sv = copy ? (float[]) f.sv.clone() : f.sv; it.sn = f.sn == null ? null : (copy ? (float[]) f.sn.clone() : f.sn);
		it.uv = m.uv; it.tri = m.tri; it.tflag = m.tflag; it.tcol = m.tcol; it.tpat = m.tpat;
		it.ip[12] = m.ntri; it.ip[13] = f.pattern;
		texSlots(it, f.textures, f.textureIndex);
		return it;
	}

	public final synchronized void drawFigure(Figure figure, int x, int y, FigureLayout layout, Effect3D effect) {
		check();
		if (figure == null || layout == null || effect == null) throw new NullPointerException();
		Item it = figItem(figure, env(layout, effect, x, y), false);
		run(it, 0); run(it, 1);
	}

	public final synchronized void renderFigure(Figure figure, int x, int y, FigureLayout layout, Effect3D effect) {
		check();
		if (figure == null || layout == null || effect == null) throw new NullPointerException();
		queue.addElement(figItem(figure, env(layout, effect, x, y), true));
	}

	public final synchronized void renderPrimitives(Texture texture, int x, int y, FigureLayout layout, Effect3D effect,
			int command, int numPrimitives, int[] vertexCoords, int[] normals, int[] textureCoords, int[] colors) {
		check();
		if (layout == null || effect == null || vertexCoords == null || normals == null || textureCoords == null || colors == null) throw new NullPointerException();
		if (command < 0 || numPrimitives <= 0 || numPrimitives >= 256) throw new IllegalArgumentException();
		Env v = env(layout, effect, x, y);
		Item it = prim(v, texture, command | numPrimitives << 16, vertexCoords, 0, normals, 0, textureCoords, 0, colors, 0);
		if (it != null) queue.addElement(it);
	}

	public final synchronized void drawCommandList(Texture texture, int x, int y, FigureLayout layout, Effect3D effect, int[] commandList) {
		check();
		if (layout == null || effect == null || commandList == null) throw new NullPointerException();
		cmdList(texture == null ? null : new Texture[] {texture}, env(layout, effect, x, y), commandList);
	}

	public final synchronized void drawCommandList(Texture[] textures, int x, int y, FigureLayout layout, Effect3D effect, int[] commandList) {
		check();
		if (layout == null || effect == null || commandList == null) throw new NullPointerException();
		cmdList(textures, env(layout, effect, x, y), commandList);
	}

	private static final int[] PSIZE = {0, 1, 2, 3, 4, 1};

	private void cmdList(Texture[] texs, Env v, int[] c) {
		if (c.length == 0 || c[0] != COMMAND_LIST_VERSION_1_0) throw new IllegalArgumentException("Unsupported command list version");
		v.texIdx = 0;
		for (int i = 1; i < c.length; ) {
			int cmd = c[i++];
			switch (cmd & 0xFF000000) {
				case COMMAND_AFFINE_INDEX: { int n = cmd & 0xFFFFFF; if (v.affines != null && n < v.affines.length) v.view = v.affines[n]; break; }
				case COMMAND_AMBIENT_LIGHT: v.amb = c[i++]; break;
				case COMMAND_ATTRIBUTE: { int at = cmd & 0xFFFFFF; v.light = (at & ENV_ATTR_LIGHTING) != 0; v.toon = (at & ENV_ATTR_TOON_SHADING) != 0; v.semi = (at & ENV_ATTR_SEMI_TRANSPARENT) != 0; if ((at & ENV_ATTR_SPHERE_MAP) == 0) v.sphere = null; break; }
				case COMMAND_CENTER: v.cx = c[i++]; v.cy = c[i++]; break;
				case COMMAND_CLIP: i += 4; break;
				case COMMAND_DIRECTION_LIGHT: v.lx = c[i++]; v.ly = c[i++]; v.lz = c[i++]; v.dirI = c[i++]; break;
				case COMMAND_FLUSH: flushQueue(); break;
				case COMMAND_NOP: i += cmd & 0xFFFFFF; break;
				case COMMAND_PARALLEL_SCALE: v.proj = COMMAND_PARALLEL_SCALE; v.sx = c[i++]; v.sy = c[i++]; break;
				case COMMAND_PARALLEL_SIZE: v.proj = COMMAND_PARALLEL_SIZE; v.pw = c[i++]; v.ph = c[i++]; break;
				case COMMAND_PERSPECTIVE_FOV: v.proj = COMMAND_PERSPECTIVE_FOV; v.near = c[i++]; v.far = c[i++]; v.angle = c[i++]; break;
				case COMMAND_PERSPECTIVE_WH: v.proj = COMMAND_PERSPECTIVE_WH; v.near = c[i++]; v.far = c[i++]; v.pw = c[i++]; v.ph = c[i++]; break;
				case COMMAND_TEXTURE_INDEX: { int t = cmd & 0xFFFFFF; if (t >= 0 && t < 16) v.texIdx = t; break; }
				case COMMAND_THRESHOLD: v.thr = c[i++]; v.high = c[i++]; v.low = c[i++]; break;
				case COMMAND_END: return;
				default: {
					int type = cmd & 0x7000000;
					if (type == 0 || cmd < 0) throw new IllegalArgumentException();
					int num = cmd >> 16 & 0xFF, sz = PSIZE[type >> 24], len = num * 3 * sz;
					int vo = i; i += len; int no = i;
					if ((cmd & 0x300) == PDATA_NORMAL_PER_FACE) i += num * 3; else if ((cmd & 0x300) == PDATA_NORMAL_PER_VERTEX) i += len;
					int to = i;
					if (type == PRIMITVE_POINT_SPRITES) {
						if ((cmd & 0x3000) == PDATA_POINT_SPRITE_PARAMS_PER_CMD) i += 8; else if ((cmd & 0x3000) != 0) i += num * 8;
					} else if ((cmd & 0x3000) == PDATA_TEXURE_COORD) i += num * 2 * sz;
					int co = i;
					if ((cmd & 0xC00) == PDATA_COLOR_PER_COMMAND) i++; else if ((cmd & 0xC00) == PDATA_COLOR_PER_FACE) i += num;
					if (i > c.length) throw new IllegalArgumentException();
					Texture tx = texs == null ? null : texs[Math.min(v.texIdx, texs.length - 1)];
					Item it = prim(v, tx, cmd, c, vo, c, no, c, to, c, co);
					if (it != null) queue.addElement(it);
				}
			}
		}
	}

	/** Builds a draw item from a triangle/quad primitive command; other primitive types are ignored. */
	private Item prim(Env v, Texture tex, int cmd, int[] vc, int vo, int[] nm, int no, int[] tc, int to, int[] col, int co) {
		int type = cmd & 0x7000000, num = cmd >> 16 & 0xFF;
		if (type == PRIMITVE_POINTS || type == PRIMITVE_LINES || type == PRIMITVE_POINT_SPRITES) return screenPrim(v, tex, cmd, vc, vo, tc, to, col, co);
		if (type != PRIMITVE_TRIANGLES && type != PRIMITVE_QUADS) return null;
		int per = type == PRIMITVE_QUADS ? 4 : 3, ntri = type == PRIMITVE_QUADS ? num * 2 : num;
		int nvt = num * per;
		boolean tx = (cmd & 0x3000) == PDATA_TEXURE_COORD && tex != null;
		int nmode = cmd & 0x300, cmode = cmd & 0xC00;
		Item it = new Item();
		v = cloneEnv(v);
		if ((cmd & PATTR_LIGHTING) == 0) v.light = false;
		setup(it, v);
		it.sv = new float[nvt * 3]; it.sn = v.light && nmode != 0 ? new float[nvt * 3] : null;
		for (int i = 0; i < nvt * 3; i++) it.sv[i] = vc[vo + i];
		it.uv = new float[ntri * 6]; it.tri = new int[ntri * 3]; it.tflag = new int[ntri]; it.tcol = new int[ntri]; it.tpat = new int[ntri];
		int blend = (cmd & 0x60) >> 4;
		for (int p = 0; p < num; p++) {
			int b0 = p * per;
			int[] order = per == 4 ? new int[] {0, 1, 2, 2, 1, 3} : new int[] {0, 1, 2};
			for (int k = 0; k < order.length / 3; k++) {
				int t = per == 4 ? p * 2 + k : p;
				for (int j = 0; j < 3; j++) {
					int vi = b0 + order[k * 3 + j];
					it.tri[t * 3 + j] = vi;
					if (tx) { it.uv[t * 6 + j * 2] = tc[to + vi * 2]; it.uv[t * 6 + j * 2 + 1] = tc[to + vi * 2 + 1]; }
				}
				int f = blend | ((cmd & PATTR_COLORKEY) != 0 && tx ? 1 : 0) | 8 | 16;
				if (!tx) f |= 64;
				it.tflag[t] = f;
				int rgb = 0xFFFFFF;
				if (cmode == PDATA_COLOR_PER_COMMAND) rgb = col[co]; else if (cmode == PDATA_COLOR_PER_FACE) rgb = col[co + p];
				it.tcol[t] = rgb & 0xFFFFFF;
			}
		}
		if (it.sn != null) {
			for (int p = 0; p < num; p++) for (int j = 0; j < per; j++) {
				int vi = p * per + j, si = nmode == PDATA_NORMAL_PER_FACE ? p * 3 : vi * 3;
				it.sn[vi * 3] = nm[no + si]; it.sn[vi * 3 + 1] = nm[no + si + 1]; it.sn[vi * 3 + 2] = nm[no + si + 2];
			}
		}
		it.ip[12] = ntri; it.ip[13] = 0;
		Texture[] ts = tex == null ? null : new Texture[] {tex};
		texSlots(it, ts, 0);
		return it;
	}


	/** Points, lines and point sprites: projected here, then drawn as screen-space quads. */
	private Item screenPrim(Env v, Texture tex, int cmd, int[] vc, int vo, int[] tc, int to, int[] col, int co) {
		int type = cmd & 0x7000000, num = cmd >> 16 & 0xFF;
		boolean spr = type == PRIMITVE_POINT_SPRITES;
		int cmode = cmd & 0xC00, pmode = cmd & 0x3000;
		if (spr && (tex == null || pmode == 0)) return null;
		if (!spr && cmode == 0) return null;
		v = cloneEnv(v); v.light = false;
		Item it = new Item(); setup(it, v);
		float[] f = it.fp;
		boolean persp = f[12] != 0; float near = f[17], far = f[18];
		float[] sv = new float[num * 12], uv = new float[num * 12];
		int[] tri = new int[num * 6], tflag = new int[num * 2], tcol = new int[num * 2], tpat = new int[num * 2];
		int per = type == PRIMITVE_LINES ? 2 : 1;
		float[] pp = new float[6];
		float w0 = 0, h0 = 0, ang = 0, tx0 = 0, ty0 = 0, tx1 = 0, ty1 = 0; int sflag = 0;
		int tp = to;
		for (int p = 0; p < num; p++) {
			boolean ok = true;
			for (int k = 0; k < per; k++) {
				int i = vo + (p * per + k) * 3;
				float x = vc[i], y = vc[i + 1], z = vc[i + 2];
				float xv = f[0] * x + f[1] * y + f[2] * z + f[3], yv = f[4] * x + f[5] * y + f[6] * z + f[7], zv = f[8] * x + f[9] * y + f[10] * z + f[11];
				if (persp && zv < near) ok = false;
				float d = persp ? (zv > 0.001f ? zv : 0.001f) : 1f;
				pp[k * 3] = f[15] + xv * f[13] / d; pp[k * 3 + 1] = f[16] + yv * f[14] / d; pp[k * 3 + 2] = zv;
			}
			float[] q = new float[8]; float[] u = new float[8];
			if (spr) {
				if (pmode != PDATA_POINT_SPRITE_PARAMS_PER_CMD || p == 0) {
					w0 = tc[tp++]; h0 = tc[tp++]; ang = tc[tp++]; tx0 = tc[tp++]; ty0 = tc[tp++]; tx1 = tc[tp++] - 1; ty1 = tc[tp++] - 1; sflag = tc[tp++];
				}
				float zv = pp[2], d = persp ? (zv > 0.001f ? zv : 0.001f) : 1f;
				float hw = w0 * 0.5f, hh = h0 * 0.5f;
				switch (sflag & 3) {
					case 0: hw *= f[13] / d; hh *= f[14] / d; break;                      // local size, perspective
					case 1: if (persp) { hw *= near / d; hh *= near / d; } break;          // pixel size, perspective
					case 2: if (persp) { hw *= f[13] / near; hh *= f[14] / near; } else { hw *= f[13]; hh *= f[14]; } break; // local size, no perspective
					default: break;                                                          // pixel size, no perspective
				}
				double a = ang * Math.PI / 2048.0; float sn = (float) Math.sin(a), cs = (float) Math.cos(a);
				float[] cx = {-hw, -hw, hw, hw}, cy = {hh, -hh, hh, -hh};
				// corner order: (-,+) (-,-) (+,+) (+,-)  ->  A B C D
				float[] su = {tx0, tx0, tx1, tx1}, sv2 = {ty1, ty0, ty1, ty0};
				for (int k = 0; k < 4; k++) {
					q[k * 2] = pp[0] + cx[k] * cs - cy[k] * sn; q[k * 2 + 1] = pp[1] + cx[k] * sn + cy[k] * cs;
					u[k * 2] = su[k]; u[k * 2 + 1] = sv2[k];
				}
			} else if (type == PRIMITVE_POINTS) {
				float cx = (float) Math.floor(pp[0]) + 0.5f, cy = (float) Math.floor(pp[1]) + 0.5f;
				q[0] = cx - 0.5f; q[1] = cy - 0.5f; q[2] = cx + 0.5f; q[3] = cy - 0.5f; q[4] = cx - 0.5f; q[5] = cy + 0.5f; q[6] = cx + 0.5f; q[7] = cy + 0.5f;
			} else {
				float dx = pp[3] - pp[0], dy = pp[4] - pp[1], l = (float) Math.sqrt(dx * dx + dy * dy);
				float nx, ny;
				if (l < 0.001f) { nx = 0.5f; ny = 0f; dx = 0f; dy = 0.5f; } else { nx = -dy / l * 0.5f; ny = dx / l * 0.5f; }
				q[0] = pp[0] + nx; q[1] = pp[1] + ny; q[2] = pp[0] - nx; q[3] = pp[1] - ny; q[4] = pp[3] + nx; q[5] = pp[4] + ny; q[6] = pp[3] - nx; q[7] = pp[4] - ny;
			}
			float z0 = pp[2], z1 = per == 2 ? pp[5] : pp[2];
			for (int k = 0; k < 4; k++) {
				sv[p * 12 + k * 3] = q[k * 2]; sv[p * 12 + k * 3 + 1] = q[k * 2 + 1]; sv[p * 12 + k * 3 + 2] = (!spr && per == 2 && k >= 2) ? z1 : z0;
				uv[p * 12 + k * 2] = u[k * 2]; uv[p * 12 + k * 2 + 1] = u[k * 2 + 1];
			}
			int b = p * 4;
			int[] ord = {0, 1, 2, 2, 1, 3};
			for (int k = 0; k < 6; k++) tri[p * 6 + k] = ok ? b + ord[k] : 0;
			int fl = 8 | (cmd & 0x60) >> 4;
			if (spr) { if ((cmd & PATTR_COLORKEY) != 0) fl |= 1; }
			else {
				fl |= 64;
				tcol[p * 2] = tcol[p * 2 + 1] = (cmode == PDATA_COLOR_PER_COMMAND ? col[co] : col[co + p]) & 0xFFFFFF;
			}
			tflag[p * 2] = tflag[p * 2 + 1] = fl;
		}
		// uvs were stored per corner (4 per prim); expand to per-triangle-vertex layout
		float[] uv2 = new float[num * 12];
		int[] ord = {0, 1, 2, 2, 1, 3};
		for (int p = 0; p < num; p++) for (int k = 0; k < 6; k++) { uv2[p * 12 + k * 2] = uv[p * 12 + ord[k] * 2]; uv2[p * 12 + k * 2 + 1] = uv[p * 12 + ord[k] * 2 + 1]; }
		// switch to screen-space parameters
		for (int i = 0; i < 12; i++) f[i] = 0; f[0] = f[5] = f[10] = 1;
		f[12] = 0; f[13] = f[14] = 1; f[15] = f[16] = 0; f[24] = persp ? 1 : 0;
		it.ip[7] = 0; it.ip[8] = 0;
		it.sv = sv; it.sn = null; it.uv = uv2; it.tri = tri; it.tflag = tflag; it.tcol = tcol; it.tpat = tpat;
		it.ip[12] = num * 2; it.ip[13] = 0;
		texSlots(it, spr ? new Texture[] {tex} : null, 0);
		return it;
	}

	private static Env cloneEnv(Env e) {
		Env v = new Env();
		v.affines = e.affines; v.view = e.view; v.cx = e.cx; v.cy = e.cy; v.proj = e.proj; v.sx = e.sx; v.sy = e.sy; v.pw = e.pw; v.ph = e.ph;
		v.near = e.near; v.far = e.far; v.angle = e.angle; v.light = e.light; v.amb = e.amb; v.dirI = e.dirI; v.lx = e.lx; v.ly = e.ly; v.lz = e.lz;
		v.toon = e.toon; v.semi = e.semi; v.thr = e.thr; v.high = e.high; v.low = e.low; v.texIdx = e.texIdx; v.sphere = e.sphere;
		return v;
	}
}

package javax.microedition.m3g;
import java.util.Hashtable;
import javax.microedition.lcdui.Graphics;
public final class Graphics3D {
	public static final int ANTIALIAS = 2, DITHER = 4, TRUE_COLOR = 8, OVERWRITE = 16;
	private static Graphics3D inst;
	private int div = 1; private int[] rpix, spix; private int rw, rh;
	private Object target; private int[] pix; private float[] z; private int tw, th, ox, oy; private int[] clip = new int[4];
	private int vx, vy, vw, vh, lvx, lvy, lvw, lvh, hd = 1; private boolean vpSet; private float zNear, zFar = 1f; private int hints;   // vx.. are device pixels, lvx.. the logical viewport the game set; hd = HD factor of the target
	private Camera cam; private float[] proj = new float[16], view = new float[16];
	private final Light[] lights = new Light[8]; private final float[][] lightM = new float[8][16]; private int nLights;
	private final int[] ip = new int[48]; private final float[] fp = new float[76 + 8 * 16];
	private final Object[] va = new Object[4], texArr = new Object[1];
	private static final int[] NOIDX = new int[3];
	private Graphics3D() { identity(proj); identity(view); }
	public static Graphics3D getInstance() { if (inst == null) inst = new Graphics3D(); return inst; }
	static void identity(float[] m) { for (int i = 0; i < 16; i++) m[i] = (i % 5 == 0) ? 1f : 0f; }
	public static Hashtable getProperties() {
		Hashtable h = new Hashtable();
		h.put("supportAntialiasing", Boolean.FALSE); h.put("supportTrueColor", Boolean.TRUE); h.put("supportDithering", Boolean.FALSE);
		h.put("supportMipmapping", Boolean.FALSE); h.put("supportPerspectiveCorrection", Boolean.TRUE); h.put("supportLocalCameraLighting", Boolean.FALSE);
		h.put("maxLights", new Integer(8)); h.put("maxViewportWidth", new Integer(1024)); h.put("maxViewportHeight", new Integer(1024));
		h.put("maxViewportDimension", new Integer(1024)); h.put("maxTextureDimension", new Integer(1024)); h.put("maxSpriteCropDimension", new Integer(1024));
		h.put("maxTransformsPerVertex", new Integer(4)); h.put("numTextureUnits", new Integer(1));
		return h;
	}
	public void bindTarget(Object t) { bindTarget(t, true, 0); }
	public void bindTarget(Object t, boolean depth, int hints) {
		if (t == null) throw new NullPointerException();
		if (target != null) throw new IllegalStateException("Graphics3D already has a rendering target");
		int[] rp; int w, h, tx0, ty0; int[] cl;
		if (t instanceof Graphics) {
			Graphics g = (Graphics) t;
			rp = g._pix(); w = g._pw(); h = g._ph(); tx0 = g._tx(); ty0 = g._ty(); cl = g._clip(); hd = g._scale();
		} else if (t instanceof Image2D) {
			Image2D im = (Image2D) t; rp = im.px; w = im.w; h = im.h; tx0 = 0; ty0 = 0; cl = new int[] {0, 0, w, h}; hd = 1;
		} else throw new IllegalArgumentException();
		int d = 1;
		try { String v = System.getProperty("engine.render3d"); if (v != null) d = Integer.parseInt(v); } catch (Exception e) { d = 1; }
		if (d == 0) d = hd >= 3 ? 2 : 1;   // automatic: 3x HD draws 3D at 1.5x
		if (d < 1) d = 1;
		div = d; rpix = rp; rw = w; rh = h; ox = tx0; oy = ty0; clip = cl;
		if (d > 1) {
			int sw = (w + d - 1) / d, sh = (h + d - 1) / d;
			if (spix == null || spix.length != sw * sh) spix = new int[sw * sh];
			down0(rp, w, h, spix, sw, sh, d, 0, 0, w, h);
			pix = spix; tw = sw; th = sh;
		} else { pix = rp; tw = w; th = h; }
		target = t; this.hints = hints;
		if (depth) { if (z == null || z.length != tw * th) z = new float[tw * th]; } else z = null;
		vx = lvx * hd; vy = lvy * hd; vw = lvw * hd; vh = lvh * hd;
		if (!vpSet || vx + vw > rw + 4096) { vx = 0; vy = 0; vw = rw; vh = rh; }
	}
	public void releaseTarget() {
		if (target != null && div > 1) {
			int x0 = Math.max(clip[0], vx + ox), y0 = Math.max(clip[1], vy + oy), x1 = Math.min(clip[2], vx + ox + vw), y1 = Math.min(clip[3], vy + oy + vh);
			if (x0 < x1 && y0 < y1) up0(spix, tw, th, rpix, rw, rh, div, x0, y0, x1, y1);
		}
		target = null; pix = null; rpix = null; div = 1;
	}
	public Object getTarget() { return target; }
	public void setViewport(int x, int y, int w, int h) {
		if (w <= 0 || h <= 0 || w > 1024 || h > 1024) throw new IllegalArgumentException();
		lvx = x; lvy = y; lvw = w; lvh = h; vx = x * hd; vy = y * hd; vw = w * hd; vh = h * hd; vpSet = true;
	}
	public int getViewportX() { return vx / hd; } public int getViewportY() { return vy / hd; }
	public int getViewportWidth() { return vw / hd; } public int getViewportHeight() { return vh / hd; }
	public void setDepthRange(float n, float f) { zNear = n; zFar = f; }
	public float getDepthRangeNear() { return zNear; } public float getDepthRangeFar() { return zFar; }
	public boolean isDepthBufferEnabled() { return z != null; }
	public int getHints() { return hints; }
	public void setHints(int h) { hints = h; }
	public static int getMaxTextureUnits() { return 1; }
	public void clear(Background bg) {
		if (target == null) throw new IllegalStateException();
		int x0 = Math.max(clip[0], vx + ox), y0 = Math.max(clip[1], vy + oy), x1 = Math.min(clip[2], vx + ox + vw), y1 = Math.min(clip[3], vy + oy + vh);
		if (x0 >= x1 || y0 >= y1) return;
		int col = 0, flags = 3;
		if (bg != null) { col = bg.color; flags = (bg.colorClear ? 1 : 0) | (bg.depthClear ? 2 : 0); }
		if (div > 1) {
			clear0(spix, z, tw, x0 / div, y0 / div, Math.min(tw, (x1 + div - 1) / div), Math.min(th, (y1 + div - 1) / div), col, flags);
			if (bg != null && bg.image != null && bg.colorClear) {
				clear0(rpix, null, rw, x0, y0, x1, y1, col, 1);
				drawBackgroundImage(bg, rpix, rw, x0, y0, x1, y1);
				down0(rpix, rw, rh, spix, tw, th, div, x0, y0, x1, y1);
			}
			return;
		}
		clear0(pix, z, tw, x0, y0, x1, y1, col, flags);
		if (bg != null && bg.image != null && bg.colorClear) drawBackgroundImage(bg, pix, tw, x0, y0, x1, y1);
	}
	private void drawBackgroundImage(Background bg, int[] pix, int tw, int x0, int y0, int x1, int y1) {
		Image2D im = bg.image; int cw = bg.cw, ch = bg.ch;
		if (cw <= 0 || ch <= 0) return;
		int bx = vx + ox, by = vy + oy;
		for (int y = y0; y < y1; y++) {
			int ry = y - by;
			if (bg.modeY == Background.BORDER && ry >= ch) break;
			int sy = bg.cy + (ry % ch);
			if (sy < 0 || sy >= im.h) continue;
			int x = x0;
			while (x < x1) {
				int rx = x - bx;
				if (bg.modeX == Background.BORDER && rx >= cw) break;
				int sx = rx % cw, n = Math.min(cw - sx, x1 - x);
				if (bg.cx + sx + n > im.w) n = im.w - bg.cx - sx;
				if (n <= 0) break;
				System.arraycopy(im.px, sy * im.w + bg.cx + sx, pix, y * tw + x, n);
				for (int i = 0; i < n; i++) pix[y * tw + x + i] |= 0xFF000000;
				x += n;
			}
		}
	}
	public void setCamera(Camera c, Transform t) {
		cam = c;
		if (c == null) { identity(proj); identity(view); return; }
		System.arraycopy(c.proj.m, 0, proj, 0, 16);
		float[] m = t == null ? null : t.m;
		if (m == null) identity(view); else if (!Transform.inv(m, view)) identity(view);
	}
	public Camera getCamera(Transform t) { if (t != null) { if (!Transform.inv(view, t.m)) t.setIdentity(); } return cam; }
	public int addLight(Light l, Transform t) {
		if (l == null) throw new NullPointerException();
		if (nLights >= 8) return -1;
		lights[nLights] = l; if (t == null) identity(lightM[nLights]); else System.arraycopy(t.m, 0, lightM[nLights], 0, 16);
		return nLights++;
	}
	public void setLight(int i, Light l, Transform t) {
		if (i < 0 || i >= 8) throw new IndexOutOfBoundsException();
		lights[i] = l; if (t == null) identity(lightM[i]); else System.arraycopy(t.m, 0, lightM[i], 0, 16);
		if (i >= nLights) nLights = i + 1;
	}
	public void resetLights() { nLights = 0; for (int i = 0; i < 8; i++) lights[i] = null; }
	public int getLightCount() { return nLights; }
	public Light getLight(int i, Transform t) { if (t != null) t.set(lightM[i]); return lights[i]; }
	public void render(World w) {
		if (target == null) throw new IllegalStateException();
		Camera c = w.camera;
		if (c == null) throw new IllegalStateException("World has no active camera");
		Transform ct = new Transform();
		if (!c.getTransformTo(w, ct)) throw new IllegalStateException("Camera is not in the world");
		setCamera(c, ct);
		resetLights();
		gatherLights(w, new float[16], true);
		clear(w.background);
		float[] id = new float[16]; identity(id);
		renderTree(w, id, 1f, true, c.scope, false);
	}
	public void render(Node n, Transform t) {
		if (target == null) throw new IllegalStateException();
		if (n instanceof Sprite3D || n instanceof Mesh || n instanceof Group) {
			float[] m = t == null ? new float[16] : (float[]) t.m.clone();
			if (t == null) identity(m);
			renderTree(n, m, 1f, false, -1, false);
		} else throw new IllegalArgumentException();
	}
	public void render(VertexBuffer vb, IndexBuffer ib, Appearance ap, Transform t) { render(vb, ib, ap, t, -1); }
	public void render(VertexBuffer vb, IndexBuffer ib, Appearance ap, Transform t, int scope) {
		if (target == null) throw new IllegalStateException();
		if (vb == null || ib == null || ap == null) throw new NullPointerException();
		float[] m = new float[16]; if (t == null) identity(m); else System.arraycopy(t.m, 0, m, 0, 16);
		draw(vb, ib, ap, m, 1f, null);
	}
	private void gatherLights(Node n, float[] parent, boolean isRoot) {
		float[] w = new float[16];
		if (isRoot) System.arraycopy(parent, 0, w, 0, 16);
		else { Transform t = new Transform(); n.getCompositeTransform(t); Transform.mul(parent, t.m, w); }
		if (n instanceof Light && n.render) { if (nLights < 8) { lights[nLights] = (Light) n; System.arraycopy(w, 0, lightM[nLights], 0, 16); nLights++; } }
		if (n instanceof Group) { Group g = (Group) n; for (int i = 0; i < g.children.size(); i++) gatherLights((Node) g.children.elementAt(i), w, false); }
	}
	private void renderTree(Node n, float[] parent, float alpha, boolean isWorld, int camScope, boolean skipSelf) {
		if (!n.render) return;
		if ((n.scope & camScope) == 0 && camScope != -1 && n.scope != -1) return;
		float[] w = new float[16];
		if (isWorld && n instanceof World) System.arraycopy(parent, 0, w, 0, 16);
		else { Transform t = new Transform(); n.getCompositeTransform(t); Transform.mul(parent, t.m, w); }
		float a = alpha * n.alpha;
		if (n instanceof Mesh) {
			Mesh m = (Mesh) n; float[] pos = m.deformed();
			for (int i = 0; i < m.ibs.length; i++) if (m.aps[i] != null) draw(m.vb, m.ibs[i], m.aps[i], w, a, pos);
		} else if (n instanceof Sprite3D) drawSprite((Sprite3D) n, w, a);
		else if (n instanceof Group) {
			Group g = (Group) n;
			for (int i = 0; i < g.children.size(); i++) renderTree((Node) g.children.elementAt(i), w, a, false, camScope, false);
		}
	}
	static float[] decodePositions(VertexBuffer vb) {
		VertexArray p0 = vb.pos;
		if (vb.restCache != null && vb.restArr == p0 && vb.restVer == p0.ver) return vb.restCache;
		float[] r = decode(vb); vb.restCache = r; vb.restArr = p0; vb.restVer = p0.ver; return r;
	}
	private static float[] decode(VertexBuffer vb) {
		VertexArray p = vb.pos; int n = p.n; float[] o = new float[n * 3];
		for (int i = 0; i < n; i++) {
			o[i * 3] = p.comp(i, 0) * vb.pScale + vb.pBias[0]; o[i * 3 + 1] = p.comp(i, 1) * vb.pScale + vb.pBias[1]; o[i * 3 + 2] = p.comp(i, 2) * vb.pScale + vb.pBias[2];
		}
		return o;
	}
	private static int kind(VertexArray a) { return a.size; }
	private static void color(float[] f, int o, int argb) {
		f[o] = ((argb >> 16) & 255) / 255f; f[o + 1] = ((argb >> 8) & 255) / 255f; f[o + 2] = (argb & 255) / 255f; f[o + 3] = ((argb >>> 24) & 255) / 255f;
	}
	private void draw(VertexBuffer vb, IndexBuffer ib, Appearance ap, float[] model, float alpha, float[] posF) {
		if (vb.pos == null || ib.tris.length < 3) return;
		int[] ip = this.ip; float[] fp = this.fp;
		for (int i = 0; i < ip.length; i++) ip[i] = 0;
		for (int i = 0; i < 76; i++) fp[i] = 0f;
		float[] mv = new float[16], mvp = new float[16];
		Transform.mul(view, model, mv); Transform.mul(proj, mv, mvp);
		System.arraycopy(mvp, 0, fp, 0, 16); System.arraycopy(mv, 0, fp, 16, 16);
		int d = div;
		ip[0] = tw; ip[1] = th; ip[2] = (vx + ox) / d; ip[3] = (vy + oy) / d; ip[4] = Math.max(1, vw / d); ip[5] = Math.max(1, vh / d);
		ip[6] = clip[0] / d; ip[7] = clip[1] / d; ip[8] = (clip[2] + d - 1) / d; ip[9] = (clip[3] + d - 1) / d;
		PolygonMode pm = ap.poly;
		ip[10] = pm == null ? 1 : (pm.cull == PolygonMode.CULL_BACK ? 1 : pm.cull == PolygonMode.CULL_FRONT ? 2 : 0);
		ip[11] = pm != null && pm.wind == PolygonMode.WINDING_CW ? 1 : 0;
		ip[12] = pm == null || pm.shade == PolygonMode.SHADE_SMOOTH ? 1 : 0;
		ip[13] = pm != null && pm.twoSided ? 1 : 0;
		CompositingMode cm = ap.comp;
		if (cm == null) { ip[16] = 0; ip[17] = 0; ip[18] = 1; ip[19] = 1; ip[20] = 0xF; }
		else {
			ip[16] = cm.blend == CompositingMode.ALPHA ? 1 : cm.blend == CompositingMode.ALPHA_ADD ? 2 : cm.blend == CompositingMode.MODULATE ? 3 : cm.blend == CompositingMode.MODULATE_X2 ? 4 : 0;
			ip[17] = (int) (cm.thr * 255f + 0.5f); ip[18] = cm.depthTest ? 1 : 0; ip[19] = cm.depthWrite ? 1 : 0; ip[20] = (cm.colorWrite ? 0xE : 0) | (cm.alphaWrite ? 1 : 0);
		}
		Fog fg = ap.fog;
		if (fg != null) {
			ip[23] = fg.mode == Fog.LINEAR ? 1 : 2;
			fp[62] = ((fg.color >> 16) & 255) / 255f; fp[63] = ((fg.color >> 8) & 255) / 255f; fp[64] = (fg.color & 255) / 255f;
			fp[65] = fg.near; fp[66] = fg.far; fp[67] = fg.density;
		}
		int nv = vb.pos.n;
		ip[24] = nv;
		if (posF != null) { ip[25] = 3; ip[26] = 3; va[0] = posF; fp[32] = 1f; fp[33] = 0f; fp[34] = 0f; fp[35] = 0f; }
		else { ip[25] = kind(vb.pos); ip[26] = vb.pos.comps; va[0] = vb.pos.size == 1 ? (Object) vb.pos.b : (Object) vb.pos.s; fp[32] = vb.pScale; fp[33] = vb.pBias[0]; fp[34] = vb.pBias[1]; fp[35] = vb.pBias[2]; }
		if (vb.nor != null) { ip[27] = kind(vb.nor); va[1] = vb.nor.size == 1 ? (Object) vb.nor.b : (Object) vb.nor.s; } else va[1] = null;
		if (vb.col != null) { ip[28] = 1; ip[29] = vb.col.comps; va[2] = vb.col.b; } else va[2] = null;
		Texture2D tx = ap.tex[0];
		VertexArray ta = vb.tex[0];
		if (tx != null && ta != null && tx.image != null) {
			ip[30] = kind(ta); ip[31] = ta.comps; va[3] = ta.size == 1 ? (Object) ta.b : (Object) ta.s;
			fp[36] = vb.tScale[0]; fp[37] = vb.tBias[0][0]; fp[38] = vb.tBias[0][1];
			ip[32] = 1; ip[33] = tx.image.w; ip[34] = tx.image.h; ip[35] = tx.image.format - Image2D.ALPHA;
			ip[36] = tx.blend == Texture2D.FUNC_REPLACE ? 0 : tx.blend == Texture2D.FUNC_MODULATE ? 1 : tx.blend == Texture2D.FUNC_DECAL ? 2 : tx.blend == Texture2D.FUNC_BLEND ? 3 : 4;
			ip[37] = tx.wrapS == Texture2D.WRAP_CLAMP ? 1 : 0; ip[38] = tx.wrapT == Texture2D.WRAP_CLAMP ? 1 : 0; ip[39] = tx.imageF == Texture2D.FILTER_LINEAR ? 1 : 0;
			texArr[0] = tx.image.px;
			fp[68] = ((tx.blendColor >> 16) & 255) / 255f; fp[69] = ((tx.blendColor >> 8) & 255) / 255f; fp[70] = (tx.blendColor & 255) / 255f; fp[71] = 1f;
		} else { va[3] = null; texArr[0] = null; }
		color(fp, 40, vb.defColor);
		fp[44] = alpha;
		Material mt = ap.mat;
		if (mt != null) {
			ip[14] = 1; ip[40] = mt.track ? 3 : 0;
			color(fp, 45, mt.amb); color(fp, 49, mt.dif); color(fp, 53, mt.spec); color(fp, 57, mt.emi); fp[61] = mt.shin;
			float ar = 0, ag = 0, ab = 0; int nl = 0;
			for (int i = 0; i < nLights; i++) {
				Light l = lights[i]; if (l == null) continue;
				float cr = ((l.color >> 16) & 255) / 255f * l.intensity, cg = ((l.color >> 8) & 255) / 255f * l.intensity, cb = (l.color & 255) / 255f * l.intensity;
				if (l.mode == Light.AMBIENT) { ar += cr; ag += cg; ab += cb; continue; }
				int o = 76 + nl * 16; float[] lm = lightM[i];
				// eye-space light matrix
				float[] em = new float[16]; Transform.mul(view, lm, em);
				fp[o + 1] = cr; fp[o + 2] = cg; fp[o + 3] = cb;
				if (l.mode == Light.DIRECTIONAL) {
					float dx = em[2], dy = em[6], dz = em[10], len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz); if (len > 0) { dx /= len; dy /= len; dz /= len; }
					fp[o] = 0; fp[o + 4] = dx; fp[o + 5] = dy; fp[o + 6] = dz;
				} else {
					fp[o] = l.mode == Light.OMNI ? 1 : 2; fp[o + 4] = em[3]; fp[o + 5] = em[7]; fp[o + 6] = em[11];
					fp[o + 7] = l.kc; fp[o + 8] = l.kl; fp[o + 9] = l.kq;
					if (l.mode == Light.SPOT) {
						float dx = -em[2], dy = -em[6], dz = -em[10], len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz); if (len > 0) { dx /= len; dy /= len; dz /= len; }
						fp[o + 10] = l.spotExp; fp[o + 11] = (float) Math.cos(Math.toRadians(l.spotAngle)); fp[o + 13] = dx; fp[o + 14] = dy; fp[o + 15] = dz;
					}
				}
				nl++;
			}
			ip[15] = nl; fp[72] = ar; fp[73] = ag; fp[74] = ab;
		}
		ip[42] = ib.tris.length;
		draw0(pix, z, ip, fp, va, ib.tris, texArr);
	}
	private void drawSprite(Sprite3D s, float[] model, float alpha) {
		if (s.image == null) return;
		float[] mv = new float[16]; Transform.mul(view, model, mv);
		float ex = mv[3], ey = mv[7], ez = mv[11];
		float hw, hh;
		if (s.scaled) {
			float sc = (float) Math.sqrt(mv[0] * mv[0] + mv[4] * mv[4] + mv[8] * mv[8]);
			hw = s.cw * 0.5f * sc; hh = s.ch * 0.5f * sc;
		} else {
			float d = proj[15] == 1f ? 1f : -ez;
			hw = s.cw * hd * 0.5f * (2f / vw) * d / proj[0]; hh = s.ch * hd * 0.5f * (2f / vh) * d / proj[5];
		}
		float[] pos = {ex - hw, ey + hh, ez, ex + hw, ey + hh, ez, ex + hw, ey - hh, ez, ex - hw, ey - hh, ez};
		VertexBuffer vb = new VertexBuffer();
		VertexArray p = new VertexArray(4, 3, 2);
		vb.pos = p; vb.count = 4;
		short[] uv = new short[8];
		float u0 = (float) s.cx / s.image.w, v0 = (float) s.cy / s.image.h, u1 = (float) (s.cx + s.cw) / s.image.w, v1 = (float) (s.cy + s.ch) / s.image.h;
		VertexArray ta = new VertexArray(4, 2, 2);
		short[] t = {0, 0, 1000, 0, 1000, 1000, 0, 1000};
		vb.tex[0] = ta; vb.tScale[0] = 1f / 1000f; vb.tBias[0][0] = 0; vb.tBias[0][1] = 0;
		for (int i = 0; i < 4; i++) { ta.s[i * 2] = (short) Math.round((i == 0 || i == 3 ? u0 : u1) * 1000f); ta.s[i * 2 + 1] = (short) Math.round((i < 2 ? v0 : v1) * 1000f); }
		IndexBuffer ib = new TriangleStripArray(new int[] {0, 3, 1, 2}, new int[] {4});
		float[] sv = view, sp = proj; float[] id = new float[16]; identity(id);
		view = id;
		Appearance ap = s.app;
		Appearance a2 = new Appearance(); a2.comp = ap.comp; a2.fog = ap.fog; a2.mat = ap.mat; a2.tex[0] = ap.tex[0];
		if (a2.tex[0] == null) { Texture2D tt = new Texture2D(s.image); tt.blend = Texture2D.FUNC_MODULATE; a2.tex[0] = tt; }
		else a2.tex[0].image = a2.tex[0].image == null ? s.image : a2.tex[0].image;
		PolygonMode pm = new PolygonMode(); pm.cull = PolygonMode.CULL_NONE; a2.poly = pm;
		draw(vb, ib, a2, id, alpha, pos);
		view = sv; proj = sp;
	}
	static native void down0(int[] real, int rw, int rh, int[] small, int sw, int sh, int div, int x0, int y0, int x1, int y1);
	static native void up0(int[] small, int sw, int sh, int[] real, int rw, int rh, int div, int x0, int y0, int x1, int y1);
	static native void skin0(float[] rest, float[] out, float[] mats, int[] ranges);
	static native void axpy0(float[] out, float[] src, float w);
	static native void clear0(int[] pix, float[] z, int pw, int x0, int y0, int x1, int y1, int color, int flags);
	static native void draw0(int[] pix, float[] z, int[] ip, float[] fp, Object[] va, int[] idx, Object[] tex);
}

package javax.microedition.m3g;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Vector;
public class Loader {
	private Loader() {}
	static native int inflate0(byte[] in, int off, int len, byte[] out, int outLen);
	public static Object3D[] load(String name) throws IOException {
		InputStream in = Loader.class.getResourceAsStream(name);
		if (in == null) throw new IOException("resource not found: " + name);
		ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[2048]; int n;
		while ((n = in.read(b, 0, b.length)) > 0) o.write(b, 0, n);
		byte[] d = o.toByteArray();
		return load(d, 0);
	}
	public static Object3D[] load(byte[] data, int offset) throws IOException {
		if (data == null) throw new NullPointerException();
		if (offset < 0 || offset >= data.length) throw new IndexOutOfBoundsException();
		try { return new Loader.Parse(data, offset).run(); }
		catch (ArrayIndexOutOfBoundsException e) { throw new IOException("truncated M3G data"); }
	}
	static String hexAt(byte[] d, int a, int n) { StringBuffer h = new StringBuffer(); for (int q = Math.max(a, 0); q < a + n && q < d.length; q++) h.append(Integer.toHexString((d[q] & 255) | 256).substring(1)).append(' '); return h.toString(); }
	static final class Parse {
		final byte[] d; int p; final int off0; int fileEnd;
		final Vector objs = new Vector(), refd = new Vector();
		Parse(byte[] data, int off) { d = data; p = off; off0 = off; fileEnd = data.length; }
		int u8() { return d[p++] & 255; }
		int u16() { int v = (d[p] & 255) | ((d[p + 1] & 255) << 8); p += 2; return v; }
		int i32() { int v = (d[p] & 255) | ((d[p + 1] & 255) << 8) | ((d[p + 2] & 255) << 16) | ((d[p + 3] & 255) << 24); p += 4; return v; }
		float f() { return Float.intBitsToFloat(i32()); }
		boolean bool() { return d[p++] != 0; }
		int rgb() { int r = u8(), g = u8(), b = u8(); return (r << 16) | (g << 8) | b; }
		int rgba() { int r = u8(), g = u8(), b = u8(), a = u8(); return (a << 24) | (r << 16) | (g << 8) | b; }
		Object3D ref() throws IOException {
			int i = i32();
			if (i == 0) return null;
			if (i < 0 || i > objs.size()) throw new IOException("bad object reference " + i);
			refd.setElementAt(Boolean.TRUE, i - 1);
			return (Object3D) objs.elementAt(i - 1);
		}
		Object3D[] run() throws IOException {
			byte[] id = {(byte) 0xAB, 0x4A, 0x53, 0x52, 0x31, 0x38, 0x34, (byte) 0xBB, 0x0D, 0x0A, 0x1A, 0x0A};
			for (int i = 0; i < 12; i++) if (d[p + i] != id[i]) throw new IOException("not an M3G file");
			p += 12;
			while (p + 13 <= fileEnd) {
				int comp = u8(), total = i32(), unc = i32();
				int payloadLen = total - 13;
				byte[] buf; int start;
				if (comp == 1) {
					buf = new byte[unc];
					if (inflate0(d, p, payloadLen, buf, unc) < 0) throw new IOException("bad compressed section");
					start = 0;
				} else { buf = d; start = p; }
				int end = start + unc;
				int savedP = p; byte[] saved = null;
				Parse sub = comp == 1 ? new Parse(buf, 0) : this;
				if (comp == 1) { for (int i = 0; i < objs.size(); i++) { sub.objs.addElement(objs.elementAt(i)); sub.refd.addElement(refd.elementAt(i)); } }
				sub.p = start;
				while (sub.p < end) {
					int type = sub.u8(), len = sub.i32(), next = sub.p + len;
					Object3D o;
					int bodyStart = sub.p;
					try { o = sub.object(type, next); }
					catch (RuntimeException rex) { throw new IOException("truncated M3G data [type " + type + " len " + len + " p " + sub.p + " size " + sub.d.length + " start " + bodyStart + " hx " + hexAt(sub.d, bodyStart - 40, 60) + "]"); }
					catch (IOException ex) {
						StringBuffer hx = new StringBuffer();
						for (int q = bodyStart; q < next && q < bodyStart + 64; q++) { int v = sub.d[q] & 255; hx.append(Integer.toHexString(v | 256).substring(1)).append(' '); }
						throw new IOException(ex.getMessage() + " [type " + type + " index " + (sub.objs.size() + 1) + " len " + len + " at +" + (sub.p - bodyStart) + ": " + hx + "]");
					}
					sub.objs.addElement(o); sub.refd.addElement(Boolean.FALSE);
					sub.p = next;
				}
				if (comp == 1) {
					for (int i = objs.size(); i < sub.objs.size(); i++) { objs.addElement(sub.objs.elementAt(i)); refd.addElement(sub.refd.elementAt(i)); }
					for (int i = 0; i < refd.size(); i++) if (sub.refd.elementAt(i) == Boolean.TRUE) refd.setElementAt(Boolean.TRUE, i);
				}
				p = savedP + payloadLen + 4;
				if (comp == 1) { /* p already advanced */ }
			}
			Vector roots = new Vector();
			for (int i = 0; i < objs.size(); i++) { Object3D o = (Object3D) objs.elementAt(i); if (o != null && refd.elementAt(i) != Boolean.TRUE) roots.addElement(o); }
			Object3D[] r = new Object3D[roots.size()];
			for (int i = 0; i < r.length; i++) r[i] = (Object3D) roots.elementAt(i);
			return r;
		}
		void base(Object3D o) throws IOException {
			o.userID = i32();
			int n = i32();
			for (int i = 0; i < n; i++) { AnimationTrack t = (AnimationTrack) ref(); if (t != null) o.addAnimationTrack(t); }
			int np = i32();
			for (int i = 0; i < np; i++) { i32(); int l = i32(); p += l; }
		}
		void xform(Transformable t) {
			if (bool()) {
				t.tx = f(); t.ty = f(); t.tz = f(); t.sx = f(); t.sy = f(); t.sz = f();
				float ang = f(), ax = f(), ay = f(), az = f();
				t.setOrientation(ang, ax, ay, az);
			}
			if (bool()) { float[] m = new float[16]; for (int i = 0; i < 16; i++) m[i] = f(); t.gen.set(m); }
		}
		void node(Node n) throws IOException {
			base(n); xform(n);
			n.render = bool(); n.pick = bool(); n.alpha = u8() / 255f; n.scope = i32();
			if (bool()) { n.zT = u8(); n.yT = u8(); i32(); i32(); }   // alignment: targets + reference indices (references ignored)
		}
		Object3D object(int type, int end) throws IOException {
			switch (type) {
				case 0: { u8(); u8(); bool(); int tot = i32(); i32(); if (tot > 0 && off0 + tot <= d.length) fileEnd = off0 + tot; while (d[p++] != 0) { } return null; }
				case 255: { return null; }
				case 1: { AnimationController c = new AnimationController(); base(c); c.speed = f(); c.weight = f(); c.start = i32(); c.end = i32(); c.refSeq = f(); c.refWorld = i32(); return c; }
				case 2: {
					int save = p; base(new Group()); // skip common block (tracks on tracks not supported)
					int p0 = p; p = save;
					AnimationTrack t = trackBody();
					return t;
				}
				case 3: {
					Appearance a = new Appearance(); base(a);
					a.layer = u8();
					for (int k = 0; k < 4; k++) {   // fog / compositing / polygon / material: assign by type so field order cannot matter
						Object3D r = ref();
						if (r instanceof Fog) a.fog = (Fog) r; else if (r instanceof CompositingMode) a.comp = (CompositingMode) r;
						else if (r instanceof PolygonMode) a.poly = (PolygonMode) r; else if (r instanceof Material) a.mat = (Material) r;
					}
					int n = i32(); for (int i = 0; i < n; i++) { Texture2D t = (Texture2D) ref(); if (i < 8) a.tex[i] = t; }
					return a;
				}
				case 4: {
					Background b = new Background(); base(b);
					b.color = rgba(); Image2D im = (Image2D) ref(); b.modeX = u8(); b.modeY = u8();
					b.cx = i32(); b.cy = i32(); b.cw = i32(); b.ch = i32(); b.depthClear = bool(); b.colorClear = bool();
					b.image = im; if (im != null && b.cw == 0) { b.cw = im.w; b.ch = im.h; }
					return b;
				}
				case 5: {
					Camera c = new Camera(); node(c);
					int pt = u8();
					if (pt == Camera.GENERIC) { float[] m = new float[16]; for (int i = 0; i < 16; i++) m[i] = f(); Transform t = new Transform(); t.set(m); c.setGeneric(t); }
					else { float a = f(), b = f(), n = f(), fr = f(); if (pt == Camera.PERSPECTIVE) c.perspectiveRaw(a, b, n, fr); else c.parallelRaw(a, b, n, fr); }
					return c;
				}
				case 6: {
					CompositingMode c = new CompositingMode(); base(c);
					c.depthTest = bool(); c.depthWrite = bool(); c.colorWrite = bool(); c.alphaWrite = bool(); c.blend = u8(); c.thr = u8() / 255f; c.offF = f(); c.offU = f();
					return c;
				}
				case 7: {
					Fog g = new Fog(); base(g); g.color = rgb(); g.mode = u8();
					if (g.mode == Fog.EXPONENTIAL) g.density = f(); else { g.near = f(); g.far = f(); }
					return g;
				}
				case 8: {
					PolygonMode m = new PolygonMode(); base(m);
					m.cull = u8(); m.shade = u8(); m.wind = u8(); m.twoSided = bool(); m.localCam = bool(); m.persp = bool();
					return m;
				}
				case 9: {
					Group g = new Group(); node(g);
					int n = i32(); for (int i = 0; i < n; i++) { Node c = (Node) ref(); if (c != null) g.addChild(c); }
					return g;
				}
				case 10: {
					Object3D tmp = new Group(); base(tmp);
					int fmt = u8(); boolean mut = bool(); int w = i32(), h = i32();
					Image2D im;
					if (!mut) {
						int pl = i32(); byte[] pal = new byte[pl]; System.arraycopy(d, p, pal, 0, pl); p += pl;
						int dl = i32(); byte[] px = new byte[dl]; System.arraycopy(d, p, px, 0, dl); p += dl;
						im = pl > 0 ? new Image2D(fmt, w, h, px, pal) : new Image2D(fmt, w, h, px);
					} else im = new Image2D(fmt, w, h);
					im.userID = tmp.userID; im.tracks = tmp.tracks;
					return im;
				}
				case 11: {
					Object3D tmp = new Group(); base(tmp);
					int enc = u8(); int first = 0; int[] idx = null;
					if (enc == 0) first = i32(); else if (enc == 1) first = u8(); else if (enc == 2) first = u16();
					else { int n = i32(); idx = new int[n]; for (int i = 0; i < n; i++) idx[i] = enc == 128 ? i32() : enc == 129 ? u8() : u16(); }
					int ns = i32(); int[] lens = new int[ns]; for (int i = 0; i < ns; i++) lens[i] = i32();
					TriangleStripArray t = idx == null ? new TriangleStripArray(first, lens) : new TriangleStripArray(idx, lens);
					t.userID = tmp.userID; t.tracks = tmp.tracks;
					return t;
				}
				case 12: {
					Light l = new Light(); node(l);
					l.kc = f(); l.kl = f(); l.kq = f(); l.color = rgb(); l.mode = u8(); l.intensity = f(); l.spotAngle = f(); l.spotExp = f();
					return l;
				}
				case 13: {
					Material m = new Material(); base(m);
					m.amb = 0xFF000000 | rgb(); m.dif = rgba(); m.emi = 0xFF000000 | rgb(); m.spec = 0xFF000000 | rgb(); m.shin = f(); m.track = bool();
					return m;
				}
				case 14: case 15: case 16: return meshLike(type);
				case 17: {
					Texture2D t = new Texture2D(new Image2D(Image2D.RGBA, 1, 1)); base(t); xform(t);
					Image2D im = (Image2D) ref(); if (im != null) t.image = im;
					t.blendColor = rgb(); t.blend = u8(); t.wrapS = u8(); t.wrapT = u8(); t.levelF = u8(); t.imageF = u8();
					return t;
				}
				case 18: {
					Sprite3D s = new Sprite3D(false, new Image2D(Image2D.RGBA, 1, 1), new Appearance());
					node(s);
					Image2D im = (Image2D) ref(); Appearance a = (Appearance) ref();
					if (im != null) s.image = im; if (a != null) s.app = a;
					s.scaled = bool(); s.cx = i32(); s.cy = i32(); s.cw = i32(); s.ch = i32();
					return s;
				}
				case 19: {
					Object3D tmp = new Group(); base(tmp);
					int interp = u8(), rep = u8(), enc = u8(), dur = i32(), vf = i32(), vl = i32(), comps = i32(), n = i32();
					KeyframeSequence k = new KeyframeSequence(n, comps, interp);
					k.repeat = rep; k.duration = dur; k.vFirst = vf; k.vLast = vl;
					float[] bias = null, scale = null;
					if (enc != 0) { bias = new float[comps]; scale = new float[comps]; for (int i = 0; i < comps; i++) bias[i] = f(); for (int i = 0; i < comps; i++) scale[i] = f(); }
					for (int i = 0; i < n; i++) {
						k.times[i] = i32();
						for (int c = 0; c < comps; c++) {
							if (enc == 0) k.vals[i][c] = f();
							else if (enc == 1) k.vals[i][c] = bias[c] + scale[c] * (u8() / 255f);
							else k.vals[i][c] = bias[c] + scale[c] * (u16() / 65535f);
						}
					}
					k.userID = tmp.userID; k.tracks = tmp.tracks;
					return k;
				}
				case 20: {
					Object3D tmp = new Group(); base(tmp);
					int cs = u8(), cc = u8(), enc = u8(), vc = u16();
					VertexArray v = new VertexArray(vc, cc, cs);
					if (cs == 1) {
						for (int i = 0; i < vc; i++) for (int c = 0; c < cc; c++) { byte b = d[p++]; if (enc == 1 && i > 0) b += v.b[(i - 1) * cc + c]; v.b[i * cc + c] = b; }
					} else {
						for (int i = 0; i < vc; i++) for (int c = 0; c < cc; c++) { short s = (short) u16(); if (enc == 1 && i > 0) s += v.s[(i - 1) * cc + c]; v.s[i * cc + c] = s; }
						if ((vc * cc * 2) % 4 != 0) { /* alignment padding is not used in M3G */ }
					}
					v.userID = tmp.userID; v.tracks = tmp.tracks;
					return v;
				}
				case 21: {
					VertexBuffer vb = new VertexBuffer(); base(vb);
					vb.defColor = rgba();
					VertexArray pos = (VertexArray) ref();
					float b0 = f(), b1 = f(), b2 = f(), sc = f();
					VertexArray nor = (VertexArray) ref(), col = (VertexArray) ref();
					vb.pos = pos; vb.pScale = sc; vb.pBias[0] = b0; vb.pBias[1] = b1; vb.pBias[2] = b2; vb.nor = nor; vb.col = col;
					int nt = i32();
					for (int i = 0; i < nt; i++) {
						VertexArray t = (VertexArray) ref(); float t0 = f(), t1 = f(), t2 = f(), ts = f();
						if (i < 8) { vb.tex[i] = t; vb.tScale[i] = ts; vb.tBias[i][0] = t0; vb.tBias[i][1] = t1; vb.tBias[i][2] = t2; }
					}
					vb.count = pos != null ? pos.n : nor != null ? nor.n : col != null ? col.n : -1;
					return vb;
				}
				case 22: {
					World w = new World(); node(w);
					int n = i32(); for (int i = 0; i < n; i++) { Node c = (Node) ref(); if (c != null) w.addChild(c); }
					w.camera = (Camera) ref(); w.background = (Background) ref();
					return w;
				}
				default: throw new IOException("unknown M3G object type " + type);
			}
		}
		AnimationTrack trackBody() throws IOException {
			Object3D tmp = new Group(); base(tmp);
			KeyframeSequence k = (KeyframeSequence) ref(); AnimationController c = (AnimationController) ref(); int prop = i32();
			AnimationTrack t = new AnimationTrack(k, prop); t.ctl = c; t.userID = tmp.userID;
			return t;
		}
		Object3D meshLike(int type) throws IOException {
			Node tmp = new Group(); node(tmp);
			VertexBuffer vb = (VertexBuffer) ref();
			int n = i32(); IndexBuffer[] ib = new IndexBuffer[n]; Appearance[] ap = new Appearance[n];
			for (int i = 0; i < n; i++) { ib[i] = (IndexBuffer) ref(); ap[i] = (Appearance) ref(); }
			Mesh m;
			if (type == 14) m = new Mesh(vb, ib, ap);
			else if (type == 15) {
				int nt = i32(); VertexBuffer[] tg = new VertexBuffer[nt]; float[] w = new float[nt];
				for (int i = 0; i < nt; i++) { tg[i] = (VertexBuffer) ref(); w[i] = f(); }
				MorphingMesh mm = new MorphingMesh(vb, tg, ib, ap); mm.setWeights(w); m = mm;
			} else {
				Group sk = (Group) ref();
				SkinnedMesh sm = new SkinnedMesh(vb, ib, ap, sk);
				int nr = i32();
				for (int i = 0; i < nr; i++) { Node bone = (Node) ref(); int first = i32(), cnt = i32(), w = i32(); sm.addTransform(bone, w, first, cnt); }
				m = sm;
			}
			m.userID = tmp.userID; m.tracks = tmp.tracks;
			m.tx = tmp.tx; m.ty = tmp.ty; m.tz = tmp.tz; m.sx = tmp.sx; m.sy = tmp.sy; m.sz = tmp.sz; m.qx = tmp.qx; m.qy = tmp.qy; m.qz = tmp.qz; m.qw = tmp.qw; m.gen.set(tmp.gen);
			m.render = tmp.render; m.pick = tmp.pick; m.alpha = tmp.alpha; m.scope = tmp.scope;
			return m;
		}
	}
}

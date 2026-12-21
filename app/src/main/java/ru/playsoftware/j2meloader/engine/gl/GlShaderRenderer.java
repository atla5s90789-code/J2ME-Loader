package ru.playsoftware.j2meloader.engine.gl;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.opengl.GLES20;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Runs a ShaderChain (RetroArch-style multi-pass preset) over the game frame and draws the result into the game's
 * screen rectangle. Supports slang (via glslang/SPIRV-Cross) and legacy GLSL shaders, LUT textures, frame history,
 * pass feedback, aliases, float framebuffers and preset / user parameters.
 */
public final class GlShaderRenderer implements GLSurfaceView.Renderer {
	private static final String TAG = "GlShader";

	public interface Host {
		Object frameLock();
		/** Latest game frame (read while holding frameLock). */
		Bitmap frame();
		RectF screenRect();
		/** Visible part of the screen rect (smaller when the picture is cropped to fill the area). */
		RectF clipRect();
		/** Picture drawn behind the game screen, or null. */
		Bitmap backdrop();
		void onShaderError(String message);
	}

	private static final int K_SRC = 0, K_ORIG = 1, K_HIST = 2, K_PASS = 3, K_FB = 4, K_USER = 5, K_OUT = 6, K_FINAL = 7;
	private static final int U_MVP = 0, U_FRAMECOUNT = 1, U_FRAMEDIR = 2, U_PARAM = 3, U_SAMPLER = 4, U_SIZE = 5;

	private static final class Tex {
		int id, w, h;
	}

	private static final class Ref {
		int kind, idx;
	}

	private static final class U {
		int loc, type, kind, unit;
		String name;
		Ref ref;
		boolean userTex;
	}

	private static final class GlPass {
		ShaderChain.Pass p;
		int prog;
		final List<U> uniforms = new ArrayList<>();
		final List<int[]> attrs = new ArrayList<>(); // {location, kind}  kind 0 pos, 1 tex, 2 color
		final Tex[] out = new Tex[2];
		final int[] fbo = new int[2];
		int cur;
		boolean feedback;
		boolean floatFb;
		int outW, outH;
	}

	private final Host host;
	private volatile ShaderChain pending;
	private volatile boolean pendingSet;
	private boolean es3;
	private boolean floatRenderable;
	private ShaderChain chain;
	private final List<GlPass> passes = new ArrayList<>();
	private final List<Tex> userTex = new ArrayList<>();
	private final Map<String, Integer> userIndex = new HashMap<>();
	private final Map<String, Integer> aliasIndex = new HashMap<>();
	private Tex[] hist = new Tex[1];
	private int histNeeded;
	private int lastGen = -1;
	private int frameW, frameH;
	private int frameCount;
	private int surfW, surfH;
	private int quadNormal, quadFlip;
	private volatile boolean failed;
	private volatile Map<String, Float> liveParams;

	public GlShaderRenderer(Host host) {
		this.host = host;
	}

	/** Replaces the active chain (may be called from any thread). */
	public void setChain(ShaderChain c) {
		pending = c;
		pendingSet = true;
		failed = false;
	}

	public void setParams(Map<String, Float> p) {
		liveParams = p;
	}

	public boolean isEs3() {
		return es3;
	}

	// ------------------------------------------------------------------------------------------
	@Override
	public void onSurfaceCreated(GL10 gl, EGLConfig config) {
		String ver = GLES20.glGetString(GLES20.GL_VERSION);
		es3 = ver != null && ver.startsWith("OpenGL ES 3");
		String ext = GLES20.glGetString(GLES20.GL_EXTENSIONS);
		floatRenderable = es3 && ext != null && (ext.contains("GL_EXT_color_buffer_float") || ext.contains("GL_EXT_color_buffer_half_float"));
		passes.clear();
		userTex.clear();
		bdProg = 0; bdTex = 0; bdBmp = null;   // the old GL context is gone
		hist = new Tex[1];
		lastGen = -1;
		chain = null;
		quadNormal = quadFlip = 0;
		makeQuads();
		// the GL context was (re)created: rebuild the chain we were given
		if (!pendingSet && lastChainRef != null) { pending = lastChainRef; pendingSet = true; }
	}

	private ShaderChain lastChainRef;

	@Override
	public void onSurfaceChanged(GL10 gl, int width, int height) {
		surfW = width;
		surfH = height;
		GLES20.glViewport(0, 0, width, height);
	}

	private void makeQuads() {
		int[] b = new int[2];
		GLES20.glGenBuffers(2, b, 0);
		quadNormal = b[0];
		quadFlip = b[1];
		float[] n = {-1, -1, 0, 0, 1, -1, 1, 0, -1, 1, 0, 1, 1, 1, 1, 1};
		float[] f = {-1, -1, 0, 1, 1, -1, 1, 1, -1, 1, 0, 0, 1, 1, 1, 0};
		upload(quadNormal, n);
		upload(quadFlip, f);
	}

	private static void upload(int buf, float[] d) {
		FloatBuffer fb = ByteBuffer.allocateDirect(d.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
		fb.put(d).position(0);
		GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buf);
		GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, d.length * 4, fb, GLES20.GL_STATIC_DRAW);
	}

	// ------------------------------------------------------------------------------------------
	@Override
	public void onDrawFrame(GL10 gl) {
		if (pendingSet) {
			ShaderChain c = pending;
			pendingSet = false;
			releaseChain();
			lastChainRef = c;
			if (c != null) {
				try {
					buildChain(c);
				} catch (Throwable t) {
					Log.e(TAG, "shader chain failed", t);
					releaseChain();
					failed = true;
					host.onShaderError(String.valueOf(t.getMessage()));
				}
			}
		}
		GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
		GLES20.glViewport(0, 0, surfW, surfH);
		GLES20.glDisable(GLES20.GL_BLEND);
		GLES20.glDisable(GLES20.GL_DEPTH_TEST);
		GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
		GLES20.glClearColor(0f, 0f, 0f, 1f);
		GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
		try { drawBackdrop(); } catch (Throwable t) { Log.e(TAG, "backdrop", t); }
		if (chain == null || passes.isEmpty() || failed) return;
		if (!uploadFrame()) return;
		try {
			renderChain();
		} catch (Throwable t) {
			Log.e(TAG, "render failed", t);
			failed = true;
			host.onShaderError(String.valueOf(t.getMessage()));
		}
	}

	private int bdTex, bdProg, bdLoc;
	private Bitmap bdBmp;
	private final FloatBuffer bdQuad = (FloatBuffer) ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().put(new float[] {-1, -1, 1, -1, -1, 1, 1, 1}).position(0);

	private void drawBackdrop() {
		Bitmap b = host.backdrop();
		if (b == null || b.isRecycled()) return;
		if (bdProg == 0) {
			int vs = GLES20.glCreateShader(GLES20.GL_VERTEX_SHADER), fs = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER);
			GLES20.glShaderSource(vs, "attribute vec2 p;varying vec2 t;void main(){t=vec2(p.x*0.5+0.5,0.5-p.y*0.5);gl_Position=vec4(p,0.0,1.0);}");
			GLES20.glShaderSource(fs, "precision mediump float;uniform sampler2D s;varying vec2 t;void main(){gl_FragColor=texture2D(s,t);}");
			GLES20.glCompileShader(vs); GLES20.glCompileShader(fs);
			bdProg = GLES20.glCreateProgram();
			GLES20.glAttachShader(bdProg, vs); GLES20.glAttachShader(bdProg, fs);
			GLES20.glBindAttribLocation(bdProg, 0, "p");
			GLES20.glLinkProgram(bdProg);
		}
		if (b != bdBmp) {
			if (bdTex == 0) { int[] id = new int[1]; GLES20.glGenTextures(1, id, 0); bdTex = id[0]; }
			GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bdTex);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
			GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
			bdBmp = b;
		}
		GLES20.glUseProgram(bdProg);
		GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
		GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bdTex);
		GLES20.glUniform1i(GLES20.glGetUniformLocation(bdProg, "s"), 0);
		GLES20.glEnableVertexAttribArray(0);
		GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, bdQuad);
		GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
		GLES20.glDisableVertexAttribArray(0);
		GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
	}

	private boolean uploadFrame() {
		synchronized (host.frameLock()) {
			Bitmap b = host.frame();
			if (b == null || b.isRecycled()) return hist[0] != null && hist[0].id != 0;
			int gen = b.getGenerationId();
			boolean sizeChanged = b.getWidth() != frameW || b.getHeight() != frameH || hist[0] == null;
			if (!sizeChanged && gen == lastGen) return true;
			if (sizeChanged) {
				for (Tex t : hist) if (t != null) deleteTex(t);
				hist = new Tex[histNeeded + 1];
				for (int i = 0; i < hist.length; i++) {
					hist[i] = newTex(b.getWidth(), b.getHeight(), false);
					GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, hist[i].id);
					GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
				}
				frameW = b.getWidth();
				frameH = b.getHeight();
			} else {
				if (hist.length > 1) {
					Tex oldest = hist[hist.length - 1];
					System.arraycopy(hist, 0, hist, 1, hist.length - 1);
					hist[0] = oldest;
				}
				GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, hist[0].id);
				GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, b);
			}
			lastGen = gen;
		}
		return true;
	}

	// ------------------------------------------------------------------------------------------
	private Tex newTex(int w, int h, boolean fl) {
		Tex t = new Tex();
		int[] id = new int[1];
		GLES20.glGenTextures(1, id, 0);
		t.id = id[0];
		t.w = w;
		t.h = h;
		GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.id);
		GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
		GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
		GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
		GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
		return t;
	}

	private static void deleteTex(Tex t) {
		if (t != null && t.id != 0) GLES20.glDeleteTextures(1, new int[] {t.id}, 0);
		if (t != null) t.id = 0;
	}

	private void releaseChain() {
		for (GlPass gp : passes) {
			if (gp.prog != 0) GLES20.glDeleteProgram(gp.prog);
			for (int i = 0; i < 2; i++) {
				deleteTex(gp.out[i]);
				if (gp.fbo[i] != 0) GLES20.glDeleteFramebuffers(1, new int[] {gp.fbo[i]}, 0);
			}
		}
		passes.clear();
		for (Tex t : userTex) deleteTex(t);
		userTex.clear();
		userIndex.clear();
		aliasIndex.clear();
		for (Tex t : hist) if (t != null) deleteTex(t);
		hist = new Tex[1];
		histNeeded = 0;
		lastGen = -1;
		frameW = frameH = 0;
		chain = null;
	}

	private void buildChain(ShaderChain c) throws Exception {
		for (int i = 0; i < c.textures.size(); i++) {
			ShaderChain.Texture t = c.textures.get(i);
			BitmapFactory.Options o = new BitmapFactory.Options();
			o.inPremultiplied = false;
			Bitmap bmp = BitmapFactory.decodeByteArray(t.data, 0, t.data.length, o);
			if (bmp == null) throw new Exception("tekstur " + t.cfg.name + " tidak bisa didekode");
			Tex tx = newTex(bmp.getWidth(), bmp.getHeight(), false);
			GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tx.id);
			GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0);
			bmp.recycle();
			if (t.cfg.mipmap) GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
			userTex.add(tx);
			userIndex.put(t.cfg.name, i);
		}
		for (int i = 0; i < c.passes.size(); i++) {
			ShaderChain.Pass p = c.passes.get(i);
			if (!p.cfg.alias.isEmpty()) aliasIndex.put(p.cfg.alias, i);
			if (p.src.name != null && !p.src.name.isEmpty() && !aliasIndex.containsKey(p.src.name)) aliasIndex.put(p.src.name, i);
		}
		chain = c;
		for (int i = 0; i < c.passes.size(); i++) {
			GlPass gp = new GlPass();
			gp.p = c.passes.get(i);
			gp.floatFb = (gp.p.cfg.floatFb || gp.p.src.floatFormat) && floatRenderable;
			passes.add(gp);
			buildProgram(gp, i);
		}
		for (GlPass gp : passes) {
			for (U u : gp.uniforms) {
				if (u.ref == null) continue;
				if (u.ref.kind == K_HIST && u.ref.idx > histNeeded) histNeeded = u.ref.idx;
				if (u.ref.kind == K_FB && u.ref.idx >= 0 && u.ref.idx < passes.size()) passes.get(u.ref.idx).feedback = true;
			}
		}
		if (histNeeded > 8) histNeeded = 8;
		lastChainRef = c;
	}

	private int compile(int type, String src, StringBuilder log) {
		int s = GLES20.glCreateShader(type);
		GLES20.glShaderSource(s, src);
		GLES20.glCompileShader(s);
		int[] ok = new int[1];
		GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
		if (ok[0] == 0) {
			log.append(GLES20.glGetShaderInfoLog(s)).append('\n');
			GLES20.glDeleteShader(s);
			return 0;
		}
		return s;
	}

	private void buildProgram(GlPass gp, int index) throws Exception {
		ShaderSource src = gp.p.src;
		StringBuilder log = new StringBuilder();
		int prog = 0;
		for (int v = 0; v < src.vertex.size(); v++) {
			if (src.needsEs3.get(v) && !es3) { log.append("butuh OpenGL ES 3.0\n"); continue; }
			int vs = compile(GLES20.GL_VERTEX_SHADER, src.vertex.get(v), log);
			if (vs == 0) continue;
			int fs = compile(GLES20.GL_FRAGMENT_SHADER, src.fragment.get(v), log);
			if (fs == 0) { GLES20.glDeleteShader(vs); continue; }
			int p = GLES20.glCreateProgram();
			GLES20.glAttachShader(p, vs);
			GLES20.glAttachShader(p, fs);
			GLES20.glBindAttribLocation(p, 0, "VertexCoord");
			GLES20.glBindAttribLocation(p, 1, "TexCoord");
			GLES20.glBindAttribLocation(p, 2, "COLOR");
			GLES20.glLinkProgram(p);
			int[] ok = new int[1];
			GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
			GLES20.glDeleteShader(vs);
			GLES20.glDeleteShader(fs);
			if (ok[0] == 0) {
				log.append(GLES20.glGetProgramInfoLog(p)).append('\n');
				GLES20.glDeleteProgram(p);
				continue;
			}
			prog = p;
			break;
		}
		if (prog == 0) {
			String l = log.toString().trim();
			if (l.length() > 600) l = l.substring(0, 600);
			throw new Exception("pass " + (index + 1) + " (" + ShaderFs.basename(gp.p.cfg.path) + "): " + l);
		}
		gp.prog = prog;
		int[] n = new int[1];
		int[] sz = new int[1], ty = new int[1];
		GLES20.glGetProgramiv(prog, GLES20.GL_ACTIVE_ATTRIBUTES, n, 0);
		for (int i = 0; i < n[0]; i++) {
			String name = GLES20.glGetActiveAttrib(prog, i, sz, 0, ty, 0);
			int loc = GLES20.glGetAttribLocation(prog, name);
			if (loc < 0) continue;
			if (name.equals("Position") || name.equals("VertexCoord")) gp.attrs.add(new int[] {loc, 0});
			else if (name.equals("COLOR")) gp.attrs.add(new int[] {loc, 2});
			else if (name.contains("TexCoord")) gp.attrs.add(new int[] {loc, 1});
		}
		GLES20.glGetProgramiv(prog, GLES20.GL_ACTIVE_UNIFORMS, n, 0);
		int unit = 0;
		for (int i = 0; i < n[0]; i++) {
			String full = GLES20.glGetActiveUniform(prog, i, sz, 0, ty, 0);
			int loc = GLES20.glGetUniformLocation(prog, full);
			if (loc < 0) continue;
			U u = classify(full, ty[0], index);
			if (u == null) continue;
			u.loc = loc;
			u.type = ty[0];
			u.name = full;
			if (u.kind == U_SAMPLER) u.unit = unit++;
			gp.uniforms.add(u);
		}
	}

	private static final Pattern P_PASSPREV = Pattern.compile("PassPrev(\\d+)(Texture|TexCoord)?");
	private static final Pattern P_PASSN = Pattern.compile("Pass(\\d+)Texture");
	private static final Pattern P_PREV = Pattern.compile("Prev(\\d*)Texture");

	private Ref samplerRef(String n, int cur) {
		Ref r = new Ref();
		Integer ui = userIndex.get(n);
		if (ui != null) { r.kind = K_USER; r.idx = ui; return r; }
		Integer ai = aliasIndex.get(n);
		if (ai != null) { r.kind = K_PASS; r.idx = ai; return r; }
		if (n.endsWith("Texture") && aliasIndex.containsKey(n.substring(0, n.length() - 7))) { r.kind = K_PASS; r.idx = aliasIndex.get(n.substring(0, n.length() - 7)); return r; }
		if (n.endsWith("Feedback") && aliasIndex.containsKey(n.substring(0, n.length() - 8))) { r.kind = K_FB; r.idx = aliasIndex.get(n.substring(0, n.length() - 8)); return r; }
		if (n.equals("Source") || n.equals("Texture") || n.equals("Input")) { r.kind = K_SRC; return r; }
		if (n.equals("Original") || n.equals("OrigTexture")) { r.kind = K_ORIG; return r; }
		Matcher m;
		if ((m = Pattern.compile("OriginalHistory(\\d+)").matcher(n)).matches()) { r.kind = K_HIST; r.idx = Integer.parseInt(m.group(1)); return r; }
		if ((m = Pattern.compile("PassOutput(\\d+)").matcher(n)).matches()) { r.kind = K_PASS; r.idx = Integer.parseInt(m.group(1)); return r; }
		if ((m = Pattern.compile("PassFeedback(\\d+)").matcher(n)).matches()) { r.kind = K_FB; r.idx = Integer.parseInt(m.group(1)); return r; }
		if ((m = P_PASSPREV.matcher(n)).matches()) { r.kind = K_PASS; r.idx = cur - Integer.parseInt(m.group(1)); if (r.idx < 0) r.kind = K_ORIG; return r; }
		if ((m = P_PASSN.matcher(n)).matches()) { r.kind = K_PASS; r.idx = Integer.parseInt(m.group(1)) - 1; return r; }
		if ((m = P_PREV.matcher(n)).matches()) { r.kind = K_HIST; r.idx = m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1)) + 1; return r; }
		return null;
	}

	private U classify(String full, int type, int cur) {
		String n = full;
		int dot = n.lastIndexOf('.');
		if (dot >= 0) n = n.substring(dot + 1);
		if (n.endsWith("[0]")) n = n.substring(0, n.length() - 3);
		U u = new U();
		if (type == 0x8B5C && (n.equals("MVP") || n.equals("MVPMatrix"))) { u.kind = U_MVP; return u; }
		if (n.equals("FrameCount")) { u.kind = U_FRAMECOUNT; return u; }
		if (n.equals("FrameDirection")) { u.kind = U_FRAMEDIR; return u; }
		if (type == 0x1406 && chain.params.containsKey(n)) { u.kind = U_PARAM; u.name = n; return u; }
		if (type == 0x8B5E) {
			Ref r = samplerRef(n, cur);
			if (r == null) return null;
			u.kind = U_SAMPLER;
			u.ref = r;
			u.userTex = r.kind == K_USER;
			return u;
		}
		if (type == 0x8B50 || type == 0x8B52) {
			Ref r = new Ref();
			if (n.equals("OutputSize")) { r.kind = K_OUT; }
			else if (n.equals("FinalViewportSize")) { r.kind = K_FINAL; }
			else {
				String base = null;
				Matcher m;
				if ((m = Pattern.compile("(PassOutput|PassFeedback|OriginalHistory)Size(\\d+)").matcher(n)).matches()) base = m.group(1) + m.group(2);
				else if (n.endsWith("TextureSize")) base = n.substring(0, n.length() - 4);
				else if (n.endsWith("InputSize")) base = n.substring(0, n.length() - 9) + "Texture";
				else if (n.endsWith("Size")) base = n.substring(0, n.length() - 4);
				if (base == null) return null;
				Ref s = samplerRef(base, cur);
				if (s == null && base.endsWith("Feedback")) s = samplerRef(base, cur);
				if (s == null) return null;
				r = s;
			}
			u.kind = U_SIZE;
			u.ref = r;
			return u;
		}
		return null;
	}

	// ------------------------------------------------------------------------------------------
	private Tex resolve(Ref r, int cur, Tex src, Tex outCur) {
		switch (r.kind) {
			case K_SRC: return src;
			case K_ORIG: return hist[0];
			case K_HIST: return hist[Math.min(r.idx, hist.length - 1)];
			case K_PASS: return r.idx >= 0 && r.idx < cur ? passes.get(r.idx).out[passes.get(r.idx).cur] : (r.idx < 0 ? hist[0] : src);
			case K_FB: {
				if (r.idx < 0 || r.idx >= passes.size()) return src;
				GlPass g = passes.get(r.idx);
				Tex t = g.out[1 - g.cur];
				return t != null ? t : g.out[g.cur];
			}
			case K_USER: return r.idx < userTex.size() ? userTex.get(r.idx) : src;
			case K_OUT: return outCur;
			default: return src;
		}
	}

	private int outSize(int type, float scale, int srcSize, int vpSize) {
		float v = type == ShaderPreset.SCALE_VIEWPORT ? vpSize * scale : type == ShaderPreset.SCALE_ABSOLUTE ? scale : srcSize * scale;
		return Math.max(1, Math.round(v));
	}

	private void ensureOut(GlPass gp, int w, int h) {
		int n = gp.feedback ? 2 : 1;
		for (int i = 0; i < n; i++) {
			Tex t = gp.out[i];
			if (t != null && t.w == w && t.h == h && gp.outW == w && gp.outH == h) continue;
			if (t != null) deleteTex(t);
			t = newTex(w, h, gp.floatFb);
			GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.id);
			if (gp.floatFb) GLES30.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, w, h, 0, GLES20.GL_RGBA, GLES30.GL_HALF_FLOAT, null);
			else GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
			gp.out[i] = t;
			if (gp.fbo[i] == 0) {
				int[] f = new int[1];
				GLES20.glGenFramebuffers(1, f, 0);
				gp.fbo[i] = f[0];
			}
			GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, gp.fbo[i]);
			GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t.id, 0);
			GLES20.glClearColor(0f, 0f, 0f, 0f);
			GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
		}
		gp.outW = w;
		gp.outH = h;
	}

	private void renderChain() {
		RectF r = host.screenRect();
		int vx = Math.round(r.left), vw = Math.max(1, Math.round(r.width()));
		int vh = Math.max(1, Math.round(r.height()));
		int vy = surfH - Math.round(r.bottom);
		Map<String, Float> live = liveParams;
		Tex src = hist[0];
		int last = passes.size() - 1;
		frameCount++;
		for (int i = 0; i <= last; i++) {
			GlPass gp = passes.get(i);
			ShaderPreset.Pass cfg = gp.p.cfg;
			int ow, oh;
			if (i == last) { ow = vw; oh = vh; }
			else {
				ow = outSize(cfg.scaleTypeX, cfg.scaleX, src.w, vw);
				oh = outSize(cfg.scaleTypeY, cfg.scaleY, src.h, vh);
				ensureOut(gp, ow, oh);
				// feedback passes render into the buffer that was not read last frame
				if (gp.feedback) gp.cur = 1 - gp.cur;
				GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, gp.fbo[gp.cur]);
				GLES20.glViewport(0, 0, ow, oh);
			}
			if (i == last) {
				GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
				GLES20.glViewport(vx, vy, vw, vh);
			}
			Tex outCur = i == last ? null : gp.out[gp.cur];
			GLES20.glUseProgram(gp.prog);
			for (U u : gp.uniforms) {
				switch (u.kind) {
					case U_MVP:
						GLES20.glUniformMatrix4fv(u.loc, 1, false, IDENT, 0);
						break;
					case U_FRAMECOUNT: {
						int fc = cfg.frameCountMod > 0 ? frameCount % cfg.frameCountMod : frameCount;
						if (u.type == 0x1405) GLES30.glUniform1ui(u.loc, fc); else GLES20.glUniform1i(u.loc, fc);
						break;
					}
					case U_FRAMEDIR:
						GLES20.glUniform1i(u.loc, 1);
						break;
					case U_PARAM: {
						Float v = live != null ? live.get(u.name) : null;
						if (v == null) v = chain.params.get(u.name);
						GLES20.glUniform1f(u.loc, v == null ? 0f : v);
						break;
					}
					case U_SAMPLER: {
						Tex t = resolve(u.ref, i, src, outCur);
						GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + u.unit);
						GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t == null ? 0 : t.id);
						boolean linear = cfg.linear, mip = cfg.mipmap && !u.userTex;
						int wrap = cfg.wrap;
						if (u.userTex && u.ref.idx < chain.textures.size()) {
							ShaderPreset.Tex tc = chain.textures.get(u.ref.idx).cfg;
							linear = tc.linear;
							mip = tc.mipmap;
							wrap = tc.wrap;
						}
						if (mip) GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
						int minF = linear ? (mip ? GLES20.GL_LINEAR_MIPMAP_LINEAR : GLES20.GL_LINEAR) : (mip ? GLES20.GL_NEAREST_MIPMAP_NEAREST : GLES20.GL_NEAREST);
						GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, minF);
						GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, linear ? GLES20.GL_LINEAR : GLES20.GL_NEAREST);
						int w = wrap == ShaderPreset.WRAP_REPEAT ? GLES20.GL_REPEAT : wrap == ShaderPreset.WRAP_MIRROR ? GLES20.GL_MIRRORED_REPEAT : GLES20.GL_CLAMP_TO_EDGE;
						if (!es3 && wrap != ShaderPreset.WRAP_EDGE) w = GLES20.GL_CLAMP_TO_EDGE; // NPOT textures
						GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, w);
						GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, w);
						GLES20.glUniform1i(u.loc, u.unit);
						break;
					}
					case U_SIZE: {
						float w, h;
						if (u.ref.kind == K_OUT) { w = ow; h = oh; }
						else if (u.ref.kind == K_FINAL) { w = vw; h = vh; }
						else {
							Tex t = resolve(u.ref, i, src, outCur);
							w = t != null ? t.w : 1;
							h = t != null ? t.h : 1;
						}
						if (u.type == 0x8B52) GLES20.glUniform4f(u.loc, w, h, 1f / w, 1f / h); else GLES20.glUniform2f(u.loc, w, h);
						break;
					}
					default:
						break;
				}
			}
			if (i == last) {
				RectF cr = host.clipRect();
				GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
				GLES20.glScissor(Math.max(0, Math.round(cr.left)), Math.max(0, surfH - Math.round(cr.bottom)), Math.max(1, Math.round(cr.width())), Math.max(1, Math.round(cr.height())));
			}
			GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, i == last ? quadFlip : quadNormal);
			for (int[] a : gp.attrs) {
				if (a[1] == 2) { GLES20.glDisableVertexAttribArray(a[0]); GLES20.glVertexAttrib4f(a[0], 1f, 1f, 1f, 1f); continue; }
				GLES20.glEnableVertexAttribArray(a[0]);
				GLES20.glVertexAttribPointer(a[0], 2, GLES20.GL_FLOAT, false, 16, a[1] == 0 ? 0 : 8);
			}
			GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
			if (i == last) GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
			for (int[] a : gp.attrs) if (a[1] != 2) GLES20.glDisableVertexAttribArray(a[0]);
			if (i != last) src = gp.out[gp.cur];
		}
		GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
		GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
	}

	private static final float[] IDENT = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
}

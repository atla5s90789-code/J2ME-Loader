package com.mascotcapsule.micro3d.v3;

import java.io.IOException;
import java.io.InputStream;

public class Figure {
	Texture[] textures;
	int textureIndex = -1;
	Model model;
	float[] sv, sn;
	int pattern;

	public Figure(byte[] b) {
		if (b == null) throw new NullPointerException();
		init(b);
	}

	public Figure(String name) throws IOException {
		if (name == null) throw new NullPointerException();
		InputStream in = Figure.class.getResourceAsStream(name);
		if (in == null) throw new IOException("Error reading resource: " + name);
		init(readAll(in));
	}

	static byte[] readAll(InputStream in) throws IOException {
		java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
		byte[] b = new byte[4096]; int n;
		while ((n = in.read(b, 0, b.length)) > 0) o.write(b, 0, n);
		try { in.close(); } catch (IOException e) {}
		return o.toByteArray();
	}

	private void init(byte[] b) {
		try { model = Model.parse(b, 0, b.length); } catch (IOException e) { throw new RuntimeException("MBAC: " + e.getMessage()); }
		sv = new float[model.ov.length];
		sn = model.on == null ? null : new float[model.on.length];
		Rast.skin0(model.ov, sv, model.on, sn, model.bcount, model.bparent, model.bmat, null);
	}

	public final void dispose() { model = null; }

	public final int getNumPattern() { return model.numPatterns; }

	public final int getNumTextures() { return textures == null ? 0 : textures.length; }

	public final Texture getTexture() { return textureIndex < 0 ? null : textures[textureIndex]; }

	public final void selectTexture(int idx) {
		if (idx < 0 || idx >= getNumTextures()) throw new IllegalArgumentException();
		textureIndex = idx;
	}

	public final void setPattern(int idx) { pattern = idx; }

	public final void setPosture(ActionTable t, int action, int frame) {
		if (t == null) throw new NullPointerException();
		if (action < 0 || action >= t.acts.length) throw new IllegalArgumentException();
		Mtra act = t.acts[action];
		if (act.dynKeys != null) {
			int f = frame < 0 ? 0 : frame >> 16;
			for (int i = act.dynKeys.length - 1; i >= 0; i--) {
				if (act.dynKeys[i] <= f) { pattern = act.dynVals[i]; break; }
			}
		}
		if (act.bones.length == 0) return;
		int fr = frame < 0 ? 0 : frame;
		for (int i = 0; i < act.bones.length; i++) act.bones[i].setFrame(fr);
		Rast.skin0(model.ov, sv, model.on, sn, model.bcount, model.bparent, model.bmat, act.mats);
	}

	public final void setTexture(Texture tex) {
		if (tex == null) throw new NullPointerException();
		if (!tex.isForModel) throw new IllegalArgumentException();
		textures = new Texture[] {tex};
		textureIndex = 0;
	}

	public final void setTexture(Texture[] t) {
		if (t == null) throw new NullPointerException();
		if (t.length == 0) throw new IllegalArgumentException();
		for (int i = 0; i < t.length; i++) {
			if (t[i] == null) throw new NullPointerException();
			if (!t[i].isForModel) throw new IllegalArgumentException();
		}
		textures = t;
		textureIndex = -1;
	}
}

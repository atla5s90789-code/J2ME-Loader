package com.mascotcapsule.micro3d.v3;

import java.io.IOException;
import java.io.InputStream;

public class ActionTable {
	Mtra[] acts;

	public ActionTable(byte[] b) {
		if (b == null) throw new NullPointerException();
		try { acts = Mtra.parse(b, 0, b.length); } catch (IOException e) { throw new RuntimeException(e.toString()); }
	}

	public ActionTable(String name) throws IOException {
		if (name == null) throw new NullPointerException();
		InputStream in = ActionTable.class.getResourceAsStream(name);
		if (in == null) throw new IOException("resource not found: " + name);
		byte[] b = Figure.readAll(in);
		acts = Mtra.parse(b, 0, b.length);
	}

	public final void dispose() { acts = null; }

	private void chk() { if (acts == null) throw new IllegalStateException("ActionTable disposed!"); }

	public final int getNumAction() { chk(); return acts.length; }
	public final int getNumActions() { chk(); return acts.length; }
	public final int getNumFrame(int idx) { return getNumFrames(idx); }
	public final int getNumFrames(int idx) {
		chk();
		if (idx < 0 || idx >= acts.length) throw new IllegalArgumentException();
		return acts[idx].keyframes << 16;
	}
}

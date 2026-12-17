package com.mascotcapsule.micro3d.v3;

final class Rast {
	static native void skin0(float[] ov, float[] sv, float[] on, float[] sn, int[] bcount, int[] bparent, float[] bmat, float[] act);
	static native void clearZ0(float[] z, int from, int n);
	static native void draw0(int[] pix, float[] zb, int[] ip, float[] fp, float[] sv, float[] sn, int[] tri, float[] uv, int[] tflag, int[] tcol, int[] tpat, Object[] texA, Object[] texO);
	static native void down0(int[] real, int rw, int rh, int[] small, int sw, int sh, int div, int x0, int y0, int x1, int y1);
	static native void up0(int[] small, int sw, int sh, int[] real, int rw, int rh, int div, int x0, int y0, int x1, int y1);
}

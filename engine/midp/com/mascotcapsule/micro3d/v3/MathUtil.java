package com.mascotcapsule.micro3d.v3;

final class MathUtil {
	static final float TO_FLOAT = 1.0f / 4096.0f;
	static int uSqrt(int p) {
		if (p == 0) return 0;
		double a;
		if (p < 0) { if (p > 0xfffd0002) return 0xffff; a = p & 0xffffffffL; } else a = p;
		return (int) Math.round(Math.sqrt(a));
	}
	static int iSin(int p) { return (int) Math.round(Math.sin(p * Math.PI / 2048) * 4096); }
	static int iCos(int p) { return iSin(p + 1024); }
}

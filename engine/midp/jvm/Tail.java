package jvm;

import javax.microedition.lcdui.Canvas;

/** Helper called by native overrides (TN2Canvas.present) after the heavy work is done natively. */
public final class Tail {
	public static void run(Canvas c) {
		c.repaint();
		c.serviceRepaints();
	}
}

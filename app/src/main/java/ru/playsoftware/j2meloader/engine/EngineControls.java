package ru.playsoftware.j2meloader.engine;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;

/** Transparent overlay: virtual keypad, action buttons and pointer mapping onto the game screen. */
public class EngineControls extends View {
	public interface Listener {
		void onKey(int type, int code);      // type 0 = down, 1 = up
		void onPointer(int type, int x, int y);   // 3 down, 4 up, 5 drag (game coordinates)
		void onAction(int action);
	}

	public static final int ACT_MENU = 1, ACT_REWIND = 2, ACT_SAVE = 3, ACT_LOAD = 4, ACT_NUMPAD = 5;

	private static final class Btn {
		final String label;
		final int key;     // J2ME key code, or 0 for actions
		final int action;
		final RectF r = new RectF();
		final boolean round;
		boolean pressed;

		Btn(String l, int k, int a, boolean round) {
			label = l;
			key = k;
			action = a;
			this.round = round;
		}
	}

	private final ArrayList<Btn> buttons = new ArrayList<>();
	private final ArrayList<Btn> numpad = new ArrayList<>();
	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final RectF screenRect = new RectF();
	private final Handler handler = new Handler(Looper.getMainLooper());
	private final android.util.SparseArray<Btn> active = new android.util.SparseArray<>();
	private final android.util.SparseIntArray pointerIds = new android.util.SparseIntArray();
	private Listener listener;
	private int gameW = 240, gameH = 320;
	private boolean showNumpad;
	private Btn rewindBtn;

	private final Runnable rewindRepeat = new Runnable() {
		@Override
		public void run() {
			if (rewindBtn != null && rewindBtn.pressed && listener != null) {
				listener.onAction(ACT_REWIND);
				handler.postDelayed(this, 220);
			}
		}
	};

	public EngineControls(Context c) {
		super(c);
		fill.setStyle(Paint.Style.FILL);
		stroke.setStyle(Paint.Style.STROKE);
		stroke.setStrokeWidth(2f);
		text.setColor(0xFFFFFFFF);
		text.setTextAlign(Paint.Align.CENTER);
		text.setTypeface(Typeface.DEFAULT_BOLD);
		buttons.add(new Btn("MENU", 0, ACT_MENU, false));
		rewindBtn = new Btn("<< REW", 0, ACT_REWIND, false);
		buttons.add(rewindBtn);
		buttons.add(new Btn("SAVE", 0, ACT_SAVE, false));
		buttons.add(new Btn("LOAD", 0, ACT_LOAD, false));
		buttons.add(new Btn("123", 0, ACT_NUMPAD, false));
		buttons.add(new Btn("^", -1, 0, true));
		buttons.add(new Btn("v", -2, 0, true));
		buttons.add(new Btn("<", -3, 0, true));
		buttons.add(new Btn(">", -4, 0, true));
		buttons.add(new Btn("OK", -5, 0, true));
		buttons.add(new Btn("L", -6, 0, false));
		buttons.add(new Btn("R", -7, 0, false));
		String[] n = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#"};
		int[] k = {49, 50, 51, 52, 53, 54, 55, 56, 57, 42, 48, 35};
		for (int i = 0; i < n.length; i++) numpad.add(new Btn(n[i], k[i], 0, false));
		setFocusable(false);
	}

	public void setListener(Listener l) {
		listener = l;
	}

	private int scaleMode = 0;

	public void setScaleMode(int m) {
		scaleMode = m;
		post(() -> layoutButtons(getWidth(), getHeight()));
	}

	public void setGameSize(int w, int h) {
		gameW = w;
		gameH = h;
		requestLayout();
		layoutButtons(getWidth(), getHeight());
	}

	public RectF getScreenRect() {
		synchronized (screenRect) {
			return new RectF(screenRect);
		}
	}

	@Override
	protected void onSizeChanged(int w, int h, int ow, int oh) {
		layoutButtons(w, h);
	}

	private Btn find(String label) {
		for (Btn b : buttons) if (b.label.equals(label)) return b;
		return null;
	}

	private void layoutButtons(int w, int h) {
		if (w <= 0 || h <= 0) return;
		boolean land = w > h;
		float aspect = (float) gameW / gameH;
		float sx, sy, sw, sh;
		if (land) {
			sh = h;
			sw = sh * aspect;
			if (sw > w * 0.6f) {
				sw = w * 0.6f;
				sh = sw / aspect;
			}
			sx = (w - sw) / 2f;
			sy = (h - sh) / 2f;
		} else {
			sw = w;
			sh = sw / aspect;
			if (sh > h * 0.62f) {
				sh = h * 0.62f;
				sw = sh * aspect;
			}
			sx = (w - sw) / 2f;
			sy = 0;
		}
		if (scaleMode == 1) {
			if (land) { sw = w * 0.6f; sh = h; sx = (w - sw) / 2f; sy = 0; }
			else { sw = w; sh = h * 0.62f; sx = 0; sy = 0; }
		}
		synchronized (screenRect) {
			screenRect.set(sx, sy, sx + sw, sy + sh);
		}
		float u = Math.min(w, h);
		// action row
		float bh = u * 0.085f, bw = u * 0.2f;
		String[] row = {"MENU", "<< REW", "SAVE", "LOAD", "123"};
		float rowY, rowX;
		if (land) {
			rowY = 4f;
			rowX = (w - bw * row.length) / 2f;
		} else {
			rowY = sh + u * 0.015f;
			rowX = (w - bw * row.length) / 2f;
		}
		for (int i = 0; i < row.length; i++) find(row[i]).r.set(rowX + i * bw + 3, rowY, rowX + (i + 1) * bw - 3, rowY + bh);
		float ctrlTop = land ? h * 0.35f : sh + bh + u * 0.04f;
		float ctrlBottom = h - u * 0.03f;
		float cy = (ctrlTop + ctrlBottom) / 2f;
		float r = Math.min(u * 0.11f, (ctrlBottom - ctrlTop) / 5.2f);
		float cx = land ? Math.max(r * 2.2f, sx / 2f) : w * 0.27f;
		find("^").r.set(cx - r, cy - 2 * r, cx + r, cy);
		find("v").r.set(cx - r, cy, cx + r, cy + 2 * r);
		find("<").r.set(cx - 2 * r, cy - r, cx, cy + r);
		find(">").r.set(cx, cy - r, cx + 2 * r, cy + r);
		float fx = land ? w - cx : w * 0.76f;
		find("OK").r.set(fx - r * 1.3f, cy - r * 1.3f, fx + r * 1.3f, cy + r * 1.3f);
		float sbw = u * 0.2f, sbh = u * 0.09f;
		float sy2 = land ? h * 0.2f : ctrlTop;
		find("L").r.set(land ? 8 : w * 0.04f, sy2, (land ? 8 : w * 0.04f) + sbw, sy2 + sbh);
		find("R").r.set(land ? w - 8 - sbw : w * 0.96f - sbw, sy2, land ? w - 8 : w * 0.96f, sy2 + sbh);
		// numpad grid
		float gx = land ? w - u * 0.8f : w * 0.12f, gw = land ? u * 0.75f : w * 0.76f;
		float gy = land ? h * 0.3f : ctrlTop + sbh + 6, gh = (land ? h * 0.65f : ctrlBottom - gy);
		float cw = gw / 3f, ch = gh / 4f;
		for (int i = 0; i < numpad.size(); i++) {
			float x = gx + (i % 3) * cw, y = gy + (i / 3) * ch;
			numpad.get(i).r.set(x + 4, y + 4, x + cw - 4, y + ch - 4);
		}
		text.setTextSize(u * 0.045f);
		invalidate();
	}

	@Override
	protected void onDraw(Canvas c) {
		for (Btn b : buttons) {
			if (showNumpad && (b.label.equals("^") || b.label.equals("v") || b.label.equals("<") || b.label.equals(">") || b.label.equals("OK")))
				continue;
			drawBtn(c, b);
		}
		if (showNumpad) for (Btn b : numpad) drawBtn(c, b);
	}

	private void drawBtn(Canvas c, Btn b) {
		fill.setColor(b.pressed ? 0xAA2F9BFF : 0x6614253F);
		stroke.setColor(b.pressed ? 0xFFBFE0FF : 0x995CB8FF);
		if (b.round) {
			float rad = Math.min(b.r.width(), b.r.height()) * 0.28f;
			c.drawRoundRect(b.r, rad, rad, fill);
			c.drawRoundRect(b.r, rad, rad, stroke);
		} else {
			c.drawRoundRect(b.r, 14, 14, fill);
			c.drawRoundRect(b.r, 14, 14, stroke);
		}
		c.drawText(b.label, b.r.centerX(), b.r.centerY() + text.getTextSize() * 0.35f, text);
	}

	private Btn hit(float x, float y) {
		if (showNumpad) for (Btn b : numpad) if (b.r.contains(x, y)) return b;
		for (Btn b : buttons) {
			if (showNumpad && (b.label.equals("^") || b.label.equals("v") || b.label.equals("<") || b.label.equals(">") || b.label.equals("OK")))
				continue;
			if (b.r.contains(x, y)) return b;
		}
		return null;
	}

	private boolean inScreen(float x, float y) {
		synchronized (screenRect) {
			return screenRect.contains(x, y);
		}
	}

	private int gx(float x) {
		synchronized (screenRect) {
			return Math.max(0, Math.min(gameW - 1, (int) ((x - screenRect.left) * gameW / screenRect.width())));
		}
	}

	private int gy(float y) {
		synchronized (screenRect) {
			return Math.max(0, Math.min(gameH - 1, (int) ((y - screenRect.top) * gameH / screenRect.height())));
		}
	}

	private void press(int pid, float x, float y) {
		Btn b = hit(x, y);
		if (b != null) {
			b.pressed = true;
			active.put(pid, b);
			if (b.key != 0 && listener != null) listener.onKey(0, b.key);
			if (b.action == ACT_REWIND) handler.post(rewindRepeat);
		} else if (inScreen(x, y)) {
			pointerIds.put(pid, 1);
			if (listener != null) listener.onPointer(3, gx(x), gy(y));
		}
		invalidate();
	}

	private void release(int pid, float x, float y) {
		Btn b = active.get(pid);
		if (b != null) {
			active.remove(pid);
			b.pressed = false;
			if (b.key != 0 && listener != null) listener.onKey(1, b.key);
			else if (b.action == ACT_NUMPAD) showNumpad = !showNumpad;
			else if (b.action != 0 && b.action != ACT_REWIND && listener != null) listener.onAction(b.action);
		} else if (pointerIds.get(pid, 0) == 1) {
			pointerIds.delete(pid);
			if (listener != null) listener.onPointer(4, gx(x), gy(y));
		}
		invalidate();
	}

	@Override
	public boolean onTouchEvent(MotionEvent e) {
		int a = e.getActionMasked();
		int idx = e.getActionIndex();
		switch (a) {
			case MotionEvent.ACTION_DOWN:
			case MotionEvent.ACTION_POINTER_DOWN:
				press(e.getPointerId(idx), e.getX(idx), e.getY(idx));
				break;
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_POINTER_UP:
				release(e.getPointerId(idx), e.getX(idx), e.getY(idx));
				break;
			case MotionEvent.ACTION_CANCEL:
				for (int i = 0; i < e.getPointerCount(); i++) release(e.getPointerId(i), e.getX(i), e.getY(i));
				break;
			case MotionEvent.ACTION_MOVE:
				for (int i = 0; i < e.getPointerCount(); i++) {
					if (pointerIds.get(e.getPointerId(i), 0) == 1 && listener != null)
						listener.onPointer(5, gx(e.getX(i)), gy(e.getY(i)));
				}
				break;
			default:
				break;
		}
		return true;
	}

	public void releaseAll() {
		for (int i = 0; i < active.size(); i++) {
			Btn b = active.valueAt(i);
			b.pressed = false;
			if (b.key != 0 && listener != null) listener.onKey(1, b.key);
		}
		active.clear();
		invalidate();
	}
}

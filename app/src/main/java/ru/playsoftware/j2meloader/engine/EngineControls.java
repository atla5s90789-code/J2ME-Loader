package ru.playsoftware.j2meloader.engine;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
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
		void onEditButton(String id);        // tap on a button while editing
		void onLayoutChanged(String layout);
		void onEditDone();
	}

	public static final int ACT_EDIT_DONE = 6;
	public static final int ACT_MENU = 1, ACT_REWIND = 2, ACT_SAVE = 3, ACT_LOAD = 4, ACT_NUMPAD = 5;

	private static final class Btn {
		final String id;
		String label;
		int key;           // J2ME key code, or 0 for actions
		final int action;
		float dx, dy, sc = 1f;
		int defKey; String defLabel;
		final RectF r = new RectF();
		final boolean round;
		boolean pressed;

		Btn(String l, int k, int a, boolean round) {
			id = l; label = l; defLabel = l; defKey = k;
			key = k;
			action = a;
			this.round = round;
		}
	}

	private final ArrayList<Btn> buttons = new ArrayList<>();
	private final ArrayList<Btn> numpad = new ArrayList<>();
	private final Paint skinFill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private boolean hasSkin;

	/** Picture (same size as this view) that the buttons are filled with; null = plain theme colours. */
	public void setButtonSkin(android.graphics.Bitmap b) {
		if (b == null) { skinFill.setShader(null); hasSkin = false; }
		else { skinFill.setShader(new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)); hasSkin = true; }
		postInvalidate();
	}

	private boolean se, keypadHidden;

	public boolean isKeypadHidden() { return keypadHidden; }

	public void setKeypadHidden(boolean hidden) {
		keypadHidden = hidden;
		post(() -> { layoutButtons(getWidth(), getHeight()); invalidate(); });
	}

	private boolean vis(Btn b) { return !keypadHidden || b.id.equals("MENU"); }
	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final RectF screenRect = new RectF();
	private final Handler handler = new Handler(Looper.getMainLooper());
	private final android.util.SparseArray<Btn> active = new android.util.SparseArray<>();
	private final android.util.SparseIntArray pointerIds = new android.util.SparseIntArray();
	private Listener listener;
	private EngineTheme theme;
	private boolean editMode;
	private final RectF editDone = new RectF(), editReset = new RectF(), editPad = new RectF();
	private Btn dragBtn; private float dragX, dragY, downX, downY; private boolean dragMoved;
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
		theme = EngineTheme.get(c);
		se = EngineTheme.id(c) == EngineTheme.SE;
		fill.setStyle(Paint.Style.FILL);
		stroke.setStyle(Paint.Style.STROKE);
		stroke.setStrokeWidth(2f);
		text.setColor(theme.btnText);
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

	public void applyTheme() {
		theme = EngineTheme.get(getContext());
		se = EngineTheme.id(getContext()) == EngineTheme.SE;
		text.setColor(theme.btnText);
		invalidate();
	}

	public void setListener(Listener l) {
		listener = l;
	}

	private int scaleP = 0, scaleL = 0;
	private final RectF clipRect = new RectF();

	public void setScaleMode(int m) { setScaleModes(m, m); }

	public void setScaleModes(int p, int l) {
		scaleP = p; scaleL = l;
		post(() -> layoutButtons(getWidth(), getHeight()));
	}

	public void setGameSize(int w, int h) {
		gameW = w;
		gameH = h;
		requestLayout();
		layoutButtons(getWidth(), getHeight());
	}

	/** Visible part of the game screen: equals the screen rect, except for "fill without squashing" where the picture is cropped. */
	public RectF getClipRect() {
		synchronized (screenRect) {
			return new RectF(clipRect);
		}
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
		for (Btn b : buttons) if (b.id.equals(label)) return b;
		return null;
	}

	private void applyCustom(Btn b, int w, int h) {
		if (b.sc != 1f) {
			float cx = b.r.centerX(), cy = b.r.centerY(), hw = b.r.width() * b.sc / 2f, hh = b.r.height() * b.sc / 2f;
			b.r.set(cx - hw, cy - hh, cx + hw, cy + hh);
		}
		b.r.offset(b.dx * w, b.dy * h);
	}

	private Btn byId(String id) {
		for (Btn b : buttons) if (b.id.equals(id)) return b;
		for (Btn b : numpad) if (b.id.equals(id)) return b;
		return null;
	}

	public static String keyTitle(int k) {
		switch (k) {
			case -1: return "^"; case -2: return "v"; case -3: return "<"; case -4: return ">"; case -5: return "OK";
			case -6: return "L"; case -7: return "R"; case 42: return "*"; case 35: return "#";
			case -8: return "C"; case -10: return "Call"; case -11: return "End"; case -20: case -26: return "OK"; case -21: return "L"; case -22: return "R";
			default: return k >= 48 && k <= 57 ? String.valueOf((char) k) : "?";
		}
	}

	/** Serialised customisation: id,dx,dy,scale,key ; ... */
	public String getLayout() {
		StringBuilder sb = new StringBuilder();
		for (int pass = 0; pass < 2; pass++)
			for (Btn b : pass == 0 ? buttons : numpad) {
				if (b.dx == 0 && b.dy == 0 && b.sc == 1f && (b.action != 0 || b.key == b.defKey)) continue;
				sb.append(b.id).append(',').append(b.dx).append(',').append(b.dy).append(',').append(b.sc).append(',').append(b.key).append(';');
			}
		return sb.toString();
	}

	public void setLayout(String s) {
		for (Btn b : buttons) { b.dx = 0; b.dy = 0; b.sc = 1f; b.key = b.defKey; b.label = b.defLabel; }
		for (Btn b : numpad) { b.dx = 0; b.dy = 0; b.sc = 1f; b.key = b.defKey; b.label = b.defLabel; }
		if (s != null && s.length() > 0) {
			for (String part : s.split(";")) {
				String[] f = part.split(",");
				if (f.length < 5) continue;
				Btn b = byId(f[0]);
				if (b == null) continue;
				try {
					b.dx = Float.parseFloat(f[1]); b.dy = Float.parseFloat(f[2]); b.sc = Float.parseFloat(f[3]);
					if (b.action == 0) { b.key = Integer.parseInt(f[4]); if (b.key != b.defKey) b.label = keyTitle(b.key); }
				} catch (NumberFormatException ignored) { }
			}
		}
		post(() -> layoutButtons(getWidth(), getHeight()));
	}

	public void setEditMode(boolean on) {
		editMode = on;
		releaseAll();
		invalidate();
	}

	public boolean isEditMode() { return editMode; }

	public void resetAll() {
		setLayout("");
		notifyLayout();
	}

	public void resetButton(String id) {
		Btn b = byId(id);
		if (b == null) return;
		b.dx = 0; b.dy = 0; b.sc = 1f; b.key = b.defKey; b.label = b.defLabel;
		layoutButtons(getWidth(), getHeight());
		notifyLayout();
	}

	public void scaleButton(String id, float f) {
		Btn b = byId(id);
		if (b == null) return;
		b.sc = Math.max(0.4f, Math.min(3f, b.sc * f));
		layoutButtons(getWidth(), getHeight());
		notifyLayout();
	}

	public void setButtonKey(String id, int key) {
		Btn b = byId(id);
		if (b == null || b.action != 0) return;
		b.key = key; b.label = key == b.defKey ? b.defLabel : keyTitle(key);
		invalidate();
		notifyLayout();
	}

	public boolean isKeyButton(String id) {
		Btn b = byId(id);
		return b != null && b.action == 0;
	}

	public void toggleNumpad() { showNumpad = !showNumpad; invalidate(); }

	private void notifyLayout() {
		if (listener != null) listener.onLayoutChanged(getLayout());
	}

	private boolean editTouch(MotionEvent e) {
		float x = e.getX(), y = e.getY();
		switch (e.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				downX = x; downY = y; dragMoved = false;
				dragBtn = null;
				if (editDone.contains(x, y) || editReset.contains(x, y) || editPad.contains(x, y)) return true;
				if (showNumpad) for (Btn b : numpad) if (b.r.contains(x, y)) dragBtn = b;
				if (dragBtn == null) for (Btn b : buttons) {
					if (showNumpad && (b.id.equals("^") || b.id.equals("v") || b.id.equals("<") || b.id.equals(">") || b.id.equals("OK"))) continue;
					if (b.r.contains(x, y)) dragBtn = b;
				}
				dragX = x; dragY = y;
				return true;
			case MotionEvent.ACTION_MOVE:
				if (dragBtn != null) {
					if (Math.abs(x - downX) + Math.abs(y - downY) > 16) dragMoved = true;
					if (dragMoved) {
						dragBtn.dx += (x - dragX) / getWidth(); dragBtn.dy += (y - dragY) / getHeight();
						dragBtn.r.offset(x - dragX, y - dragY);
					}
					dragX = x; dragY = y;
					invalidate();
				}
				return true;
			case MotionEvent.ACTION_UP:
				if (editDone.contains(x, y) && editDone.contains(downX, downY)) { if (listener != null) listener.onEditDone(); }
				else if (editReset.contains(x, y) && editReset.contains(downX, downY)) resetAll();
				else if (editPad.contains(x, y) && editPad.contains(downX, downY)) toggleNumpad();
				else if (dragBtn != null) {
					if (dragMoved) notifyLayout();
					else if (listener != null) listener.onEditButton(dragBtn.id);
				}
				dragBtn = null;
				invalidate();
				return true;
			case MotionEvent.ACTION_CANCEL:
				dragBtn = null;
				return true;
			default:
				return true;
		}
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
		int sm = land ? scaleL : scaleP;
		float ax, ay, aw, ah;   // area available for "fill" modes
		if (keypadHidden) { ax = 0; ay = 0; aw = w; ah = h; }
		else if (land) { aw = w * 0.6f; ah = h; ax = (w - aw) / 2f; ay = 0; }
		else { aw = w; ah = h * 0.62f; ax = 0; ay = 0; }
		float cl = sx, ct = sy, cr = sx + sw, cb = sy + sh;
		if (keypadHidden && sm == 0) {
			if (w / (float) h > aspect) { sh = h; sw = sh * aspect; } else { sw = w; sh = sw / aspect; }
			sx = (w - sw) / 2f; sy = (h - sh) / 2f;
			cl = sx; ct = sy; cr = sx + sw; cb = sy + sh;
		} else if (sm == 1) {
			sx = ax; sy = ay; sw = aw; sh = ah;
			cl = sx; ct = sy; cr = sx + sw; cb = sy + sh;
		} else if (sm == 2) {
			float k = Math.max(aw / gameW, ah / gameH);
			sw = gameW * k; sh = gameH * k;
			sx = ax + (aw - sw) / 2f; sy = ay + (ah - sh) / 2f;
			cl = ax; ct = ay; cr = ax + aw; cb = ay + ah;
		} else {
			cl = sx; ct = sy; cr = sx + sw; cb = sy + sh;
		}
		synchronized (screenRect) {
			screenRect.set(sx, sy, sx + sw, sy + sh);
			clipRect.set(cl, ct, cr, cb);
		}
		sx = cl; sy = ct; sw = cr - cl; sh = cb - ct;   // the buttons are laid out around what is visible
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
		for (Btn b : buttons) applyCustom(b, w, h);
		for (Btn b : numpad) applyCustom(b, w, h);
		if (keypadHidden) find("MENU").r.set(6, 6, 6 + bw * 0.8f, 6 + bh);
		editDone.set(w / 2f - u * 0.33f, h * 0.45f, w / 2f - u * 0.02f, h * 0.45f + u * 0.1f);
		editReset.set(w / 2f + u * 0.02f, h * 0.45f, w / 2f + u * 0.33f, h * 0.45f + u * 0.1f);
		editPad.set(w / 2f - u * 0.16f, h * 0.45f + u * 0.12f, w / 2f + u * 0.16f, h * 0.45f + u * 0.22f);
		text.setTextSize(u * 0.045f);
		invalidate();
	}

	@Override
	protected void onDraw(Canvas c) {
		if (editMode) {
			fill.setColor(0x33000000);
			c.drawRect(0, 0, getWidth(), getHeight(), fill);
		}
		if (se && !hasSkin && !keypadHidden && !showNumpad) drawRing(c);
		for (Btn b : buttons) {
			if (!vis(b)) continue;
			if (showNumpad && (b.id.equals("^") || b.id.equals("v") || b.id.equals("<") || b.id.equals(">") || b.id.equals("OK")))
				continue;
			drawBtn(c, b);
		}
		if (showNumpad && !keypadHidden) for (Btn b : numpad) drawBtn(c, b);
		if (editMode) {
			fill.setColor(0xDD000000);
			c.drawRoundRect(editDone, 14, 14, fill); c.drawRoundRect(editReset, 14, 14, fill); c.drawRoundRect(editPad, 14, 14, fill);
			text.setColor(0xFFFFFFFF);
			c.drawText("SELESAI", editDone.centerX(), editDone.centerY() + text.getTextSize() * 0.35f, text);
			c.drawText("RESET", editReset.centerX(), editReset.centerY() + text.getTextSize() * 0.35f, text);
			c.drawText(showNumpad ? "D-pad" : "Angka", editPad.centerX(), editPad.centerY() + text.getTextSize() * 0.35f, text);
			text.setColor(theme.btnText);
			float ts = text.getTextSize();
			text.setTextSize(ts * 0.75f);
			c.drawText("Geser tombol untuk memindah. Ketuk untuk ukuran / fungsi.", getWidth() / 2f, getHeight() * 0.45f - ts, text);
			text.setTextSize(ts);
		}
	}

	private void drawBtn(Canvas c, Btn b) {
		if (hasSkin) {   // the game's picture inside the button, with a light tint so the label stays readable
			float rad = b.round ? Math.min(b.r.width(), b.r.height()) * 0.28f : 14;
			c.drawRoundRect(b.r, rad, rad, skinFill);
			fill.setColor(b.pressed ? 0x99FFFFFF : 0x38000000);   // light dark tint; pressed buttons flash
			c.drawRoundRect(b.r, rad, rad, fill);
			stroke.setColor(b.pressed ? 0xFFFFFFFF : 0xB0FFFFFF);   // the outline keeps the button area visible on any picture
			c.drawRoundRect(b.r, rad, rad, stroke);
			c.drawText(b.label, b.r.centerX(), b.r.centerY() + text.getTextSize() * 0.35f, text);
			return;
		}
		if (se) { drawSeBtn(c, b); return; }
		fill.setColor(b.pressed ? theme.btnPress : theme.btnFill);
		stroke.setColor(b.pressed ? theme.btnText : theme.btnStroke);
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

	/** Round silver ring behind the four direction keys, same as the launcher keypad. */
	private void drawRing(Canvas c) {
		Btn up = find("^"), dn = find("v"), lf = find("<"), rt = find(">");
		float cx = (lf.r.right + rt.r.left) / 2f, cy = (up.r.bottom + dn.r.top) / 2f;
		float R = Math.max(cx - lf.r.left, cy - up.r.top);
		fill.setShader(null);
		fill.setColor(0x66000000);
		c.drawCircle(cx, cy + 3, R, fill);
		fill.setShader(new LinearGradient(0, cy - R, 0, cy + R, 0xFFE9EAEC, 0xFF9A9DA3, Shader.TileMode.CLAMP));
		fill.setColor(0xFFFFFFFF);
		c.drawCircle(cx, cy, R, fill);
		fill.setShader(null);
	}

	/** Sony Ericsson look: glossy silver keys, orange soft keys / OK, drop shadow. */
	private void drawSeBtn(Canvas c, Btn b) {
		if (b.id.equals("^") || b.id.equals("v") || b.id.equals("<") || b.id.equals(">")) {
			if (b.pressed) {
				fill.setShader(null);
				fill.setColor(0xCCFF6A00);
				c.drawRoundRect(b.r, 16, 16, fill);
			}
			fill.setShader(null);
			fill.setColor(0xFF2A2C30);
			float cx = b.r.centerX(), cy = b.r.centerY(), s2 = Math.min(b.r.width(), b.r.height()) * 0.22f;
			int dx = b.id.equals("<") ? -1 : b.id.equals(">") ? 1 : 0, dy = b.id.equals("^") ? -1 : b.id.equals("v") ? 1 : 0;
			android.graphics.Path pa = new android.graphics.Path();
			if (dx == 0) { pa.moveTo(cx, cy + dy * s2 * 1.2f); pa.lineTo(cx - s2 * 1.4f, cy - dy * s2 * 0.9f); pa.lineTo(cx + s2 * 1.4f, cy - dy * s2 * 0.9f); }
			else { pa.moveTo(cx + dx * s2 * 1.2f, cy); pa.lineTo(cx - dx * s2 * 0.9f, cy - s2 * 1.4f); pa.lineTo(cx - dx * s2 * 0.9f, cy + s2 * 1.4f); }
			pa.close();
			c.drawPath(pa, fill);
			return;
		}
		if (b.id.equals("OK")) {
			float rr = Math.min(b.r.width(), b.r.height()) / 2f;
			fill.setShader(new LinearGradient(0, b.r.top, 0, b.r.bottom, b.pressed ? 0xFFFF9A44 : 0xFFFF8A33, b.pressed ? 0xFFE05A00 : 0xFFC94700, Shader.TileMode.CLAMP));
			fill.setColor(0xFFFFFFFF);
			c.drawCircle(b.r.centerX(), b.r.centerY(), rr, fill);
			fill.setShader(null);
			fill.setColor(0x44FFFFFF);
			c.drawCircle(b.r.centerX(), b.r.centerY() - rr * 0.3f, rr * 0.55f, fill);
			int old0 = text.getColor();
			text.setColor(0xFFFFFFFF);
			c.drawText(b.label, b.r.centerX(), b.r.centerY() + text.getTextSize() * 0.35f, text);
			text.setColor(old0);
			return;
		}
		boolean orange = b.id.equals("OK") || b.id.equals("L") || b.id.equals("R") || b.id.equals("MENU");
		float rad = b.round ? Math.min(b.r.width(), b.r.height()) * 0.32f : Math.min(b.r.height() * 0.5f, 18f);
		int top, bot, txt;
		if (b.pressed) { top = 0xFFFF9A44; bot = 0xFFD24F00; txt = 0xFFFFFFFF; }
		else if (orange) { top = 0xFFFFA14D; bot = 0xFFD95A00; txt = 0xFFFFFFFF; }
		else { top = 0xFFF4F5F7; bot = 0xFFA9ACB2; txt = 0xFF26282C; }
		fill.setShader(null);
		fill.setColor(0x66000000);
		c.drawRoundRect(b.r.left, b.r.top + 3, b.r.right, b.r.bottom + 3, rad, rad, fill);
		fill.setShader(new LinearGradient(0, b.r.top, 0, b.r.bottom, top, bot, Shader.TileMode.CLAMP));
		fill.setColor(0xFFFFFFFF);
		c.drawRoundRect(b.r, rad, rad, fill);
		fill.setShader(null);
		fill.setColor(0x55FFFFFF);
		c.drawRoundRect(b.r.left + 3, b.r.top + 2, b.r.right - 3, b.r.top + b.r.height() * 0.45f, rad * 0.8f, rad * 0.8f, fill);
		stroke.setColor(b.pressed ? 0xFFFFD2A6 : 0x88FFFFFF);
		stroke.setStrokeWidth(1.5f);
		c.drawRoundRect(b.r, rad, rad, stroke);
		stroke.setStrokeWidth(2f);
		int old = text.getColor();
		text.setColor(txt);
		c.drawText(b.label, b.r.centerX(), b.r.centerY() + text.getTextSize() * 0.35f, text);
		text.setColor(old);
	}

	private Btn hit(float x, float y) {
		if (showNumpad && !keypadHidden) for (Btn b : numpad) if (b.r.contains(x, y)) return b;
		for (Btn b : buttons) {
			if (!vis(b)) continue;
			if (showNumpad && (b.id.equals("^") || b.id.equals("v") || b.id.equals("<") || b.id.equals(">") || b.id.equals("OK")))
				continue;
			if (b.r.contains(x, y)) return b;
		}
		return null;
	}

	private boolean inScreen(float x, float y) {
		synchronized (screenRect) {
			return clipRect.contains(x, y);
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
		if (editMode) return editTouch(e);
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

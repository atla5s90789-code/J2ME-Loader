package ru.playsoftware.j2meloader.log;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Small translucent log window pinned to the top-left corner of the game screen. It only covers
 * its own bounds (touches elsewhere reach the game / virtual keypad), can be resized with the
 * corner handle or the +/- buttons, and can be collapsed to a tiny "LOG" chip.
 */
public class LogOverlay extends FrameLayout {
	private final LogView logView;
	private final TextView chip;
	private final TextView handle;
	private final int minW, minH, chipW, chipH;
	private int w, h;
	private boolean minimized;

	@SuppressLint("ClickableViewAccessibility")
	public LogOverlay(Context c) {
		super(c);
		float d = c.getResources().getDisplayMetrics().density;
		minW = (int) (150 * d); minH = (int) (90 * d);
		chipW = (int) (46 * d); chipH = (int) (28 * d);
		int sw = c.getResources().getDisplayMetrics().widthPixels;
		int sh = c.getResources().getDisplayMetrics().heightPixels;
		w = Math.max(minW, sw * 38 / 100);
		h = Math.max(minH, sh * 30 / 100);

		logView = new LogView(c);
		logView.setCompact(true);
		logView.setAlpha(0.82f);
		logView.addAction("Close", () -> setVisibility(GONE));
		logView.addAction("_", this::minimize);
		logView.addAction("+", () -> resize(1.25f));
		logView.addAction("-", () -> resize(0.8f));
		addView(logView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		handle = new TextView(c);
		handle.setText("\u25E2");
		handle.setTextColor(0xFF5CB8FF);
		handle.setGravity(Gravity.CENTER);
		handle.setBackgroundColor(0x99102030);
		handle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
		int hs = (int) (30 * d);
		addView(handle, new LayoutParams(hs, hs, Gravity.BOTTOM | Gravity.END));
		handle.setOnTouchListener(new OnTouchListener() {
			float sx, sy; int ow, oh;
			@Override
			public boolean onTouch(View v, MotionEvent e) {
				switch (e.getActionMasked()) {
					case MotionEvent.ACTION_DOWN:
						sx = e.getRawX(); sy = e.getRawY(); ow = w; oh = h; return true;
					case MotionEvent.ACTION_MOVE:
						setSize(ow + (int) (e.getRawX() - sx), oh + (int) (e.getRawY() - sy));
						return true;
					default:
						return true;
				}
			}
		});

		chip = new TextView(c);
		chip.setText("LOG");
		chip.setTextColor(Color.WHITE);
		chip.setGravity(Gravity.CENTER);
		chip.setBackgroundColor(0xCC1F3C63);
		chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
		chip.setVisibility(GONE);
		chip.setOnClickListener(v -> restore());
		addView(chip, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
	}

	/** Layout params for addContentView: top-left corner. */
	public FrameLayout.LayoutParams initialParams() {
		FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.START);
		// keep the toolbar below the status bar so its buttons stay reachable
		int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
		lp.topMargin = (id > 0 ? getResources().getDimensionPixelSize(id) : 0) + (int) (4 * getResources().getDisplayMetrics().density);
		return lp;
	}

	private void setSize(int nw, int nh) {
		int maxW = getResources().getDisplayMetrics().widthPixels * 9 / 10;
		int maxH = getResources().getDisplayMetrics().heightPixels * 9 / 10;
		w = Math.max(minW, Math.min(maxW, nw));
		h = Math.max(minH, Math.min(maxH, nh));
		apply(w, h);
	}

	private void resize(float f) {
		setSize((int) (w * f), (int) (h * f));
	}

	private void apply(int pw, int ph) {
		ViewGroup.LayoutParams lp = getLayoutParams();
		if (lp == null) return;
		lp.width = pw; lp.height = ph;
		setLayoutParams(lp);
	}

	private void minimize() {
		minimized = true;
		logView.setVisibility(GONE);
		handle.setVisibility(GONE);
		chip.setVisibility(VISIBLE);
		apply(chipW, chipH);
	}

	private void restore() {
		minimized = false;
		chip.setVisibility(GONE);
		logView.setVisibility(VISIBLE);
		handle.setVisibility(VISIBLE);
		apply(w, h);
	}

	/** Toggle from the in-game menu: hide/show; showing always restores the full window. */
	public void toggle() {
		if (getVisibility() == VISIBLE && !minimized) {
			setVisibility(GONE);
		} else {
			setVisibility(VISIBLE);
			if (minimized) restore();
		}
	}
}

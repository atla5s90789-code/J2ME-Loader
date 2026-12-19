package ru.playsoftware.j2meloader.engine;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import androidx.lifecycle.ViewModelProvider;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import ru.playsoftware.j2meloader.applist.AppItem;
import ru.playsoftware.j2meloader.applist.AppListModel;

/** Game menu in the style of a Sony Ericsson Walkman phone (W800/W810): grid of icons, orange highlight, soft keys. */
public class SeLauncherActivity extends Activity {
	private SeView view;
	private final List<AppItem> items = new ArrayList<>();

	@Override
	protected void onCreate(Bundle b) {
		super.onCreate(b);
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
		view = new SeView(this);
		setContentView(view);
		AppListModel model = new ViewModelProvider((androidx.lifecycle.ViewModelStoreOwner) this).get(AppListModel.class);
		if (model.getAppRepository() != null)
			model.getAppRepository().observeApps((androidx.lifecycle.LifecycleOwner) this, list -> {
				items.clear();
				if (list != null) items.addAll(list);
				view.invalidate();
			});
	}

	@Override
	protected void onResume() {
		super.onResume();
		if (view != null) view.invalidate();
	}

	private void options(final AppItem it) {
		final boolean isNew = EngineChoice.isNew(this, it.getPathExt());
		String[] names = {"Mulai", "Ganti engine (sekarang: " + (isNew ? "baru" : "lama") + ")", "Pengaturan engine baru", "Daftar biasa (matikan UI ini)"};
		new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_LIGHT).setTitle(it.getTitle())
				.setItems(names, (d, which) -> {
					switch (which) {
						case 0: EngineChoice.launch(this, it.getTitle(), it.getPathExt()); break;
						case 1: EngineChoice.ask(this, it.getTitle(), it.getPathExt(), n -> view.invalidate()); break;
						case 2:
							EngineSettings.show(this, it.getPathExt(), it.getTitle(), true, (st, sc) -> { }, null);
							break;
						default:
							getSharedPreferences("engine_ui", MODE_PRIVATE).edit().putBoolean("se_default", false).apply();
							finish();
					}
				}).show();
	}

	/** The whole screen is drawn by hand so that it looks like the phone menu. */
	private final class SeView extends View {
		static final int ORANGE = 0xFFFF6A00, ORANGE_D = 0xFFD94F00;
		final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
		final HashMap<String, Bitmap> icons = new HashMap<>();
		final RectF r = new RectF();
		final float d;
		float scroll, downX, downY, lastY; boolean moved; long downT;
		int sel = 0;
		final Handler h = new Handler(Looper.getMainLooper());
		final Runnable lp = () -> { if (!moved && sel >= 0 && sel < items.size()) { moved = true; options(items.get(sel)); } };
		final Runnable tick = new Runnable() { @Override public void run() { invalidate(); h.postDelayed(this, 30000); } };

		SeView(Context c) {
			super(c);
			d = c.getResources().getDisplayMetrics().density;
			h.post(tick);
		}

		@Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); h.removeCallbacksAndMessages(null); }

		float topH() { return 44 * d; }
		float softH() { return 52 * d; }
		int cols() { return getWidth() > getHeight() ? 5 : 3; }
		float cell() { return getWidth() / (float) cols(); }
		float cellH() { return cell() * 1.05f; }
		float bodyTop() { return topH() + 4 * d; }
		float bodyH() { return getHeight() - softH() - bodyTop(); }
		float maxScroll() { int rows = (items.size() + cols() - 1) / cols(); return Math.max(0, rows * cellH() - bodyH()); }

		Bitmap icon(AppItem it) {
			Bitmap b = icons.get(it.getPathExt());
			if (b == null && !icons.containsKey(it.getPathExt())) {
				b = BitmapFactory.decodeFile(it.getImagePathExt());
				icons.put(it.getPathExt(), b);
			}
			return b;
		}

		@Override protected void onDraw(Canvas c) {
			int W = getWidth(), H = getHeight();
			// body: light grey like the W810 menu
			p.setShader(new LinearGradient(0, 0, 0, H, 0xFFF3F3F3, 0xFFD9DADC, Shader.TileMode.CLAMP));
			c.drawRect(0, 0, W, H, p);
			p.setShader(null);
			// grid
			float cw = cell(), ch = cellH(), bt = bodyTop();
			c.save();
			c.clipRect(0, bt, W, H - softH());
			for (int i = 0; i < items.size(); i++) {
				int col = i % cols(), row = i / cols();
				float x = col * cw, y = bt + row * ch - scroll;
				if (y + ch < bt || y > H) continue;
				AppItem it = items.get(i);
				boolean s = i == sel;
				if (s) {
					r.set(x + 4 * d, y + 3 * d, x + cw - 4 * d, y + ch - 3 * d);
					p.setShader(new LinearGradient(0, r.top, 0, r.bottom, 0xFFFF8A33, ORANGE_D, Shader.TileMode.CLAMP));
					c.drawRoundRect(r, 10 * d, 10 * d, p);
					p.setShader(null);
				}
				float isz = Math.min(cw * 0.52f, 64 * d);
				float ix = x + (cw - isz) / 2f, iy = y + ch * 0.12f;
				Bitmap bm = icon(it);
				r.set(ix, iy, ix + isz, iy + isz);
				if (bm != null) {
					p.setFilterBitmap(false);
					c.drawBitmap(bm, null, r, p);
					p.setFilterBitmap(true);
				} else {
					p.setColor(ORANGE);
					c.drawRoundRect(r, 8 * d, 8 * d, p);
					p.setColor(0xFFFFFFFF); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(isz * 0.5f); p.setTypeface(Typeface.DEFAULT_BOLD);
					String t = it.getTitle() == null || it.getTitle().isEmpty() ? "?" : it.getTitle().substring(0, 1).toUpperCase(Locale.ROOT);
					c.drawText(t, r.centerX(), r.centerY() + isz * 0.18f, p);
				}
				p.setColor(s ? 0xFFFFFFFF : 0xFF3A3A3A);
				p.setTypeface(s ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
				p.setTextAlign(Paint.Align.CENTER);
				p.setTextSize(11.5f * d);
				String name = it.getTitle() != null ? it.getTitle() : "";
				float maxW = cw - 12 * d;
				while (name.length() > 3 && p.measureText(name) > maxW) name = name.substring(0, name.length() - 2);
				if (name.length() < (it.getTitle() == null ? 0 : it.getTitle().length())) name += "…";
				c.drawText(name, x + cw / 2f, iy + isz + 16 * d, p);
			}
			c.restore();
			// title bar
			p.setShader(new LinearGradient(0, 0, 0, topH(), 0xFFFFFFFF, 0xFFE3E4E6, Shader.TileMode.CLAMP));
			c.drawRect(0, 0, W, topH(), p);
			p.setShader(null);
			p.setColor(ORANGE);
			c.drawRect(0, topH(), W, topH() + 3 * d, p);
			p.setColor(0xFF2B2B2B); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.LEFT); p.setTextSize(16 * d);
			c.drawText("Permainan", 14 * d, topH() * 0.66f, p);
			p.setTypeface(Typeface.DEFAULT); p.setTextAlign(Paint.Align.RIGHT); p.setTextSize(13 * d); p.setColor(0xFF555555);
			String clock = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
			c.drawText(clock, W - 12 * d, topH() * 0.64f, p);
			// signal bars and battery (decor)
			float bx = W - 12 * d - p.measureText(clock) - 46 * d;
			p.setColor(0xFF666666);
			for (int i = 0; i < 4; i++) c.drawRect(bx + i * 5 * d, topH() * 0.7f - (i + 1) * 3 * d, bx + i * 5 * d + 3 * d, topH() * 0.7f, p);
			int pct = 100;
			try { BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE); pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); } catch (Throwable ignored) { }
			float bx2 = bx + 24 * d;
			p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * d);
			c.drawRect(bx2, topH() * 0.36f, bx2 + 16 * d, topH() * 0.7f, p);
			p.setStyle(Paint.Style.FILL);
			p.setColor(pct > 20 ? 0xFF3DAA3D : 0xFFD93B1F);
			c.drawRect(bx2 + 1.5f * d, topH() * 0.36f + 1.5f * d, bx2 + 1.5f * d + 13 * d * Math.max(5, pct) / 100f, topH() * 0.7f - 1.5f * d, p);
			// soft key bar
			float sy = H - softH();
			p.setShader(new LinearGradient(0, sy, 0, H, 0xFF4A4A4A, 0xFF111111, Shader.TileMode.CLAMP));
			c.drawRect(0, sy, W, H, p);
			p.setShader(null);
			p.setColor(ORANGE);
			c.drawRect(0, sy, W, sy + 2 * d, p);
			p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(15 * d); p.setColor(0xFFFFFFFF);
			p.setTextAlign(Paint.Align.LEFT); c.drawText("Opsi", 16 * d, sy + softH() * 0.62f, p);
			p.setTextAlign(Paint.Align.CENTER); p.setColor(ORANGE); c.drawText(items.isEmpty() ? "" : "Mulai", W / 2f, sy + softH() * 0.62f, p);
			p.setTextAlign(Paint.Align.RIGHT); p.setColor(0xFFFFFFFF); c.drawText("Kembali", W - 16 * d, sy + softH() * 0.62f, p);
			if (items.isEmpty()) {
				p.setColor(0xFF666666); p.setTypeface(Typeface.DEFAULT); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(14 * d);
				c.drawText("Belum ada game. Instal dari daftar biasa.", W / 2f, H / 2f, p);
			}
		}

		int hit(float x, float y) {
			if (y < bodyTop() || y > getHeight() - softH()) return -1;
			int col = (int) (x / cell()), row = (int) ((y - bodyTop() + scroll) / cellH());
			int i = row * cols() + col;
			return col >= 0 && col < cols() && i >= 0 && i < items.size() ? i : -1;
		}

		@Override public boolean onTouchEvent(MotionEvent e) {
			switch (e.getActionMasked()) {
				case MotionEvent.ACTION_DOWN:
					downX = e.getX(); downY = e.getY(); lastY = downY; moved = false; downT = e.getEventTime();
					int hi = hit(downX, downY);
					wasSel = hi >= 0 && hi == sel;
					if (hi >= 0) { sel = hi; invalidate(); h.postDelayed(lp, ViewConfiguration.getLongPressTimeout()); }
					return true;
				case MotionEvent.ACTION_MOVE:
					if (Math.abs(e.getY() - downY) > 10 * d) {
						if (!moved) h.removeCallbacks(lp);
						moved = true;
						scroll = Math.max(0, Math.min(maxScroll(), scroll - (e.getY() - lastY)));
						invalidate();
					}
					lastY = e.getY();
					return true;
				case MotionEvent.ACTION_UP:
					h.removeCallbacks(lp);
					if (moved) return true;
					float y = e.getY();
					if (y > getHeight() - softH()) {
						float x = e.getX();
						if (x < getWidth() / 3f) { if (sel >= 0 && sel < items.size()) options(items.get(sel)); }
						else if (x > getWidth() * 2f / 3f) finishAffinity();
						else if (sel >= 0 && sel < items.size()) EngineChoice.launch(SeLauncherActivity.this, items.get(sel).getTitle(), items.get(sel).getPathExt());
						return true;
					}
					int i = hit(e.getX(), y);
					if (i >= 0) {
						if (i == sel && wasSel && !moved) EngineChoice.launch(SeLauncherActivity.this, items.get(i).getTitle(), items.get(i).getPathExt());
						sel = i; invalidate();
					}
					return true;
			}
			return super.onTouchEvent(e);
		}

		boolean wasSel = true;
	}
}

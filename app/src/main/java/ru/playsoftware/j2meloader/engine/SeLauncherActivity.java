package ru.playsoftware.j2meloader.engine;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import ru.playsoftware.j2meloader.applist.AppItem;
import ru.playsoftware.j2meloader.applist.AppListModel;

/**
 * Home screen of the NEW engine, styled like a Sony Ericsson Walkman phone: a screen with a game grid
 * and a keypad below it. Works with touch, with the on-screen keypad and with hardware keys.
 * Only games that run on the new engine are listed here; games set to the old engine stay in the normal list.
 */
public class SeLauncherActivity extends AppCompatActivity {
	private SeView view;
	static final String[] WALL_NAMES = {"Putih - oranye (bawaan)", "Biru langit", "Hijau", "Ungu", "Gelap"};
	// top, bottom, glow
	static final int[][] WALL = {
			{0xFFFFFFFF, 0xFFE2E4E8, 0x55FF6A00},
			{0xFFF4F9FF, 0xFFBBD7F3, 0x553F7FC4},
			{0xFFF3FBF6, 0xFFBFE3CC, 0x553FA06E},
			{0xFFF8F4FF, 0xFFD6C8F0, 0x557C58C8},
			{0xFF3A3D45, 0xFF0F1013, 0x66FF6A00}};
	private int wallId;
	private android.graphics.Bitmap wallBmp;
	private final androidx.activity.result.ActivityResultLauncher<String> wallPicker = registerForActivityResult(
			new androidx.activity.result.contract.ActivityResultContracts.GetContent(), this::onWallPicked);

	private java.io.File wallFile() { return new java.io.File(getFilesDir(), "se_wallpaper.img"); }

	private void loadWall() {
		android.content.SharedPreferences sp = getSharedPreferences("engine_ui", MODE_PRIVATE);
		wallId = sp.getInt("se_wall", 0);
		wallBmp = null;
		if (wallId == -1 && wallFile().exists()) {
			try { wallBmp = BitmapFactory.decodeFile(wallFile().getAbsolutePath()); } catch (Throwable ignored) { }
			if (wallBmp == null) wallId = 0;
		}
		if (wallId < -1 || wallId >= WALL.length) wallId = 0;
	}

	private void onWallPicked(android.net.Uri uri) {
		if (uri == null) return;
		try {
			android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
			o.inJustDecodeBounds = true;
			try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
			int ss = 1;
			while (o.outWidth / ss > 1400 || o.outHeight / ss > 1400) ss *= 2;
			o.inJustDecodeBounds = false; o.inSampleSize = ss;
			Bitmap b;
			try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o); }
			if (b == null) throw new java.io.IOException("gambar tidak terbaca");
			try (java.io.FileOutputStream out = new java.io.FileOutputStream(wallFile())) { b.compress(Bitmap.CompressFormat.JPEG, 92, out); }
			getSharedPreferences("engine_ui", MODE_PRIVATE).edit().putInt("se_wall", -1).apply();
			loadWall();
			view.invalidate();
		} catch (Exception e) {
			android.widget.Toast.makeText(this, "Gagal memasang wallpaper: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
		}
	}

	// ---- grid density and custom game icons ---------------------------------------------------
	private AppItem iconTarget;
	private final androidx.activity.result.ActivityResultLauncher<String> iconPicker = registerForActivityResult(
			new androidx.activity.result.contract.ActivityResultContracts.GetContent(), this::onIconPicked);

	private File customIcon(AppItem it) { return new File(getFilesDir(), "se_icon_" + Integer.toHexString(String.valueOf(it.getPathExt()).hashCode()) + ".png"); }

	private void onIconPicked(android.net.Uri uri) {
		final AppItem it = iconTarget;
		if (uri == null || it == null) return;
		try {
			BitmapFactory.Options o = new BitmapFactory.Options();
			o.inJustDecodeBounds = true;
			try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
			int ss = 1;
			while (o.outWidth / ss > 512 || o.outHeight / ss > 512) ss *= 2;
			o.inJustDecodeBounds = false; o.inSampleSize = ss;
			Bitmap b;
			try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o); }
			if (b == null) throw new java.io.IOException("gambar tidak terbaca");
			float k = 128f / Math.max(b.getWidth(), b.getHeight());
			if (k < 1f) b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
			try (java.io.FileOutputStream out = new java.io.FileOutputStream(customIcon(it))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
			String gp = it.getImagePathExt();   // the normal list uses the game's own icon file, so it follows the change too
			if (gp != null) {
				File g = new File(gp), orig = new File(gp + ".orig");
				if (g.exists() && !orig.exists()) copyFile(g, orig);
				try (java.io.FileOutputStream out = new java.io.FileOutputStream(g)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
			}
			view.dropIcon(it);
			android.widget.Toast.makeText(this, "Ikon diganti", android.widget.Toast.LENGTH_SHORT).show();
		} catch (Exception e) {
			android.widget.Toast.makeText(this, "Gagal mengganti ikon: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
		}
	}

	private void resetIcon(AppItem it) {
		//noinspection ResultOfMethodCallIgnored
		customIcon(it).delete();
		String gp = it.getImagePathExt();
		if (gp != null) {
			File g = new File(gp), orig = new File(gp + ".orig");
			if (orig.exists()) { try { copyFile(orig, g); } catch (java.io.IOException ignored) { } }
		}
		view.dropIcon(it);
		android.widget.Toast.makeText(this, "Ikon asli dikembalikan", android.widget.Toast.LENGTH_SHORT).show();
	}

	private static void copyFile(File a, File b) throws java.io.IOException {
		try (java.io.InputStream in = new java.io.FileInputStream(a); java.io.OutputStream out = new java.io.FileOutputStream(b)) {
			byte[] buf = new byte[8192];
			int n;
			while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
		}
	}

	private void pickGrid() {
		String[] names = {"Otomatis", "2 kolom (ikon besar)", "3 kolom", "4 kolom", "5 kolom", "6 kolom", "7 kolom", "8 kolom (banyak ikon)"};
		new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_LIGHT).setTitle("Tampilan grid")
				.setItems(names, (dd, which) -> setCols(which == 0 ? 0 : which + 1)).show();
	}

	void setCols(int c) {
		getSharedPreferences("engine_ui", MODE_PRIVATE).edit().putInt("se_cols", c).apply();
		view.clampSel();
		view.reveal();
		view.invalidate();
	}

	int cols() { return getSharedPreferences("engine_ui", MODE_PRIVATE).getInt("se_cols", 0); }

	private void pickWall() {
		String[] names = new String[WALL_NAMES.length + 1];
		System.arraycopy(WALL_NAMES, 0, names, 0, WALL_NAMES.length);
		names[WALL_NAMES.length] = "Gambar dari galeri HP...";
		new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_LIGHT).setTitle("Wallpaper layar")
				.setItems(names, (dd, which) -> {
					if (which == WALL_NAMES.length) { wallPicker.launch("image/*"); return; }
					getSharedPreferences("engine_ui", MODE_PRIVATE).edit().putInt("se_wall", which).apply();
					loadWall();
					view.invalidate();
				}).show();
	}
	private final androidx.activity.result.ActivityResultLauncher<String> pickLauncher = registerForActivityResult(
			ru.playsoftware.j2meloader.util.FileUtils.getFilePicker(), this::onPicked);

	private void onPicked(List<android.net.Uri> uris) {
		if (uris == null || uris.isEmpty()) return;
		android.content.SharedPreferences sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
		sp.edit().putString(ru.playsoftware.j2meloader.util.Constants.PREF_LAST_PATH, uris.get(0).getPath()).apply();
		if (uris.size() == 1)
			ru.woesss.j2me.installer.InstallerDialog.newInstance(uris.get(0)).show(getSupportFragmentManager(), "installer");
		else
			ru.woesss.j2me.installer.BatchInstallerDialog.newInstance(uris).show(getSupportFragmentManager(), "installer");
	}

	/** Opens the file picker to install a .jar / .jad game; it is installed for the new engine by default. */
	void installGame() {
		android.content.SharedPreferences sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
		String path = sp.getString(ru.playsoftware.j2meloader.util.Constants.PREF_LAST_PATH, null);
		if (path == null) {
			java.io.File dir = android.os.Environment.getExternalStorageDirectory();
			if (dir.canRead()) path = dir.getAbsolutePath();
		}
		try {
			pickLauncher.launch(path);
		} catch (android.content.ActivityNotFoundException e) {
			android.widget.Toast.makeText(this, "Tidak ada aplikasi pemilih file", android.widget.Toast.LENGTH_SHORT).show();
		}
	}
	private ru.playsoftware.j2meloader.appsdb.AppRepository repo;
	private final List<AppItem> all = new ArrayList<>();
	private final List<AppItem> items = new ArrayList<>();

	@Override
	protected void onCreate(Bundle b) {
		super.onCreate(b);
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
		loadWall();
		view = new SeView(this);
		setContentView(view);
		view.setFocusable(true);
		AppListModel model = new ViewModelProvider(this).get(AppListModel.class);
		repo = model.getAppRepository();
		if (repo != null)
			repo.observeApps(this, list -> {
				all.clear();
				if (list != null) all.addAll(list);
				refilter();
			});
	}

	private void refilter() {
		items.clear();
		for (AppItem a : all) if (EngineChoice.isNew(this, a.getPathExt())) items.add(a);
		if (view != null) { view.clampSel(); view.invalidate(); }
	}

	@Override
	protected void onResume() {
		super.onResume();
		refilter();
	}

	private void launch(int i) {
		if (i >= 0 && i < items.size()) EngineChoice.launch(this, items.get(i).getTitle(), items.get(i).getPathExt());
	}

	private void options(final int i) {
		final boolean has = i >= 0 && i < items.size();
		final AppItem it = has ? items.get(i) : null;
		String[] names = {"Mulai", "Ganti engine (baru / lama)", "Pengaturan engine baru", "Hapus game", "Daftar game engine lama", "Instal game (.jar / .jad)", "Ganti wallpaper", "Tampilan grid (jumlah ikon)", "Ganti ikon game...", "Kembalikan ikon asli"};
		new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_LIGHT).setTitle(has ? it.getTitle() : "Opsi")
				.setItems(names, (d, which) -> {
					switch (which) {
						case 0: launch(i); break;
						case 1:
							if (has) EngineChoice.ask(this, it.getTitle(), it.getPathExt(), n -> refilter());
							break;
						case 2:
							if (has) EngineSettings.show(this, it.getPathExt(), it.getTitle(), true, (st, sc) -> { }, null);
							break;
						case 3:
							if (has) confirmDelete(it);
							break;
						case 4:
							getSharedPreferences("engine_ui", MODE_PRIVATE).edit().putBoolean("se_default", false).apply();
							finish();
							break;
						case 5:
							installGame();
							break;
						case 7:
							pickGrid();
							break;
						case 8:
							if (has) { iconTarget = it; iconPicker.launch("image/*"); }
							break;
						case 9:
							if (has) resetIcon(it);
							break;
						case 6:
							pickWall();
							break;
						default:
							getSharedPreferences("engine_ui", MODE_PRIVATE).edit().putBoolean("se_default", false).apply();
							finish();
					}
				}).show();
	}

	private void confirmDelete(final AppItem it) {
		new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_LIGHT)
				.setTitle("Hapus game")
				.setMessage("Hapus \"" + it.getTitle() + "\" beserta datanya?")
				.setPositiveButton("Hapus", (d, w) -> {
					ru.playsoftware.j2meloader.util.AppUtils.deleteApp(it);
					if (repo != null) repo.delete(it);
					all.remove(it);
					refilter();
				})
				.setNegativeButton("Batal", null)
				.show();
	}

	@Override
	public boolean onKeyDown(int k, KeyEvent e) {
		if (view.key(k)) return true;
		return super.onKeyDown(k, e);
	}

	@Override
	public void onBackPressed() {
		finishAffinity();
	}

	private static final int K_UP = 1, K_DOWN = 2, K_LEFT = 3, K_RIGHT = 4, K_OK = 5, K_SL = 6, K_SR = 7, K_CALL = 8, K_END = 9,
			K_C = 10, K_STAR = 11, K_POUND = 12, K_NUM = 20;   // K_NUM + d = digit d

	private final class SeView extends View {
		static final int ORANGE = 0xFFFF6A00, ORANGE_L = 0xFFFFA14D, ORANGE_D = 0xFFC94700;
		final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
		final HashMap<String, Bitmap> icons = new HashMap<>();
		final RectF r = new RectF(), screen = new RectF(), pad = new RectF(), tmp = new RectF();
		final float d;
		float scroll, downX, downY, lastY;
		boolean moved, wasSel;
		int sel = 0, pressed = 0;
		final RectF[] keyR = new RectF[K_NUM + 10];
		final Handler h = new Handler(Looper.getMainLooper());
		final Runnable lp = () -> { if (!moved) { moved = true; options(sel); } };
		final Runnable unpress = () -> { pressed = 0; invalidate(); };
		final Runnable tick = new Runnable() { @Override public void run() { invalidate(); h.postDelayed(this, 30000); } };

		SeView(Context c) {
			super(c);
			d = c.getResources().getDisplayMetrics().density;
			for (int i = 0; i < keyR.length; i++) keyR[i] = new RectF();
			h.post(tick);
		}

		@Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); h.removeCallbacksAndMessages(null); }

		boolean land() { return getWidth() > getHeight(); }
		int cols() { int c = SeLauncherActivity.this.cols(); return c >= 2 && c <= 8 ? c : (land() ? 4 : 3); }
		final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(SeLauncherActivity.this, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
			float f = 1f;
			@Override public boolean onScaleBegin(android.view.ScaleGestureDetector d) { f = 1f; return true; }
			@Override public boolean onScale(android.view.ScaleGestureDetector d) { f *= d.getScaleFactor(); return true; }
			@Override public void onScaleEnd(android.view.ScaleGestureDetector d) {
				int c = cols();
				if (f > 1.2f && c > 2) setCols(c - 1); else if (f < 0.83f && c < 8) setCols(c + 1);
			}
		});
		void dropIcon(AppItem it) { icons.remove(it.getPathExt()); invalidate(); }
		float barTop() { return 40 * d; }
		float barBot() { return 44 * d; }
		float gridTop() { return screen.top + barTop(); }
		float gridH() { return screen.height() - barTop() - barBot(); }
		float cell() { return screen.width() / cols(); }
		float cellH() { return cell() * 1.08f; }
		int rows() { return (items.size() + cols() - 1) / cols(); }
		float maxScroll() { return Math.max(0, rows() * cellH() - gridH()); }

		void clampSel() { if (sel >= items.size()) sel = Math.max(0, items.size() - 1); scroll = Math.max(0, Math.min(maxScroll(), scroll)); }

		void reveal() {
			if (items.isEmpty() || getWidth() == 0) return;
			float top = (sel / cols()) * cellH(), bot = top + cellH();
			if (top < scroll) scroll = top;
			if (bot > scroll + gridH()) scroll = bot - gridH();
			scroll = Math.max(0, Math.min(maxScroll(), scroll));
		}

		@Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
			float m = 12 * d;
			if (w > hh) {
				screen.set(m, m, w * 0.58f, hh - m);
				pad.set(w * 0.58f + m, m, w - m, hh - m);
			} else {
				float ph = Math.min(hh * 0.45f, w * 1.15f);
				pad.set(m, hh - ph - m, w - m, hh - m);
				screen.set(m, m * 1.5f, w - m, hh - ph - m * 2);
			}
			layoutKeys();
			reveal();
		}

		void layoutKeys() {
			float x0 = pad.left + 6 * d, y0 = pad.top + 6 * d, w = pad.width() - 12 * d, ht = pad.height() - 12 * d;
			float topH = ht * 0.40f, midH = ht * 0.12f, numH = ht - topH - midH, g = 5 * d;
			float dr = Math.min(topH * 0.5f, w * 0.20f);   // d-pad radius
			float cx = x0 + w / 2f, cy = y0 + topH / 2f;
			keyR[0].set(cx - dr, cy - dr, cx + dr, cy + dr);   // whole d-pad area (index 0 unused as a key)
			float ar = dr * 0.42f;
			keyR[K_OK].set(cx - ar, cy - ar, cx + ar, cy + ar);
			keyR[K_UP].set(cx - dr * 0.45f, cy - dr, cx + dr * 0.45f, cy - ar);
			keyR[K_DOWN].set(cx - dr * 0.45f, cy + ar, cx + dr * 0.45f, cy + dr);
			keyR[K_LEFT].set(cx - dr, cy - dr * 0.45f, cx - ar, cy + dr * 0.45f);
			keyR[K_RIGHT].set(cx + ar, cy - dr * 0.45f, cx + dr, cy + dr * 0.45f);
			float sw = (w / 2f - dr - g * 2), sh = Math.min(topH * 0.32f, 40 * d);
			keyR[K_SL].set(x0, cy - sh - g, x0 + sw, cy - g * 0.3f);
			keyR[K_SR].set(x0 + w - sw, cy - sh - g, x0 + w, cy - g * 0.3f);
			keyR[K_CALL].set(x0, cy + g * 0.3f, x0 + sw, cy + sh + g);
			keyR[K_END].set(x0 + w - sw, cy + g * 0.3f, x0 + w, cy + sh + g);
			// middle row: C key
			keyR[K_C].set(cx - w * 0.17f, y0 + topH + g * 0.3f, cx + w * 0.17f, y0 + topH + midH - g * 0.3f);
			String ord = "123456789*0#";
			float kw = w / 3f, kh = numH / 4f;
			for (int i = 0; i < 12; i++) {
				char ch = ord.charAt(i);
				int id = ch == '*' ? K_STAR : ch == '#' ? K_POUND : K_NUM + (ch - '0');
				float kx = x0 + (i % 3) * kw, ky = y0 + topH + midH + (i / 3) * kh;
				keyR[id].set(kx + g, ky + g * 0.5f, kx + kw - g, ky + kh - g * 0.5f);
			}
		}

		Bitmap icon(AppItem it) {
			Bitmap b = icons.get(it.getPathExt());
			if (b == null && !icons.containsKey(it.getPathExt())) {
				File ci = customIcon(it);
				b = ci.exists() ? BitmapFactory.decodeFile(ci.getAbsolutePath()) : BitmapFactory.decodeFile(it.getImagePathExt());
				icons.put(it.getPathExt(), b);
			}
			return b;
		}

		void grad(Canvas c, RectF rc, float rad, int top, int bot) {
			p.setColor(0xFFFFFFFF);
			p.setShader(new LinearGradient(0, rc.top, 0, rc.bottom, top, bot, Shader.TileMode.CLAMP));
			c.drawRoundRect(rc, rad, rad, p);
			p.setShader(null);
		}

		@Override protected void onDraw(Canvas c) {
			int W = getWidth(), H = getHeight();
			// phone body: dark brushed metal
			p.setShader(new LinearGradient(0, 0, W, H, 0xFF2A2B2E, 0xFF0C0C0E, Shader.TileMode.CLAMP));
			c.drawRect(0, 0, W, H, p);
			p.setShader(null);
			drawScreen(c);
			drawPad(c);
		}

		void drawScreen(Canvas c) {
			float bz = 5 * d;
			tmp.set(screen.left - bz, screen.top - bz, screen.right + bz, screen.bottom + bz);
			grad(c, tmp, 18 * d, 0xFFB9BBC0, 0xFF55575C);   // chrome bezel
			c.save();
			r.set(screen);
			android.graphics.Path clip = new android.graphics.Path();
			clip.addRoundRect(r, 13 * d, 13 * d, android.graphics.Path.Direction.CW);
			c.clipPath(clip);
			// wallpaper
			boolean photo = wallId == -1 && wallBmp != null;
			if (photo) {
				float sc = Math.max(screen.width() / wallBmp.getWidth(), screen.height() / wallBmp.getHeight());
				float bw = wallBmp.getWidth() * sc, bh = wallBmp.getHeight() * sc;
				r.set(screen.centerX() - bw / 2f, screen.centerY() - bh / 2f, screen.centerX() + bw / 2f, screen.centerY() + bh / 2f);
				p.setColor(0xFFFFFFFF);
				c.drawBitmap(wallBmp, null, r, p);
				p.setColor(0x66FFFFFF);   // scrim so the icon names stay readable
				c.drawRect(screen, p);
			} else {
				int[] w = WALL[Math.max(0, wallId)];
				p.setShader(new LinearGradient(0, screen.top, 0, screen.bottom, w[0], w[1], Shader.TileMode.CLAMP));
				c.drawRect(screen, p);
				p.setShader(new RadialGradient(screen.right, screen.bottom, screen.width() * 0.9f, w[2], w[2] & 0x00FFFFFF, Shader.TileMode.CLAMP));
				c.drawRect(screen, p);
				p.setShader(new RadialGradient(screen.left, screen.top + barTop(), screen.width() * 0.7f, (w[2] & 0x00FFFFFF) | 0x33000000, w[2] & 0x00FFFFFF, Shader.TileMode.CLAMP));
				c.drawRect(screen, p);
				p.setShader(null);
			}
			// grid
			float cw = cell(), ch = cellH(), gt = gridTop();
			c.save();
			c.clipRect(screen.left, gt, screen.right, screen.bottom - barBot());
			for (int i = 0; i < items.size(); i++) {
				int col = i % cols(), row = i / cols();
				float x = screen.left + col * cw, y = gt + row * ch - scroll;
				if (y + ch < gt || y > screen.bottom) continue;
				AppItem it = items.get(i);
				boolean s = i == sel;
				if (s) {
					r.set(x + 3 * d, y + 2 * d, x + cw - 3 * d, y + ch - 2 * d);
					p.setColor(0x33FF6A00);
					tmp.set(r.left - 3 * d, r.top - 3 * d, r.right + 3 * d, r.bottom + 3 * d);
					c.drawRoundRect(tmp, 14 * d, 14 * d, p);
					grad(c, r, 12 * d, ORANGE_L, ORANGE_D);
					p.setColor(0x44FFFFFF);
					tmp.set(r.left + 2 * d, r.top + 2 * d, r.right - 2 * d, r.top + r.height() * 0.42f);
					c.drawRoundRect(tmp, 10 * d, 10 * d, p);
				}
				float isz = Math.min(cw * 0.5f, 72 * d);
				float ix = x + (cw - isz) / 2f, iy = y + ch * 0.12f;
				r.set(ix, iy, ix + isz, iy + isz);
				p.setColor(0x33000000);
				tmp.set(r.left + 1.5f * d, r.top + 2.5f * d, r.right + 1.5f * d, r.bottom + 2.5f * d);
				c.drawRoundRect(tmp, 8 * d, 8 * d, p);
				Bitmap bm = icon(it);
				if (bm != null) {
					c.save();
					android.graphics.Path cp = new android.graphics.Path();
					cp.addRoundRect(r, 8 * d, 8 * d, android.graphics.Path.Direction.CW);
					c.clipPath(cp);
					p.setColor(0xFFFFFFFF);
					p.setFilterBitmap(false);
					c.drawBitmap(bm, null, r, p);
					p.setFilterBitmap(true);
					c.restore();
				} else {
					grad(c, r, 8 * d, ORANGE_L, ORANGE);
					p.setColor(0xFFFFFFFF); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(isz * 0.5f); p.setTypeface(Typeface.DEFAULT_BOLD);
					String t = it.getTitle() == null || it.getTitle().isEmpty() ? "?" : it.getTitle().substring(0, 1).toUpperCase(Locale.ROOT);
					c.drawText(t, r.centerX(), r.centerY() + isz * 0.18f, p);
				}
				p.setColor(s ? 0xFFFFFFFF : (wallId == 4 ? 0xFFF1F2F4 : 0xFF33363B));
				p.setTypeface(s ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
				p.setTextAlign(Paint.Align.CENTER);
				p.setTextSize(Math.min(11.5f * d, cw * 0.17f));
				String full = it.getTitle() != null ? it.getTitle() : "", name = full;
				float maxW = cw - 12 * d;
				while (name.length() > 3 && p.measureText(name) > maxW) name = name.substring(0, name.length() - 2);
				if (name.length() < full.length()) name += "…";
				c.drawText(name, x + cw / 2f, iy + isz + 17 * d, p);
			}
			c.restore();
			if (items.isEmpty()) {
				p.setColor(wallId == 4 ? 0xFFE0E2E6 : 0xFF555A60); p.setTypeface(Typeface.DEFAULT); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(13 * d);
				c.drawText("Belum ada game untuk engine baru.", screen.centerX(), screen.centerY() - 8 * d, p);
				c.drawText("Tekan tombol Instal atau Opsi > Instal game.", screen.centerX(), screen.centerY() + 12 * d, p);
			}
			// status bar (glass)
			r.set(screen.left, screen.top, screen.right, gt);
			p.setShader(new LinearGradient(0, r.top, 0, r.bottom, 0xF2FFFFFF, 0xE0E6E7EA, Shader.TileMode.CLAMP));
			c.drawRect(r, p);
			p.setShader(null);
			p.setColor(ORANGE);
			c.drawRect(screen.left, gt - 2.5f * d, screen.right, gt, p);
			p.setColor(0xFF26282C); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.LEFT); p.setTextSize(15 * d);
			c.drawText("Game", screen.left + 12 * d, screen.top + barTop() * 0.66f, p);
			p.setTypeface(Typeface.DEFAULT); p.setTextSize(11 * d); p.setColor(0xFF70757C);
			if (!items.isEmpty()) c.drawText((sel + 1) + "/" + items.size(), screen.left + 12 * d + 48 * d, screen.top + barTop() * 0.64f, p);
			p.setTextAlign(Paint.Align.RIGHT); p.setTextSize(13 * d); p.setColor(0xFF4A4E54);
			String clock = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
			float right = screen.right - 10 * d;
			c.drawText(clock, right, screen.top + barTop() * 0.64f, p);
			float bx = right - p.measureText(clock) - 52 * d;
			p.setColor(0xFF666B72);
			for (int i = 0; i < 4; i++) c.drawRect(bx + i * 5 * d, screen.top + barTop() * 0.7f - (i + 1) * 3 * d, bx + i * 5 * d + 3 * d, screen.top + barTop() * 0.7f, p);
			int pct = 100;
			try { BatteryManager bmg = (BatteryManager) getSystemService(BATTERY_SERVICE); pct = bmg.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); } catch (Throwable ignored) { }
			float bx2 = bx + 26 * d, by = screen.top + barTop();
			p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * d); p.setColor(0xFF666B72);
			c.drawRect(bx2, by * 0.0f + screen.top + barTop() * 0.36f, bx2 + 17 * d, screen.top + barTop() * 0.7f, p);
			p.setStyle(Paint.Style.FILL);
			p.setColor(pct > 20 ? 0xFF3DAA3D : 0xFFD93B1F);
			c.drawRect(bx2 + 1.5f * d, screen.top + barTop() * 0.36f + 1.5f * d, bx2 + 1.5f * d + 14 * d * Math.max(5, pct) / 100f, screen.top + barTop() * 0.7f - 1.5f * d, p);
			// soft key bar inside the screen
			float sy = screen.bottom - barBot();
			p.setShader(new LinearGradient(0, sy, 0, screen.bottom, 0xFF4B4D52, 0xFF121316, Shader.TileMode.CLAMP));
			c.drawRect(screen.left, sy, screen.right, screen.bottom, p);
			p.setShader(null);
			p.setColor(ORANGE);
			c.drawRect(screen.left, sy, screen.right, sy + 2 * d, p);
			float ty = sy + barBot() * 0.64f;
			p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(14 * d); p.setColor(0xFFFFFFFF);
			p.setTextAlign(Paint.Align.LEFT); c.drawText("Opsi", screen.left + 14 * d, ty, p);
			p.setTextAlign(Paint.Align.CENTER); p.setColor(ORANGE_L); c.drawText(items.isEmpty() ? "" : "Mulai", screen.centerX(), ty, p);
			p.setTextAlign(Paint.Align.RIGHT); p.setColor(0xFFFFFFFF); c.drawText("Keluar", screen.right - 14 * d, ty, p);
			c.restore();
			// glass reflection on the screen
			p.setShader(new LinearGradient(screen.left, screen.top, screen.right, screen.bottom, 0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
			r.set(screen.left, screen.top, screen.right, screen.top + screen.height() * 0.28f);
			c.drawRoundRect(r, 13 * d, 13 * d, p);
			p.setShader(null);
		}

		void key(Canvas c, int id, String label, int kind) {
			RectF k = keyR[id];
			boolean on = pressed == id;
			float rad = Math.min(k.height() / 2f, 16 * d);
			// drop shadow
			p.setColor(0x66000000);
			tmp.set(k.left, k.top + 2 * d, k.right, k.bottom + 2 * d);
			c.drawRoundRect(tmp, rad, rad, p);
			int top, bot, txt;
			switch (kind) {
				case 1: top = 0xFFFFA14D; bot = 0xFFD95A00; txt = 0xFFFFFFFF; break;   // soft keys: orange
				case 2: top = 0xFF69D26A; bot = 0xFF1F8A2B; txt = 0xFFFFFFFF; break;   // call
				case 3: top = 0xFFF0675A; bot = 0xFFA81F14; txt = 0xFFFFFFFF; break;   // end
				default: top = 0xFFF4F5F7; bot = 0xFFB2B5BB; txt = 0xFF26282C;        // silver
			}
			if (on) { top = 0xFFFF8A33; bot = 0xFFD24F00; txt = 0xFFFFFFFF; }
			grad(c, k, rad, top, bot);
			p.setColor(0x55FFFFFF);
			tmp.set(k.left + 2 * d, k.top + 1.5f * d, k.right - 2 * d, k.top + k.height() * 0.45f);
			c.drawRoundRect(tmp, rad * 0.8f, rad * 0.8f, p);
			p.setColor(txt); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
			float ts = label.length() > 3 ? 11 * d : Math.min(20 * d, k.height() * 0.5f);
			p.setTextSize(ts);
			c.drawText(label, k.centerX(), k.centerY() + ts * 0.35f, p);
		}

		void drawPad(Canvas c) {
			// pad plate
			grad(c, pad, 22 * d, 0xFF3A3C41, 0xFF18191C);
			p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * d); p.setColor(0x55FFFFFF);
			c.drawRoundRect(pad, 22 * d, 22 * d, p);
			p.setStyle(Paint.Style.FILL);
			key(c, K_SL, "Opsi", 1);
			key(c, K_SR, "Keluar", 1);
			key(c, K_CALL, "Mulai", 2);
			key(c, K_END, "Tutup", 3);
			// d-pad ring
			RectF dp = keyR[0];
			float cx = dp.centerX(), cy = dp.centerY(), R = dp.width() / 2f;
			p.setColor(0x66000000);
			c.drawCircle(cx, cy + 2 * d, R, p);
			p.setShader(new LinearGradient(0, cy - R, 0, cy + R, 0xFFE9EAEC, 0xFF9A9DA3, Shader.TileMode.CLAMP));
			c.drawCircle(cx, cy, R, p);
			p.setShader(null);
			for (int id = K_UP; id <= K_RIGHT; id++) if (pressed == id) {
				p.setColor(0xCCFF6A00);
				RectF k = keyR[id];
				c.drawRoundRect(k, 12 * d, 12 * d, p);
			}
			// arrows
			p.setColor(0xFF2A2C30);
			float a = R * 0.62f, s = R * 0.12f;
			arrow(c, cx, cy - a, 0, -1, s); arrow(c, cx, cy + a, 0, 1, s);
			arrow(c, cx - a, cy, -1, 0, s); arrow(c, cx + a, cy, 1, 0, s);
			RectF ok = keyR[K_OK];
			boolean okp = pressed == K_OK;
			p.setShader(new LinearGradient(0, ok.top, 0, ok.bottom, okp ? 0xFFFF9A44 : 0xFFFF8A33, okp ? 0xFFE05A00 : 0xFFC94700, Shader.TileMode.CLAMP));
			c.drawCircle(ok.centerX(), ok.centerY(), ok.width() / 2f, p);
			p.setShader(null);
			p.setColor(0x44FFFFFF);
			c.drawCircle(ok.centerX(), ok.centerY() - ok.height() * 0.18f, ok.width() * 0.3f, p);
			p.setColor(0xFFFFFFFF); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(ok.width() * 0.34f);
			c.drawText("OK", ok.centerX(), ok.centerY() + ok.width() * 0.12f, p);
			key(c, K_C, "Instal", 0);
			String[] sub = {"", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ"};
			for (int dgt = 1; dgt <= 9; dgt++) key(c, K_NUM + dgt, String.valueOf(dgt), 0);
			key(c, K_STAR, "*", 0); key(c, K_NUM, "0", 0); key(c, K_POUND, "#", 0);
			p.setTypeface(Typeface.DEFAULT); p.setTextAlign(Paint.Align.CENTER); p.setColor(0xFF6A6E75); p.setTextSize(8 * d);
			for (int dgt = 2; dgt <= 9; dgt++) {
				RectF k = keyR[K_NUM + dgt];
				c.drawText(sub[dgt - 1], k.centerX(), k.bottom - 4 * d, p);
			}
		}

		void arrow(Canvas c, float x, float y, int dx, int dy, float s) {
			android.graphics.Path pa = new android.graphics.Path();
			if (dx == 0) { pa.moveTo(x, y + dy * s * 1.2f); pa.lineTo(x - s * 1.4f, y - dy * s * 0.9f); pa.lineTo(x + s * 1.4f, y - dy * s * 0.9f); }
			else { pa.moveTo(x + dx * s * 1.2f, y); pa.lineTo(x - dx * s * 0.9f, y - s * 1.4f); pa.lineTo(x - dx * s * 0.9f, y + s * 1.4f); }
			pa.close();
			c.drawPath(pa, p);
		}

		int hitKey(float x, float y) {
			for (int id = 1; id < keyR.length; id++) {
				if (id == 0) continue;
				if (keyR[id].width() > 0 && keyR[id].contains(x, y)) return id;
			}
			RectF dp = keyR[0];
			if (dp.contains(x, y)) {   // d-pad ring: pick the nearest direction
				float dx = x - dp.centerX(), dy = y - dp.centerY();
				if (Math.abs(dx) > Math.abs(dy)) return dx < 0 ? K_LEFT : K_RIGHT;
				return dy < 0 ? K_UP : K_DOWN;
			}
			return 0;
		}

		int hitItem(float x, float y) {
			if (y < gridTop() || y > screen.bottom - barBot() || x < screen.left || x > screen.right) return -1;
			int col = (int) ((x - screen.left) / cell()), row = (int) ((y - gridTop() + scroll) / cellH());
			int i = row * cols() + col;
			return col >= 0 && col < cols() && i >= 0 && i < items.size() ? i : -1;
		}

		/** Same entry point for hardware keys and the on-screen keypad. */
		boolean press(int id) {
			switch (id) {
				case K_LEFT: if (sel > 0) sel--; break;
				case K_RIGHT: if (sel < items.size() - 1) sel++; break;
				case K_UP: if (sel - cols() >= 0) sel -= cols(); break;
				case K_DOWN: if (sel + cols() < items.size()) sel += cols(); else if (sel < items.size() - 1) sel = items.size() - 1; break;
				case K_OK: case K_CALL: launch(sel); break;
				case K_SL: case K_STAR: options(sel); break;
				case K_SR: case K_END: finishAffinity(); break;
				case K_POUND:
					if (sel < items.size()) EngineChoice.ask(SeLauncherActivity.this, items.get(sel).getTitle(), items.get(sel).getPathExt(), n -> refilter());
					break;
				case K_C: installGame(); return true;
				default:
					if (id >= K_NUM && id < K_NUM + 10) {
						int n = id == K_NUM ? 9 : id - K_NUM - 1;   // 1..9 -> items 0..8, 0 -> item 9
						if (n < items.size()) sel = n;
					} else return false;
			}
			reveal();
			invalidate();
			return true;
		}

		boolean key(int k) {
			switch (k) {
				case KeyEvent.KEYCODE_DPAD_UP: return press(K_UP);
				case KeyEvent.KEYCODE_DPAD_DOWN: return press(K_DOWN);
				case KeyEvent.KEYCODE_DPAD_LEFT: return press(K_LEFT);
				case KeyEvent.KEYCODE_DPAD_RIGHT: return press(K_RIGHT);
				case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: return press(K_OK);
				case KeyEvent.KEYCODE_CALL: return press(K_CALL);
				case KeyEvent.KEYCODE_ENDCALL: return press(K_END);
				case KeyEvent.KEYCODE_MENU: return press(K_SL);
				case KeyEvent.KEYCODE_STAR: return press(K_STAR);
				case KeyEvent.KEYCODE_POUND: return press(K_POUND);
				default:
					if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return press(K_NUM + (k - KeyEvent.KEYCODE_0));
					if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) return press(K_NUM + (k - KeyEvent.KEYCODE_NUMPAD_0));
					return false;
			}
		}

		@Override public boolean onTouchEvent(MotionEvent e) {
			pinch.onTouchEvent(e);
			if (pinch.isInProgress() || e.getPointerCount() > 1) { h.removeCallbacks(lp); moved = true; return true; }
			float x = e.getX(), y = e.getY();
			switch (e.getActionMasked()) {
				case MotionEvent.ACTION_DOWN: {
					downX = x; downY = y; lastY = y; moved = false;
					int k = hitKey(x, y);
					if (k != 0) { pressed = k; invalidate(); return true; }
					int hi = hitItem(x, y);
					wasSel = hi >= 0 && hi == sel;
					if (hi >= 0) { sel = hi; invalidate(); h.postDelayed(lp, ViewConfiguration.getLongPressTimeout()); }
					return true;
				}
				case MotionEvent.ACTION_MOVE:
					if (pressed != 0) return true;
					if (Math.abs(y - downY) > 10 * d) {
						if (!moved) h.removeCallbacks(lp);
						moved = true;
						scroll = Math.max(0, Math.min(maxScroll(), scroll - (y - lastY)));
						invalidate();
					}
					lastY = y;
					return true;
				case MotionEvent.ACTION_UP: {
					h.removeCallbacks(lp);
					if (pressed != 0) {
						int k = pressed;
						if (hitKey(x, y) == k) press(k);
						h.postDelayed(unpress, 90);
						return true;
					}
					if (moved) return true;
					// soft keys drawn inside the screen
					if (y > screen.bottom - barBot() && y <= screen.bottom && x >= screen.left && x <= screen.right) {
						float t = (x - screen.left) / screen.width();
						press(t < 0.33f ? K_SL : t > 0.66f ? K_SR : K_OK);
						return true;
					}
					int i = hitItem(x, y);
					if (i >= 0) {
						if (i == sel && wasSel) launch(i);
						sel = i; invalidate();
					}
					return true;
				}
				case MotionEvent.ACTION_CANCEL:
					h.removeCallbacks(lp); pressed = 0; invalidate();
					return true;
			}
			return super.onTouchEvent(e);
		}
	}
}

package ru.playsoftware.j2meloader.engine;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import ru.playsoftware.j2meloader.log.LogOverlay;
import ru.playsoftware.j2meloader.savestate.SaveStateDialog;
import ru.playsoftware.j2meloader.savestate.SaveStateManager;
import ru.playsoftware.j2meloader.util.Constants;

/**
 * Runs a J2ME game on the new C++ engine. The whole VM can be snapshotted, so save states restore
 * the exact moment (like PPSSPP) and the game can be rewound.
 */
public class EngineActivity extends Activity implements SurfaceHolder.Callback, EngineControls.Listener {
	private static final String TAG = "EngineActivity";
	public static final String EXTRA_APP_PATH = "app_path";

	private SurfaceView surface;
	private EngineControls controls;
	private LogOverlay logOverlay;
	private String appPath;
	private String title;
	private volatile boolean running = true;
	private volatile boolean paused;
	private volatile boolean surfaceReady;
	private volatile float speed = 1f;
	private volatile int budgetMs = 14;
	private volatile long handle;
	private Thread loop;
	private EngineHost host;
	private final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<>();
	private int gameW = 240, gameH = 320;
	private int[] frameBuf;
	private Bitmap frameBmp;
	private final Object frameLock = new Object();
	private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		appPath = getIntent().getStringExtra(EXTRA_APP_PATH);
		title = getIntent().getStringExtra(Constants.KEY_MIDLET_NAME);
		if (appPath == null) {
			finish();
			return;
		}
		SaveStateManager.setSubdir("engine");
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
				| View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
				| View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
		FrameLayout root = new FrameLayout(this);
		root.setBackgroundColor(Color.BLACK);
		surface = new SurfaceView(this);
		surface.getHolder().addCallback(this);
		root.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		controls = new EngineControls(this);
		controls.setListener(this);
		root.addView(controls, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		setContentView(root);
		loadEnginePrefs();
		host = new EngineHost(getCacheDir());
		host.onUnsupported = what -> runOnUiThread(() -> {
			paused = true;
			new AlertDialog.Builder(this)
					.setTitle("Game butuh " + what)
					.setMessage("Fitur ini belum didukung engine baru, jadi game tidak bisa jalan di sini. "
							+ "Buka game ini dengan engine lama (mendukung 3D, tapi tanpa save state/rewind)?")
					.setPositiveButton("Buka engine lama", (dlg, w) -> {
						ru.playsoftware.j2meloader.config.Config.startApp(this, title, appPath, false);
						finish();
					})
					.setNegativeButton("Tetap di sini", (dlg, w) -> paused = false)
					.setOnCancelListener(dlg -> paused = false)
					.show();
		});
		loop = new Thread(this::engineLoop, "J2ME-Engine");
		loop.start();
	}

	// ---- engine thread ---------------------------------------------------------------------
	private File prepareLibJar() throws Exception {
		File out = new File(getFilesDir(), "engine-lib.jar");
		try (InputStream in = getAssets().open("engine-lib.jar")) {
			long size = in.available();
			if (!out.isFile() || out.length() != size) {
				try (OutputStream o = new FileOutputStream(out)) {
					byte[] b = new byte[16384];
					int n;
					while ((n = in.read(b)) > 0) o.write(b, 0, n);
				}
			}
		}
		return out;
	}

	private String readMidletClass(File jar) throws Exception {
		try (ZipFile z = new ZipFile(jar)) {
			ZipEntry e = z.getEntry("META-INF/MANIFEST.MF");
			if (e == null) return null;
			try (InputStream in = z.getInputStream(e)) {
				java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
				byte[] b = new byte[4096];
				int n;
				while ((n = in.read(b)) > 0) bo.write(b, 0, n);
				for (String line : bo.toString("UTF-8").split("\r?\n")) {
					if (line.startsWith("MIDlet-1:")) {
						String[] p = line.substring(9).split(",");
						if (p.length >= 3) return p[2].trim();
					}
				}
			}
		}
		return null;
	}

	private void toastUi(String s) {
		runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show());
	}

	private void engineLoop() {
		try {
			File lib = prepareLibJar();
			File jar = new File(appPath, "res.jar");
			String midlet = readMidletClass(jar);
			if (midlet == null) {
				toastUi("MIDlet-1 not found in manifest");
				runOnUiThread(this::finish);
				return;
			}
			File data = new File(SaveStateManager.dataDir(appPath), "engine");
			handle = NativeEngine.nCreate(lib.getAbsolutePath(), jar.getAbsolutePath(), midlet,
					data.getAbsolutePath(), gameW, gameH, host);
			if (handle == 0) {
				toastUi("Engine failed to start (see log)");
				runOnUiThread(this::finish);
				return;
			}
			try {
				speed = android.preference.PreferenceManager.getDefaultSharedPreferences(this)
						.getFloat("engine_speed", 1f);
			} catch (Throwable ignored) { }
			long last = System.nanoTime();
			long rewindAcc = 0;
			int lastFrames = -1;
			while (running) {
				long now = System.nanoTime();
				int dt = (int) Math.min(50, (now - last) / 1_000_000L);
				last = now;
				Runnable r;
				while ((r = tasks.poll()) != null) r.run();
				if (!paused) {
					int frames = NativeEngine.nFrame(handle, Math.max(1, (int) (dt * speed)), budgetMs * 1000);
					rewindAcc += dt;
					if (rewindAcc >= 500) {
						rewindAcc = 0;
						NativeEngine.nRewindPush(handle);
					}
					if (frames != lastFrames) {
						lastFrames = frames;
						grabFrame();
					}
					drawFrame();
					if (NativeEngine.nExited(handle)) {
						runOnUiThread(this::finish);
						break;
					}
				} else {
					drawFrame();
				}
				long spent = (System.nanoTime() - now) / 1_000_000L;
				if (spent < 16 && budgetMs <= 14) Thread.sleep(16 - spent);
				else if (spent < 4) Thread.sleep(4 - spent);
			}
		} catch (Throwable t) {
			Log.e(TAG, "engine loop failed", t);
			toastUi("Engine error: " + t);
		} finally {
			long h = handle;
			handle = 0;
			if (h != 0) NativeEngine.nDestroy(h);
			host.releaseAll();
		}
	}

	private void grabFrame() {
		int size = NativeEngine.nFrameSize(handle);
		int w = size >>> 16, h = size & 0xFFFF;
		if (w <= 0 || h <= 0) return;
		synchronized (frameLock) {
			if (frameBuf == null || frameBuf.length != w * h) {
				frameBuf = new int[w * h];
				frameBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
			}
			if (NativeEngine.nCopyFrame(handle, frameBuf)) frameBmp.setPixels(frameBuf, 0, w, 0, 0, w, h);
		}
	}

	private void drawFrame() {
		if (!surfaceReady) return;
		SurfaceHolder holder = surface.getHolder();
		Canvas c = holder.lockCanvas();
		if (c == null) return;
		try {
			c.drawColor(Color.BLACK);
			synchronized (frameLock) {
				if (frameBmp != null) {
					RectF dst = controls.getScreenRect();
					c.drawBitmap(frameBmp, null, dst, paint);
				}
			}
		} finally {
			holder.unlockCanvasAndPost(c);
		}
	}

	// ---- surface ---------------------------------------------------------------------------
	@Override
	public void surfaceCreated(SurfaceHolder holder) {
		surfaceReady = true;
	}

	@Override
	public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
	}

	@Override
	public void surfaceDestroyed(SurfaceHolder holder) {
		surfaceReady = false;
	}

	// ---- input -----------------------------------------------------------------------------
	@Override
	public void onKey(int type, int code) {
		long h = handle;
		if (h != 0) NativeEngine.nEvent(h, type, code, 0);
	}

	@Override
	public void onPointer(int type, int x, int y) {
		long h = handle;
		if (h != 0) NativeEngine.nEvent(h, type, x, y);
	}

	@Override
	public void onAction(int action) {
		switch (action) {
			case EngineControls.ACT_MENU:
				showMenu();
				break;
			case EngineControls.ACT_REWIND:
				rewind(1);
				break;
			case EngineControls.ACT_SAVE:
				showSaveLoad(true);
				break;
			case EngineControls.ACT_LOAD:
				showSaveLoad(false);
				break;
			default:
				break;
		}
	}

	private static int mapKey(int keyCode) {
		switch (keyCode) {
			case KeyEvent.KEYCODE_DPAD_UP: return -1;
			case KeyEvent.KEYCODE_DPAD_DOWN: return -2;
			case KeyEvent.KEYCODE_DPAD_LEFT: return -3;
			case KeyEvent.KEYCODE_DPAD_RIGHT: return -4;
			case KeyEvent.KEYCODE_DPAD_CENTER:
			case KeyEvent.KEYCODE_ENTER: return -5;
			case KeyEvent.KEYCODE_STAR: return 42;
			case KeyEvent.KEYCODE_POUND: return 35;
			default:
				if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) return 48 + keyCode - KeyEvent.KEYCODE_0;
				return 0;
		}
	}

	@Override
	public boolean onKeyDown(int keyCode, KeyEvent event) {
		if (keyCode == KeyEvent.KEYCODE_BACK) {
			if (event.getRepeatCount() == 0) confirmExit();
			return true;
		}
		int k = mapKey(keyCode);
		if (k != 0) {
			if (event.getRepeatCount() == 0) onKey(0, k);
			return true;
		}
		return super.onKeyDown(keyCode, event);
	}

	@Override
	public boolean onKeyUp(int keyCode, KeyEvent event) {
		int k = mapKey(keyCode);
		if (k != 0) {
			onKey(1, k);
			return true;
		}
		return super.onKeyUp(keyCode, event);
	}

	// ---- actions ---------------------------------------------------------------------------
	private void rewind(int steps) {
		tasks.add(() -> {
			if (handle != 0 && NativeEngine.nRewindPop(handle, steps)) {
				NativeEngine.nFrame(handle, 1, 12000);
			} else {
				toastUi("Nothing to rewind");
			}
		});
	}

	private void confirmExit() {
		paused = true;
		new AlertDialog.Builder(this)
				.setMessage("Exit game? Unsaved progress is lost.")
				.setPositiveButton(android.R.string.ok, (d, w) -> finish())
				.setNegativeButton(android.R.string.cancel, null)
				.setOnDismissListener(d -> paused = false)
				.show();
	}

	private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f};

	private void nextSpeed() {
		int i = 0;
		for (int k = 0; k < SPEEDS.length; k++) if (SPEEDS[k] == speed) i = k;
		speed = SPEEDS[(i + 1) % SPEEDS.length];
		try {
			android.preference.PreferenceManager.getDefaultSharedPreferences(this)
					.edit().putFloat("engine_speed", speed).apply();
		} catch (Throwable ignored) { }
		toastUi("Speed " + speed + "x");
	}

	private static final String[] SIZE_NAMES = {"128 x 128", "128 x 160", "176 x 208", "176 x 220", "240 x 320", "240 x 400",
			"320 x 240", "320 x 480", "360 x 640", "480 x 800"};
	private static final int[][] SIZES = {{128, 128}, {128, 160}, {176, 208}, {176, 220}, {240, 320}, {240, 400},
			{320, 240}, {320, 480}, {360, 640}, {480, 800}};
	private static final int[] BUDGETS = {8, 14, 20, 30, 45, 70};

	private android.content.SharedPreferences prefs() {
		return android.preference.PreferenceManager.getDefaultSharedPreferences(this);
	}

	private void loadEnginePrefs() {
		try {
			android.content.SharedPreferences p = prefs();
			gameW = p.getInt("engine_w", 240);
			gameH = p.getInt("engine_h", 320);
			budgetMs = p.getInt("engine_budget", 14);
			controls.setGameSize(gameW, gameH);
			controls.setScaleMode(p.getInt("engine_scale", 0));
		} catch (Throwable ignored) { }
	}

	private void showSettings() {
		paused = true;
		android.content.SharedPreferences p = prefs();
		String[] scaleNames = {"Jaga rasio (fit)", "Regangkan (stretch)"};
		int sc = p.getInt("engine_scale", 0);
		String[] items = {"Ukuran layar game: " + gameW + " x " + gameH + " (restart)",
				"Skala layar: " + scaleNames[sc % 2],
				"Jatah CPU interpreter: " + budgetMs + " ms/frame"};
		new AlertDialog.Builder(this)
				.setTitle("Pengaturan engine")
				.setItems(items, (d, which) -> {
					if (which == 0) {
						new AlertDialog.Builder(this).setTitle("Ukuran layar (game dimulai ulang)")
								.setItems(SIZE_NAMES, (d2, i) -> {
									prefs().edit().putInt("engine_w", SIZES[i][0]).putInt("engine_h", SIZES[i][1]).apply();
									recreate();
								})
								.setOnCancelListener(d2 -> paused = false).show();
						return;
					}
					if (which == 1) {
						int n = (sc + 1) % 2;
						prefs().edit().putInt("engine_scale", n).apply();
						controls.setScaleMode(n);
						toastUi(scaleNames[n]);
					} else {
						int k = 0;
						for (int j = 0; j < BUDGETS.length; j++) if (BUDGETS[j] == budgetMs) k = j;
						budgetMs = BUDGETS[(k + 1) % BUDGETS.length];
						prefs().edit().putInt("engine_budget", budgetMs).apply();
						toastUi("Jatah CPU " + budgetMs + " ms/frame (lebih besar = game lebih cepat, baterai lebih boros)");
					}
					paused = false;
				})
				.setOnCancelListener(d -> paused = false)
				.show();
	}

	private void showMenu() {
		paused = true;
		String[] items = {"Save state", "Load state", "Rewind 5 s", "Rewind 15 s",
				"Speed: " + speed + "x (tap = next, 0.5x-4x)", "Pengaturan layar & interpreter", "Live log", "Exit"};
		new AlertDialog.Builder(this)
				.setTitle(title != null ? title : "J2ME engine")
				.setItems(items, (d, which) -> {
					switch (which) {
						case 0: showSaveLoad(true); return;
						case 1: showSaveLoad(false); return;
						case 2: rewind(10); break;
						case 3: rewind(30); break;
						case 4: nextSpeed(); break;
						case 5: showSettings(); return;
						case 6: toggleLog(); break;
						case 7: finish(); break;
						default: break;
					}
					paused = false;
				})
				.setOnCancelListener(d -> paused = false)
				.show();
	}

	private void toggleLog() {
		if (logOverlay == null) {
			logOverlay = new LogOverlay(this);
			addContentView(logOverlay, logOverlay.initialParams());
			return;
		}
		logOverlay.toggle();
	}

	private void showSaveLoad(boolean save) {
		paused = true;
		SaveStateDialog.show(this, appPath, save, new SaveStateDialog.Callback() {
			@Override
			public void onSave(int slot) {
				tasks.add(() -> saveSlot(slot));
				paused = false;
			}

			@Override
			public void onLoad(int slot) {
				tasks.add(() -> loadSlot(slot));
				paused = false;
			}
		});
		// SaveStateDialog has no dismiss hook: resume when the window goes away
		getWindow().getDecorView().postDelayed(new Runnable() {
			@Override
			public void run() {
				paused = false;
			}
		}, 60_000);
	}

	private void saveSlot(int slot) {
		if (handle == 0) return;
		SaveStateManager.Slot s = SaveStateManager.slot(appPath, slot);
		boolean ok = NativeEngine.nSave(handle, s.zip.getAbsolutePath());
		if (ok) {
			Bitmap shot = null;
			synchronized (frameLock) {
				if (frameBmp != null) shot = frameBmp.copy(Bitmap.Config.ARGB_8888, false);
			}
			if (shot != null) {
				try (OutputStream out = new FileOutputStream(s.thumb)) {
					int w = 320;
					int h = Math.max(1, shot.getHeight() * w / Math.max(1, shot.getWidth()));
					Bitmap.createScaledBitmap(shot, w, h, true).compress(Bitmap.CompressFormat.PNG, 100, out);
				} catch (Exception e) {
					Log.w(TAG, "thumbnail failed", e);
				}
			}
		}
		toastUi(ok ? "State saved to slot " + slot : "Save failed");
	}

	private void loadSlot(int slot) {
		if (handle == 0) return;
		SaveStateManager.Slot s = SaveStateManager.slot(appPath, slot);
		boolean ok = NativeEngine.nLoad(handle, s.zip.getAbsolutePath());
		if (ok) NativeEngine.nFrame(handle, 1, 12000);
		toastUi(ok ? "State loaded from slot " + slot : "Load failed");
	}

	@Override
	public void onWindowFocusChanged(boolean hasFocus) {
		super.onWindowFocusChanged(hasFocus);
		if (hasFocus) {
			getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
					| View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
					| View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
		}
	}

	@Override
	protected void onPause() {
		paused = true;
		host.pauseAudio(true);
		if (controls != null) controls.releaseAll();
		super.onPause();
	}

	@Override
	protected void onResume() {
		super.onResume();
		host.pauseAudio(false);
		paused = false;
	}

	@Override
	protected void onDestroy() {
		running = false;
		SaveStateManager.setSubdir("");
		super.onDestroy();
	}
}

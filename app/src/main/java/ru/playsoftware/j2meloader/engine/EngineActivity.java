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
	private ru.playsoftware.j2meloader.engine.gl.GlShaderView glView;
	private ru.playsoftware.j2meloader.engine.gl.GlShaderRenderer glRenderer;
	private volatile boolean glMode, textReload;
	private int shaderGen;
	private EngineControls controls;
	private LogOverlay logOverlay;
	private String appPath;
	private String title;
	private volatile boolean running = true;
	private volatile boolean paused;
	private volatile boolean surfaceReady;
	private volatile float speed = 1f;
	private volatile int budgetMs = 14;
	private volatile boolean autoBudget = true, rewindOn = true;
	private volatile int cpuMode = 1;
	private int appliedCpu = -1;
	private float autoMs = 14f;
	private Thread presenter;
	private final Object presentLock = new Object();
	private boolean presentPending;
	private int lastGrabbed;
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
		rootView = root;
		root.setBackgroundColor(Color.BLACK);
		surface = new SurfaceView(this);
		surface.getHolder().addCallback(this);
		root.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		glRenderer = new ru.playsoftware.j2meloader.engine.gl.GlShaderRenderer(new ru.playsoftware.j2meloader.engine.gl.GlShaderRenderer.Host() {
			@Override public Object frameLock() { return frameLock; }
			@Override public android.graphics.Bitmap frame() { return frameBmp; }
			@Override public RectF screenRect() { return controls.getScreenRect(); }
			@Override public RectF clipRect() { return controls.getClipRect(); }
			@Override public android.graphics.Bitmap backdrop() { return backdropBmp(); }
			@Override public void onShaderError(String m) { runOnUiThread(() -> shaderFailed(m)); }
		});
		glView = new ru.playsoftware.j2meloader.engine.gl.GlShaderView(this, glRenderer);
		glView.setVisibility(View.GONE);
		root.addView(glView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		controls = new EngineControls(this);
		controls.setListener(this);
		root.addView(controls, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		setContentView(root);
		loadEnginePrefs();
		host = new EngineHost(getCacheDir());
		host.activity = this;
		host.onTouchGame = () -> runOnUiThread(() -> { if (settings != null && settings.keypad == 0 && controls != null) controls.setKeypadHidden(true); });

		textStore = ru.playsoftware.j2meloader.engine.text.TextStore.get(this, appPath);
		if (settings.textAsk && ru.playsoftware.j2meloader.engine.text.EngineJarMark.needsAsk(this, appPath, textStore)) askBuildJar();
		else startLoop();
	}

	private ru.playsoftware.j2meloader.engine.text.TextStore textStore;
	private static final int REQ_BUILD_JAR = 41, REQ_SKIN = 42;

	private void startLoop() {
		if (loop != null) return;
		loop = new Thread(this::engineLoop, "J2ME-Engine");
		loop.start();
	}

	/** The text table has translations that were never offered for a JAR build: ask before the game starts. */
	private void askBuildJar() {
		ru.playsoftware.j2meloader.engine.text.EngineJarMark.mark(this, appPath, textStore);
		EngineTheme.builder(this)
				.setTitle("Teks diubah")
				.setMessage("Ada " + textStore.translated() + " teks terjemahan untuk game ini. Buat JAR baru dengan teks yang diubah?")
				.setPositiveButton("Buat JAR", (d, w) -> {
					try {
						android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT);
						i.setType("application/java-archive");
						i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
						i.putExtra(android.content.Intent.EXTRA_TITLE, ru.playsoftware.j2meloader.engine.text.TextEditorActivity.jarName(title));
						startActivityForResult(i, REQ_BUILD_JAR);
					} catch (Throwable t) {
						Toast.makeText(this, "Tidak bisa membuka pemilih berkas", Toast.LENGTH_LONG).show();
						startLoop();
					}
				})
				.setNeutralButton("Jangan tanya lagi", (d, w) -> { settings.textAsk = false; settings.save(); startLoop(); })
				.setNegativeButton("Lewati", (d, w) -> startLoop())
				.setOnCancelListener(d -> startLoop())
				.show();
	}

	@Override
	protected void onActivityResult(int req, int res, android.content.Intent data) {
		super.onActivityResult(req, res, data);
		if (req == REQ_SKIN) {
			paused = false;
			if (res != RESULT_OK || data == null || data.getData() == null) return;
			final android.net.Uri uri = data.getData();
			new Thread(() -> {
				try (java.io.InputStream in = getContentResolver().openInputStream(uri);
					 java.io.FileOutputStream out = new java.io.FileOutputStream(new File(getFilesDir(), "engine_skin_" + Integer.toHexString(String.valueOf(appPath).hashCode()) + ".img"))) {
					byte[] buf = new byte[16384]; int n;
					while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
				} catch (Throwable t) { toastUi("Gagal membaca gambar: " + t); return; }
				settings.skinImg = "file:" + new File(getFilesDir(), "engine_skin_" + Integer.toHexString(String.valueOf(appPath).hashCode()) + ".img").getPath();
				if (settings.skin == 0) settings.skin = 1;
				settings.save();
				skinKey = "";
				requestDraw();
				toastUi("Gambar latar dipasang.");
			}, "SkinImport").start();
			return;
		}
		if (req != REQ_BUILD_JAR) return;
		if (res != RESULT_OK || data == null || data.getData() == null) { startLoop(); return; }
		final android.net.Uri uri = data.getData();
		new Thread(() -> {
			String msg;
			try (java.io.OutputStream o = getContentResolver().openOutputStream(uri)) {
				msg = "JAR dibuat: " + ru.playsoftware.j2meloader.engine.text.TextEditorActivity.buildJar(this, textStore, appPath, o);
			} catch (Throwable t) {
				msg = "Gagal membuat JAR: " + t;
			}
			toastUi(msg);
			runOnUiThread(this::startLoop);
		}, "BuildJar").start();
	}

	private final java.util.HashMap<String, String> lastEff = new java.util.HashMap<>();
	private boolean firstTextPush = true;

	/**
	 * Pushes the text table and flags to the running engine (engine thread). Texts already in memory are changed in place,
	 * so edits show up without leaving the game; texts the game only reads at start (text tables) need a reload.
	 */
	private void pushText() {
		long h = handle;
		if (h == 0 || settings == null) return;
		NativeEngine.nTextConfig(h, settings.textCapture, settings.textApply, true, settings.textKeepSize);
		cheats().push(h);
		String[][] kv = textStore.arrays();
		boolean apply = settings.textApply;
		if (apply) NativeEngine.nTextSetMap(h, kv[0], kv[1], false);
		java.util.ArrayList<String> ks = new java.util.ArrayList<>(), fr = new java.util.ArrayList<>(), to = new java.util.ArrayList<>();
		for (int i = 0; i < kv[0].length; i++) {
			String k = kv[0][i], eff = apply ? kv[1][i] : k;
			String prev = lastEff.get(k);
			if (prev == null) prev = k;
			if (!firstTextPush && !eff.equals(prev)) { ks.add(k); fr.add(prev); to.add(eff); }
			lastEff.put(k, eff);
		}
		firstTextPush = false;
		if (ks.isEmpty()) return;
		boolean[] ok = NativeEngine.nTextLive(h, ks.toArray(new String[0]), fr.toArray(new String[0]), to.toArray(new String[0]));
		int need = 0;
		for (boolean b : ok) if (!b) need++;
		if (need > 0) {
			final int n = need;
			runOnUiThread(() -> askReload(n));
		}
	}

	private void askReload(int n) {
		if (isFinishing()) return;
		EngineTheme.builder(this)
				.setTitle("Muat ulang game?")
				.setMessage(n + " teks yang diubah hanya dibaca game saat mulai, jadi baru berubah setelah game dimuat ulang. Teks lain sudah berubah langsung. Muat ulang sekarang?")
				.setPositiveButton("Muat ulang", (d, w) -> {
					ru.playsoftware.j2meloader.engine.text.EngineJarMark.mark(this, appPath, textStore);
					recreate();
				})
				.setNegativeButton("Nanti", null)
				.show();
	}

	/** Moves texts the game showed since the last call into the table. */
	private void harvestText() {
		long h = handle;
		if (h == 0 || textStore == null) return;
		try {
			textStore.addFound(NativeEngine.nTextTake(h));
			textStore.save();
		} catch (Throwable ignored) { }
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
				for (String line : bo.toString("UTF-8").replaceAll("\r?\n ", "").split("\r?\n")) {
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
			if (settings.props != null && !settings.props.trim().isEmpty()) NativeEngine.nSetProps(handle, settings.props);
			pushText();
			long harvestAt = System.nanoTime() + 3_000_000_000L;
			startPresenter();
			long cheatAt = System.nanoTime() + 4_000_000_000L;
			boolean cheatsApplied = !MemorySearch.hasActiveSaved(this, appPath);
			long last = System.nanoTime();
			long rewindAcc = 0;
			int lastFrames = -1;
			while (running) {
				long now = System.nanoTime();
				int dt = (int) Math.min(50, (now - last) / 1_000_000L);
				last = now;
				Runnable r;
				while ((r = tasks.poll()) != null) r.run();
				applyCpuMode();
				if (now > harvestAt) { harvestAt = now + 3_000_000_000L; harvestText(); }
				if (textReload) { textReload = false; pushText(); }
				if (!cheatsApplied && now > cheatAt) {
					cheatsApplied = true;
					int n = MemorySearch.applySaved(this, appPath, handle);
					if (n > 0) toastUi(n + " cheat aktif diterapkan");
				}
				if (!paused) {
					int frames = NativeEngine.nFrame(handle, Math.max(1, (int) (dt * speed)), budgetMs * 1000);
					rewindAcc += dt;
					if (rewindAcc >= 500) {
						rewindAcc = 0;
						if (rewindOn) NativeEngine.nRewindPush(handle);
					}
					if (frames != lastFrames) {
						lastFrames = frames;
						if (cpuMode < 2 || (++lastGrabbed & 1) == 0) {
							grabFrame();
							requestDraw();
						}
					}
					if (cpuMode == 0) drawFrame();
					if (NativeEngine.nExited(handle)) {
						runOnUiThread(this::finish);
						break;
					}
				} else {
					if (cpuMode == 0) drawFrame(); else requestDraw();
				}
				long spent = (System.nanoTime() - now) / 1_000_000L;
				if (autoBudget && !paused) {
					// adapt the interpreter budget to the game: CPU-bound -> give it more, idle -> back off
					if (spent >= budgetMs * 0.85f) autoMs = Math.min(60f, autoMs + 2f); else if (spent < budgetMs * 0.5f) autoMs = Math.max(10f, autoMs - 0.5f);
					budgetMs = Math.round(autoMs);
				}
				if (spent < 16 && budgetMs <= 14) Thread.sleep(16 - spent);
				else if (spent < 4) Thread.sleep(4 - spent);
			}
		} catch (Throwable t) {
			Log.e(TAG, "engine loop failed", t);
			toastUi("Engine error: " + t);
		} finally {
			stopPresenter();
			harvestText();
			long h = handle;
			handle = 0;
			if (h != 0) NativeEngine.nDestroy(h);
			host.releaseAll();
			host.activity = null;
		}
	}

	private void applyCpuMode() {
		int m = cpuMode;
		if (m == appliedCpu) return;
		appliedCpu = m;
		try {
			android.os.Process.setThreadPriority(m >= 1 ? android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY : android.os.Process.THREAD_PRIORITY_DEFAULT);
		} catch (Throwable ignored) { }
	}

	private void requestDraw() {
		synchronized (presentLock) {
			presentPending = true;
			presentLock.notifyAll();
		}
	}

	private void startPresenter() {
		presenter = new Thread(() -> {
			while (running) {
				synchronized (presentLock) {
					if (!presentPending) {
						try { presentLock.wait(100); } catch (InterruptedException e) { return; }
					}
					presentPending = false;
				}
				if (cpuMode != 0) drawFrame();
			}
		}, "J2ME-Present");
		presenter.start();
	}

	private void stopPresenter() {
		running = false;
		requestDraw();
		Thread p = presenter;
		if (p != null) {
			try { p.join(500); } catch (InterruptedException ignored) { }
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
			if (NativeEngine.nCopyFrame(handle, frameBuf)) {
				EngineSettings st = settings;
				int t = st != null && st.skin != 0 && !glMode ? st.skinP[10] : 0;
				if (t > 0) {   // dark pixels of the game picture let the backdrop show through
					for (int i = 0, n = w * h; i < n; i++) {
						int px = frameBuf[i], m = Math.max((px >> 16) & 255, Math.max((px >> 8) & 255, px & 255));
						if (m < t) frameBuf[i] = ((m * 255 / t) << 24) | (px & 0xFFFFFF);
					}
				}
				frameBmp.setPixels(frameBuf, 0, w, 0, 0, w, h);
			}
		}
	}

	private void drawFrame() {
		if (glMode) { glView.requestRender(); return; }
		if (!surfaceReady) return;
		SurfaceHolder holder = surface.getHolder();
		Canvas c = null;
		try {
			c = holder.lockCanvas();
		} catch (Throwable t) {
			return; // surface released while minimising
		}
		if (c == null) return;
		try {
			c.drawColor(Color.BLACK);
			android.graphics.Bitmap bd = backdropBmp();
			if (bd != null) c.drawBitmap(bd, 0, 0, null);
			synchronized (frameLock) {
				if (frameBmp != null) {
					RectF dst = controls.getScreenRect();
					c.save();
					c.clipRect(controls.getClipRect());
					c.drawBitmap(frameBmp, null, dst, paint);
					c.restore();
				}
			}
		} catch (Throwable ignored) {
		} finally {
			try { holder.unlockCanvasAndPost(c); } catch (Throwable ignored) { }
		}
	}

	// ---- surface ---------------------------------------------------------------------------
	@Override
	public void surfaceCreated(SurfaceHolder holder) {
		surfaceReady = true;
	}

	@Override
	public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
		surfaceReady = true;
		requestDraw();
	}

	@Override
	public void surfaceDestroyed(SurfaceHolder holder) {
		surfaceReady = false;
	}

	// ---- input -----------------------------------------------------------------------------
	@Override
	public void onKey(int type, int code) {
		code = mapProfile(code);
		// Games that poll key state once per tick miss taps shorter than a tick, so a key is held at least MIN_HOLD_MS.
		// All events keep their original global order (a release must never be overtaken by a later press).
		long now = System.nanoTime() / 1_000_000L;
		long at;
		synchronized (keyPressAt) {
			at = Math.max(now, keyLastAt);
			if (type == 0) {
				keyPressAt.put(code, at);
			} else if (type == 1) {
				Long pa = keyPressAt.get(code);
				if (pa != null) at = Math.max(at, pa + MIN_HOLD_MS);
			}
			keyLastAt = at;
		}
		long delay = at - now;
		final int t = type, c = code;
		keyExec.schedule(() -> {
			long h = handle;
			if (h != 0) NativeEngine.nEvent(h, t, c, 0);
		}, delay, java.util.concurrent.TimeUnit.MILLISECONDS);
	}

	private long keyLastAt;
	private final java.util.HashMap<Integer, Long> keyPressAt = new java.util.HashMap<>();
	private static final int MIN_HOLD_MS = 70;
	private final java.util.concurrent.ScheduledExecutorService keyExec = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();

	@Override
	public void onPointer(int type, int x, int y) {
		long h = handle;
		if (h != 0) NativeEngine.nEvent(h, type, x, y);
	}

	@Override
	public void onLayoutChanged(String layout) {
		settings.layout = layout;
		settings.save();
	}

	@Override
	public void onEditDone() {
		controls.setEditMode(false);
		paused = false;
	}

	@Override
	public void onEditButton(String id) {
		java.util.ArrayList<String> items = new java.util.ArrayList<>();
		items.add("Perbesar"); items.add("Perkecil");
		boolean key = controls.isKeyButton(id);
		if (key) items.add("Ubah fungsi tombol");
		items.add("Reset tombol ini");
		EngineTheme.builder(this).setTitle("Tombol " + id)
				.setItems(items.toArray(new String[0]), (d, which) -> {
					String it = items.get(which);
					if (it.equals("Perbesar")) controls.scaleButton(id, 1.2f);
					else if (it.equals("Perkecil")) controls.scaleButton(id, 1f / 1.2f);
					else if (it.equals("Reset tombol ini")) controls.resetButton(id);
					else pickKey(id);
				}).show();
	}

	private static final String[] KEY_NAMES = {"Atas", "Bawah", "Kiri", "Kanan", "Tengah / OK", "Soft kiri", "Soft kanan",
			"0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "#",
			"Hapus / Clear (-8)", "Panggil / Send (-10)", "Akhiri / End (-11)", "Motorola tengah (-20)", "Motorola soft kiri (-21)", "Motorola soft kanan (-22)",
			"Siemens tengah (-26)", "Siemens atas (-59)", "Siemens bawah (-60)", "Siemens kiri (-61)", "Siemens kanan (-62)", "Soft tengah (-23)", "Kamera (-24)", "Volume + (-36)", "Volume - (-37)"};
	private static final int[] KEY_CODES = {-1, -2, -3, -4, -5, -6, -7, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 42, 35,
			-8, -10, -11, -20, -21, -22, -26, -59, -60, -61, -62, -23, -24, -36, -37};

	private void pickKey(String id) {
		EngineTheme.builder(this).setTitle("Fungsi tombol " + id)
				.setItems(KEY_NAMES, (d, which) -> controls.setButtonKey(id, KEY_CODES[which])).show();
	}

	private void startEdit() {
		paused = true;
		controls.setEditMode(true);
	}

	private void pickTheme() {
		EngineTheme.builder(this).setTitle("Tema warna")
				.setSingleChoiceItems(EngineTheme.NAMES, EngineTheme.id(this), (d, which) -> {
					EngineTheme.setId(this, which);
					controls.applyTheme();
					d.dismiss();
					paused = false;
				})
				.setOnCancelListener(d -> paused = false)
				.show();
	}

	private void showMemory() {
		paused = true;
		MemorySearch.show(this, appPath, tasks, () -> handle, () -> paused = false);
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
			if (controls.isEditMode()) onEditDone(); else if (event.getRepeatCount() == 0) confirmExit();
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
		if (!rewindOn) { toastUi("Rewind dimatikan (aktifkan di Pengaturan)"); return; }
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
		EngineTheme.builder(this)
				.setMessage("Exit game? Unsaved progress is lost.")
				.setPositiveButton(android.R.string.ok, (d, w) -> finish())
				.setNegativeButton(android.R.string.cancel, null)
				.setOnDismissListener(d -> paused = false)
				.show();
	}

	private EngineSettings settings;

	private void nextSpeed() {
		int i = 2;
		for (int k = 0; k < EngineSettings.SPEEDS.length; k++) if (EngineSettings.SPEEDS[k] == speed) i = k;
		speed = EngineSettings.SPEEDS[(i + 1) % EngineSettings.SPEEDS.length];
		settings.speed = speed; settings.save();
		toastUi("Speed " + speed + "x");
	}

	private void applySettings(EngineSettings s) {
		speed = s.speed; autoBudget = s.budget == 0; if (!autoBudget) budgetMs = s.budget;
		rewindOn = s.rewind != 0; cpuMode = s.cpu;
		NativeEngine.nSetRender3d(s.render3d);
		NativeEngine.nSetTextFit(s.textFit);
		NativeEngine.nSetHd(s.hd);
		controls.setScaleModes(s.scale, s.scaleL);
		setRequestedOrientation(s.orient == 1 ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : s.orient == 2 ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
		controls.setKeypadHidden(s.keypad == 2 || (s.keypad == 0 && s.w >= 360 && s.h >= 640));
		applyShader(s);
		textReload = true;
	}

	private void shaderFailed(String m) {
		glMode = false;
		if (glView != null) glView.setVisibility(View.GONE);
		toastUi("Shader gagal: " + m + " (kembali ke tampilan biasa)");
		requestDraw();
	}

	private void applyShader(EngineSettings s) {
		final int gen = ++shaderGen;
		if (!s.shaderOn || s.shader == null || s.shader.isEmpty()) {
			glMode = false;
			glView.setVisibility(View.GONE);
			requestDraw();
			return;
		}
		final java.util.List<String> paths = ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.parse(s.shader);
		final java.util.Map<String, Float> up = ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.parseParams(s.shaderParams);
		new Thread(() -> {
			try {
				ru.playsoftware.j2meloader.engine.gl.SlangNative.init();
				ru.playsoftware.j2meloader.engine.gl.ShaderChain sc = ru.playsoftware.j2meloader.engine.gl.ShaderChain.build(
						new ru.playsoftware.j2meloader.engine.gl.AndroidShaderFs(this), paths, up);
				runOnUiThread(() -> {
					if (gen != shaderGen || isFinishing()) return;
					glRenderer.setChain(sc);
					glRenderer.setParams(sc.params);
					glView.setVisibility(View.VISIBLE);
					glMode = true;
					glView.requestRender();
				});
			} catch (Throwable t) {
				final String m = String.valueOf(t.getMessage());
				runOnUiThread(() -> { if (gen == shaderGen) shaderFailed(m); });
			}
		}, "ShaderLoad").start();
	}

	private volatile android.graphics.Bitmap skinBmp;
	private volatile boolean skinBuilding;
	private volatile String skinKey = "";

	/** Backdrop picture for the current settings and surface size (built in the background; null until ready or when off). */
	private android.graphics.Bitmap backdropBmp() {
		EngineSettings st = settings;
		if (st == null || st.skin == 0) { if (skinBmp != null) { skinBmp = null; skinKey = ""; runOnUiThread(() -> controls.setButtonSkin(null)); } return null; }
		final int W = surface.getWidth(), H = surface.getHeight();
		if (W <= 0 || H <= 0) return skinBmp;
		// the picture belongs to the area outside the game screen (below it, or above when there is more room there)
		android.graphics.RectF sr = controls.getClipRect();
		final android.graphics.Rect base = sr.height() <= 0 ? new android.graphics.Rect(0, 0, W, H)
				: (H - sr.bottom >= sr.top ? new android.graphics.Rect(0, Math.min(H, Math.round(sr.bottom)), W, H) : new android.graphics.Rect(0, 0, W, Math.max(0, Math.round(sr.top))));
		final String key = base.flattenToString() + "|" + st.skin + "|" + st.skinImg + "|" + st.skinBtn + "|" + java.util.Arrays.toString(st.skinP) + "|" + W + "x" + H;
		if (!key.equals(skinKey) && !skinBuilding) {
			skinBuilding = true;
			final int mode = st.skin; final String img = st.skinImg; final boolean btnOn = st.skinBtn == 1; final int[] sp = st.skinP.clone();
			new Thread(() -> {
				android.graphics.Bitmap b = GameSkin.build(new File(appPath, "res.jar"), img, mode, W, H, sp, base);
				android.graphics.Bitmap bt = null;
				if (b != null && btnOn) {   // lighter copy for the buttons
					bt = b.copy(android.graphics.Bitmap.Config.ARGB_8888, true);
					android.graphics.Canvas cv = new android.graphics.Canvas(bt);
					if (sp[9] > 0) { android.graphics.Paint lp = new android.graphics.Paint(); lp.setColor(android.graphics.Color.argb(sp[9] * 255 / 100, 255, 255, 255));
					cv.drawRect(0, 0, W, H, lp); }
				}
				final android.graphics.Bitmap btf = bt;
				runOnUiThread(() -> controls.setButtonSkin(btf));
				skinBmp = b; skinKey = key; skinBuilding = false;
				requestDraw();
			}, "GameSkin").start();
		}
		return skinBmp;
	}

	private android.view.View adjustUi;
	private FrameLayout rootView;

	/**
	 * Adjusts the backdrop without hiding it: a small panel at the bottom, and the picture itself can be dragged
	 * (one finger = move, two fingers = zoom) on the rest of the screen.
	 */
	private void showSkinAdjust() {
		paused = true;
		final EngineSettings st = settings;
		if (st.skin == 0) st.skin = 1;
		final String[] labels = {"Geser kiri/kanan", "Geser atas/bawah", "Zoom", "Opasiti", "Blur", "Padding kiri", "Padding atas", "Padding kanan", "Padding bawah", "Terang tombol", "Tembus gelap", "Terang gambar", "Area: 0 semua / 1 panel tombol"};
		final int[] min = {-100, -100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, max = {100, 100, 400, 100, 100, 45, 45, 45, 45, 80, 60, 100, 1};
		final int[] backup = st.skinP.clone();
		final android.widget.FrameLayout layer = new android.widget.FrameLayout(this);
		final android.view.ScaleGestureDetector sgd = new android.view.ScaleGestureDetector(this, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
			@Override public boolean onScale(android.view.ScaleGestureDetector d) {
				st.skinP[2] = Math.max(100, Math.min(400, Math.round(st.skinP[2] * d.getScaleFactor())));
				requestDraw();
				return true;
			}
		});
		layer.setOnTouchListener(new android.view.View.OnTouchListener() {
			float lx, ly; int lastN;
			@Override public boolean onTouch(android.view.View v, android.view.MotionEvent e) {
				sgd.onTouchEvent(e);
				int n = e.getPointerCount();
				if (n == 1 && e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && lastN == 1) {
					int W = Math.max(1, layer.getWidth()), H = Math.max(1, layer.getHeight());
					st.skinP[0] = Math.max(-100, Math.min(100, st.skinP[0] + Math.round((e.getX() - lx) * 200f / W)));
					st.skinP[1] = Math.max(-100, Math.min(100, st.skinP[1] + Math.round((e.getY() - ly) * 200f / H)));
					requestDraw();
				}
				lx = e.getX(); ly = e.getY(); lastN = n;
				if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) lastN = 0;
				return true;
			}
		});
		final android.widget.LinearLayout panel = new android.widget.LinearLayout(this);
		panel.setOrientation(android.widget.LinearLayout.VERTICAL);
		panel.setBackgroundColor(0xCC000000);
		panel.setPadding(24, 10, 24, 10);
		final int[] cur = {0};
		final android.widget.TextView tv = new android.widget.TextView(this);
		tv.setTextColor(0xFFFFFFFF);
		final android.widget.SeekBar sb = new android.widget.SeekBar(this);
		final Runnable sync = () -> {
			int i = cur[0];
			tv.setText(labels[i] + ": " + st.skinP[i] + "   (seret gambar = geser, 2 jari = zoom)");
			sb.setOnSeekBarChangeListener(null);
			sb.setMax(max[i] - min[i]);
			sb.setProgress(st.skinP[i] - min[i]);
			sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
				@Override public void onProgressChanged(android.widget.SeekBar b, int v, boolean user) {
					st.skinP[cur[0]] = v + min[cur[0]];
					tv.setText(labels[cur[0]] + ": " + st.skinP[cur[0]] + "   (seret gambar = geser, 2 jari = zoom)");
					if (user) requestDraw();
				}
				@Override public void onStartTrackingTouch(android.widget.SeekBar b) { }
				@Override public void onStopTrackingTouch(android.widget.SeekBar b) { requestDraw(); }
			});
		};
		android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
		android.widget.LinearLayout chips = new android.widget.LinearLayout(this);
		for (int i = 0; i < labels.length; i++) {
			final int idx = i;
			android.widget.Button bt = new android.widget.Button(this);
			bt.setText(labels[i]);
			bt.setAllCaps(false);
			bt.setTextSize(12);
			bt.setMinHeight(0); bt.setMinimumHeight(0);
			bt.setOnClickListener(v -> { cur[0] = idx; sync.run(); });
			chips.addView(bt);
		}
		hs.addView(chips);
		android.widget.LinearLayout row = new android.widget.LinearLayout(this);
		final Runnable close = () -> { ((android.view.ViewGroup) layer.getParent()).removeView(layer); adjustUi = null; paused = false; requestDraw(); };
		android.widget.Button ok = new android.widget.Button(this); ok.setText("Simpan");
		ok.setOnClickListener(v -> { st.save(); close.run(); });
		android.widget.Button reset = new android.widget.Button(this); reset.setText("Reset");
		reset.setOnClickListener(v -> { System.arraycopy(GameSkin.DEFAULTS, 0, st.skinP, 0, st.skinP.length); sync.run(); requestDraw(); });
		android.widget.Button cancel = new android.widget.Button(this); cancel.setText("Batal");
		cancel.setOnClickListener(v -> { System.arraycopy(backup, 0, st.skinP, 0, backup.length); close.run(); });
		for (android.widget.Button bb : new android.widget.Button[] {ok, reset, cancel}) {
			bb.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			row.addView(bb);
		}
		panel.addView(tv); panel.addView(sb); panel.addView(hs); panel.addView(row);
		android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM);
		layer.addView(panel, lp);
		sync.run();
		rootView.addView(layer, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		adjustUi = layer;
		requestDraw();
	}

	/** Lets the user choose which image of the game is used as the backdrop. */
	private void showSkinPicker() {
		paused = true;
		final java.util.List<GameSkin.Cand> list = GameSkin.candidates(new File(appPath, "res.jar"));
		String[] names = new String[list.size() + 2];
		names[0] = "Otomatis (pilihan terbaik)";
		names[1] = "Pilih gambar sendiri dari HP…";
		for (int i = 0; i < list.size(); i++) names[i + 2] = list.get(i).toString();
		EngineTheme.builder(this).setTitle("Pilih gambar latar (" + list.size() + " gambar)")
				.setItems(names, (d, which) -> {
					if (which == 1) {
						android.content.Intent gi = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(android.content.Intent.CATEGORY_OPENABLE);
						paused = true;
						startActivityForResult(gi, REQ_SKIN);
						return;
					}
					settings.skinImg = which == 0 ? "" : list.get(which - 2).name;
					if (settings.skin == 0) settings.skin = 1;
					settings.save();
					skinKey = "";
					paused = false;
					requestDraw();
				})
				.setPositiveButton("Atur posisi/opasiti/padding", (d, w) -> showSkinAdjust())
				.setNeutralButton("Matikan latar", (d, w) -> { settings.skin = 0; settings.save(); skinBmp = null; skinKey = ""; controls.setButtonSkin(null); paused = false; requestDraw(); })
				.setNegativeButton("Batal", (d, w) -> paused = false).setOnCancelListener(d -> paused = false).show();
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);
		PlatformServices.onPermResult(requestCode);
	}

	private void loadEnginePrefs() {
		settings = new EngineSettings(this, appPath);
		gameW = settings.w; gameH = settings.h;
		controls.setGameSize(gameW, gameH);
		controls.setLayout(settings.layout);
		applySettings(settings);
	}

	private void showSettings() {
		paused = true;
		EngineSettings.show(this, appPath, title, false, (s, sizeChanged) -> {
			settings = s;
			applySettings(s);
			if (sizeChanged) recreate(); else paused = false;
		}, () -> paused = false);
	}

	private ru.playsoftware.j2meloader.engine.text.CheatManager cheatMgr;

	private ru.playsoftware.j2meloader.engine.text.CheatManager cheats() {
		if (cheatMgr == null) cheatMgr = new ru.playsoftware.j2meloader.engine.text.CheatManager(this, appPath);
		return cheatMgr;
	}

	/** Lists the cheat/debug switches found inside the game; ticking one turns it on in the running game. */
	private void showBuiltinCheats() {
		paused = true;
		final android.app.ProgressDialog pd = android.app.ProgressDialog.show(this, "Cheat bawaan game", "Mencari di dalam game…", true, false);
		new Thread(() -> {
			final java.util.List<ru.playsoftware.j2meloader.engine.text.CheatScanner.Cheat> list = cheats().list();
			final java.util.List<ru.playsoftware.j2meloader.engine.text.CheatScanner.Combo> combos = cheats().combos();
			runOnUiThread(() -> {
				pd.dismiss();
				if (list.isEmpty() && combos.isEmpty()) {
					EngineTheme.builder(this).setTitle("Cheat bawaan game")
							.setMessage("Tidak ditemukan saklar cheat/debug maupun urutan tombol cheat di dalam game ini. Pencarian membaca teks, penanda, dan urutan tombol di kode game; cheat yang disusun dengan cara lain tidak terdeteksi.")
							.setPositiveButton("OK", (d, w) -> paused = false).setOnCancelListener(d -> paused = false).show();
					return;
				}
				if (list.isEmpty()) { showCombos(combos); return; }
				String[] names = new String[list.size()];
				boolean[] checked = new boolean[list.size()];
				for (int i = 0; i < names.length; i++) {
					ru.playsoftware.j2meloader.engine.text.CheatScanner.Cheat c = list.get(i);
					names[i] = "\"" + c.label + "\"  [" + c.id() + (c.on == 1 ? "" : " = 0") + "]";
					checked[i] = cheats().isOn(c);
				}
				android.app.AlertDialog.Builder b = EngineTheme.builder(this).setTitle("Cheat bawaan game (" + list.size() + ")")
						.setMultiChoiceItems(names, checked, (d, which, isChecked) -> { cheats().set(list.get(which), isChecked); cheats().push(handle); })
						.setPositiveButton("Tutup", (d, w) -> paused = false).setOnCancelListener(d -> paused = false);
				if (!combos.isEmpty()) b.setNeutralButton("Kombinasi tombol (" + combos.size() + ")", (d, w) -> showCombos(combos));
				b.show();
			});
		}, "CheatScan").start();
	}

	/** Key sequences found in the game's code; a tap types the sequence into the game. */
	private void showCombos(java.util.List<ru.playsoftware.j2meloader.engine.text.CheatScanner.Combo> combos) {
		paused = true;
		String[] names = new String[combos.size()];
		for (int i = 0; i < names.length; i++) names[i] = combos.get(i).text() + "\n" + combos.get(i).where;
		EngineTheme.builder(this).setTitle("Kandidat kombinasi tombol (" + combos.size() + ") - ketuk untuk mengetik")
				.setItems(names, (d, which) -> {
					paused = false;
					typeKeys(combos.get(which).keys);
				})
				.setPositiveButton("Tutup", (d, w) -> paused = false).setOnCancelListener(d -> paused = false).show();
	}

	private void typeKeys(int[] keys) {
		final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
		for (int i = 0; i < keys.length; i++) {
			final int k = keys[i];
			h.postDelayed(() -> onKey(0, k), 600 + i * 350L);
			h.postDelayed(() -> onKey(1, k), 600 + i * 350L + 150);
		}
		toastUi("Mengetik kombinasi… (" + keys.length + " tombol). Kombinasi hanya bekerja di layar tempat game memintanya.");
	}

	/** Translates the standard key codes into the codes of another phone brand (games check the codes of their own phone). */
	private int mapProfile(int c) {
		int m = settings == null ? 0 : settings.keyMode;
		switch (m) {
			case 1:   // Motorola
				if (c == -5) return -20; if (c == -6) return -21; if (c == -7) return -22; return c;
			case 2:   // Siemens
				if (c == -1) return -59; if (c == -2) return -60; if (c == -3) return -61; if (c == -4) return -62;
				if (c == -5) return -26; if (c == -6) return -1; if (c == -7) return -4; return c;
			case 3:   // Sharp / old LG
				if (c == -6) return -21; if (c == -7) return -22; return c;
			default: return c;
		}
	}

	private void toggleKeypad() {
		boolean hide = !controls.isKeypadHidden();
		settings.keypad = hide ? 2 : 1;
		settings.save();
		controls.setKeypadHidden(hide);
		toastUi(hide ? "Tombol disembunyikan (tombol MENU kecil di pojok kiri atas)" : "Tombol ditampilkan");
	}

	private void showMenu() {
		paused = true;
		String[] items = {"Save state", "Load state", "Rewind 5 s", "Rewind 15 s",
				"Speed: " + speed + "x (tap = next, 0.5x-4x)", "Pengaturan layar & interpreter", "Live log", "Edit tombol",
				"Pencarian memori (cheat)", "Tema warna", "Editor teks (dump/terjemah)", "Cheat bawaan game", "Latar gambar game", controls.isKeypadHidden() ? "Tampilkan tombol (keypad)" : "Sembunyikan tombol (game layar sentuh)", "Exit"};
		EngineTheme.builder(this)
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
						case 7: startEdit(); return;
						case 8: showMemory(); return;
						case 9: pickTheme(); return;
						case 10: harvestText(); ru.playsoftware.j2meloader.engine.text.TextEditorActivity.detectedCols = NativeEngine.nDetectedCols(handle); ru.playsoftware.j2meloader.engine.text.TextEditorActivity.start(this, appPath, title); return;
						case 11: showBuiltinCheats(); return;
						case 12: showSkinPicker(); return;
						case 13: toggleKeypad(); break;
						case 14: finish(); break;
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
			}

			@Override
			public void onLoad(int slot) {
				tasks.add(() -> loadSlot(slot));
			}
		}, () -> paused = false);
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
		if (glView != null) glView.onPause();
		harvestText();
		super.onPause();
	}

	@Override
	protected void onResume() {
		super.onResume();
		if (glView != null) glView.onResume();
		textReload = true;
		host.pauseAudio(false);
		paused = false;
		requestDraw();
	}

	@Override
	protected void onDestroy() {
		running = false;
		keyExec.shutdownNow();
		SaveStateManager.setSubdir("");
		super.onDestroy();
	}
}

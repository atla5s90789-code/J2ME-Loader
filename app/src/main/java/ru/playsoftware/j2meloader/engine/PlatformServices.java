package ru.playsoftware.j2meloader.engine;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.StatFs;
import android.telephony.SmsManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Phone features for games: files (JSR-75), GPS (JSR-179), camera and microphone (JSR-135), SMS (JSR-120) and
 * Bluetooth (JSR-82). The engine calls {@link #call} with an operation name; replies start with a status byte:
 * 0 = ok, 1 = error (text follows), 2 = still pending (the game polls again, other game threads keep running).
 */
final class PlatformServices {
	private static final int REQ = 7311;
	private static volatile CountDownLatch permLatch;
	private final EngineHost host;
	private final java.util.concurrent.ConcurrentHashMap<String, Res> pend = new java.util.concurrent.ConcurrentHashMap<>();

	private static final class Res { volatile boolean done; volatile byte[] reply; }

	PlatformServices(EngineHost host) { this.host = host; }

	static void onPermResult(int code) {
		CountDownLatch l = permLatch;
		if (code == REQ && l != null) l.countDown();
	}

	// ---- reply helpers --------------------------------------------------------------------
	private static byte[] ok() { return new byte[]{0}; }

	private static byte[] ok(byte[] payload) {
		byte[] r = new byte[payload.length + 1];
		System.arraycopy(payload, 0, r, 1, payload.length);
		return r;
	}

	private static byte[] err(String m) {
		byte[] t = (m == null ? "error" : m).getBytes();
		byte[] r = new byte[t.length + 1];
		r[0] = 1;
		System.arraycopy(t, 0, r, 1, t.length);
		return r;
	}

	private interface Work { byte[] run() throws Exception; }

	/** Runs slow work on a background thread; the first calls answer "pending", the one after completion answers with the result. */
	private byte[] async(String key, Work w) {
		Res r = pend.get(key);
		if (r == null) {
			final Res nr = new Res();
			if (pend.putIfAbsent(key, nr) == null) {
				new Thread(() -> {
					try { nr.reply = w.run(); } catch (Throwable t) { nr.reply = err(t.getMessage() != null ? t.getMessage() : t.toString()); }
					nr.done = true;
				}, "platform-" + key).start();
			}
			r = pend.get(key);
			if (r == null) return new byte[]{2};
		}
		if (!r.done) return new byte[]{2};
		pend.remove(key);
		return r.reply;
	}

	private static DataInputStream in(byte[] b) { return new DataInputStream(new ByteArrayInputStream(b == null ? new byte[0] : b)); }

	private static final class Out {
		final ByteArrayOutputStream bo = new ByteArrayOutputStream();
		final DataOutputStream o = new DataOutputStream(bo);
		byte[] done() { return ok(bo.toByteArray()); }
	}

	// ---- permissions ----------------------------------------------------------------------
	private boolean ensure(String... perms) {
		final Activity a = host.activity;
		if (a == null) return false;
		if (Build.VERSION.SDK_INT < 23) return true;
		final List<String> need = new ArrayList<>();
		for (String p : perms) if (a.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
		if (need.isEmpty()) return true;
		synchronized (PlatformServices.class) {
			permLatch = new CountDownLatch(1);
			a.runOnUiThread(() -> a.requestPermissions(need.toArray(new String[0]), REQ));
			try { permLatch.await(120, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
		}
		for (String p : perms) if (a.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
		return true;
	}

	private Context ctx() {
		Activity a = host.activity;
		return a != null ? a.getApplicationContext() : null;
	}

	// ---- dispatcher -----------------------------------------------------------------------
	byte[] call(String op, byte[] data) {
		try {
			DataInputStream d = in(data);
			switch (op) {
				case "ping": return ok();
				case "touch.used": { Runnable r = host.onTouchGame; if (r != null) r.run(); return ok(); }
				case "a.dur": { Out o = new Out(); o.o.writeInt(host.audioDuration(d.readInt())); return o.done(); }
				case "a.pos": { Out o = new Out(); o.o.writeInt(host.audioPosition(d.readInt())); return o.done(); }
				case "a.seek": { int h = d.readInt(), ms = d.readInt(); host.audioSeek(h, ms); return ok(); }
				default:
			}
			if (op.startsWith("file.")) return file(op, d);
			if (op.startsWith("loc.")) return location(op, d);
			if (op.startsWith("cam.")) return camera(op, d);
			if (op.startsWith("rec.")) return record(op, d);
			if (op.startsWith("sms.")) return sms(op, d);
			if (op.startsWith("bt.")) return bluetooth(op, d);
			return null;
		} catch (Throwable t) {
			return err(t.getMessage() != null ? t.getMessage() : t.toString());
		}
	}

	// ---- files (JSR-75) -------------------------------------------------------------------
	private File base;

	private File base() throws IOException {
		if (base == null) {
			Context c = ctx();
			if (c == null) throw new IOException("no context");
			File ext = c.getExternalFilesDir(null);
			File b = new File(ext != null ? ext : c.getFilesDir(), "j2me_fs");
			b.mkdirs();
			for (String n : new String[]{"Photos", "Videos", "Graphics", "Tones", "Music", "Recordings", "private"}) new File(b, n).mkdirs();
			base = b;
		}
		return base;
	}

	private File resolve(String path) throws IOException {
		String p = path == null ? "" : path;
		while (p.startsWith("/")) p = p.substring(1);
		int s = p.indexOf('/');
		String rest = s < 0 ? "" : p.substring(s + 1);   // first segment is the root name ("root1")
		File f = new File(base(), rest);
		String bc = base().getCanonicalPath(), fc = f.getCanonicalPath();
		if (!(fc.equals(bc) || fc.startsWith(bc + File.separator))) throw new IOException("path outside the storage root");
		return f;
	}

	private byte[] file(String op, DataInputStream d) throws IOException {
		switch (op) {
			case "file.stat": {
				File f = resolve(d.readUTF());
				Out o = new Out();
				boolean ex = f.exists();
				o.o.writeByte(ex ? 1 : 0);
				if (ex) { o.o.writeByte(f.isDirectory() ? 1 : 0); o.o.writeLong(f.length()); o.o.writeLong(f.lastModified()); }
				return o.done();
			}
			case "file.list": {
				File f = resolve(d.readUTF());
				File[] l = f.listFiles();
				if (l == null) return err("not a directory");
				java.util.Arrays.sort(l);
				Out o = new Out();
				o.o.writeInt(l.length);
				for (File c : l) o.o.writeUTF(c.getName() + (c.isDirectory() ? "/" : ""));
				return o.done();
			}
			case "file.read": {
				File f = resolve(d.readUTF());
				long off = d.readLong();
				int len = d.readInt();
				try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
					if (off >= r.length()) return ok(new byte[0]);
					r.seek(off);
					byte[] b = new byte[(int) Math.min(len, r.length() - off)];
					r.readFully(b);
					return ok(b);
				}
			}
			case "file.write": {
				File f = resolve(d.readUTF());
				long off = d.readLong();
				int len = d.readInt();
				byte[] b = new byte[len];
				d.readFully(b);
				try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
					r.seek(off);
					r.write(b);
				}
				return ok();
			}
			case "file.create": {
				File f = resolve(d.readUTF());
				File p = f.getParentFile();
				if (p != null) p.mkdirs();
				if (f.exists()) return err("file exists");
				if (!f.createNewFile()) return err("cannot create file");
				return ok();
			}
			case "file.mkdir": {
				File f = resolve(d.readUTF());
				if (!f.isDirectory() && !f.mkdirs()) return err("cannot create directory");
				return ok();
			}
			case "file.delete": {
				File f = resolve(d.readUTF());
				if (!f.exists()) return err("file not found");
				if (!f.delete()) return err("cannot delete (directory not empty?)");
				return ok();
			}
			case "file.rename": {
				File f = resolve(d.readUTF());
				String nn = d.readUTF();
				if (nn.contains("/") || nn.contains("..")) return err("bad name");
				if (!f.renameTo(new File(f.getParentFile(), nn))) return err("cannot rename");
				return ok();
			}
			case "file.truncate": {
				File f = resolve(d.readUTF());
				long n = d.readLong();
				try (RandomAccessFile r = new RandomAccessFile(f, "rw")) { r.setLength(n); }
				return ok();
			}
			case "file.space": {
				StatFs fs = new StatFs(base().getAbsolutePath());
				Out o = new Out();
				o.o.writeLong(fs.getTotalBytes());
				o.o.writeLong(fs.getAvailableBytes());
				return o.done();
			}
			default: return null;
		}
	}

	// ---- location (JSR-179) ---------------------------------------------------------------
	private byte[] location(String op, DataInputStream d) throws IOException {
		final Context c = ctx();
		if (c == null) return err("no context");
		final LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
		if (lm == null) return err("no location service");
		if (op.equals("loc.state")) {
			Out o = new Out();
			boolean on = false;
			try { on = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER); } catch (Throwable ignored) { }
			o.o.writeInt(on ? 1 : 3);
			return o.done();
		}
		if (!op.equals("loc.get")) return null;
		final int timeout = d.readInt();
		return async("loc.get", () -> {
			if (!ensure("android.permission.ACCESS_FINE_LOCATION")) return err("izin lokasi ditolak");
			final Location[] got = new Location[1];
			final CountDownLatch latch = new CountDownLatch(1);
			String prov = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER
					: lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : null;
			Location last = null;
			for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
				try {
					Location l = lm.getLastKnownLocation(p);
					if (l != null && (last == null || l.getTime() > last.getTime())) last = l;
				} catch (Throwable ignored) { }
			}
			if (last != null && System.currentTimeMillis() - last.getTime() < 20000) return packLocation(last);
			if (prov != null) {
				final LocationListener ll = new LocationListener() {
					@Override public void onLocationChanged(Location l) { got[0] = l; latch.countDown(); }
					@Override public void onStatusChanged(String p, int s, Bundle e) { }
					@Override public void onProviderEnabled(String p) { }
					@Override public void onProviderDisabled(String p) { }
				};
				final String pv = prov;
				final Activity a = host.activity;
				if (a != null) a.runOnUiThread(() -> { try { lm.requestSingleUpdate(pv, ll, Looper.getMainLooper()); } catch (Throwable ignored) { latch.countDown(); } });
				try { latch.await(Math.max(5, timeout), TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
				if (a != null) a.runOnUiThread(() -> { try { lm.removeUpdates(ll); } catch (Throwable ignored) { } });
			}
			Location res = got[0] != null ? got[0] : last;
			if (res == null) return err("lokasi tidak tersedia (nyalakan GPS)");
			return packLocation(res);
		});
	}

	private static byte[] packLocation(Location l) throws IOException {
		Out o = new Out();
		o.o.writeByte(1);
		o.o.writeDouble(l.getLatitude());
		o.o.writeDouble(l.getLongitude());
		o.o.writeDouble(l.hasAltitude() ? l.getAltitude() : Double.NaN);
		o.o.writeFloat(l.hasAccuracy() ? l.getAccuracy() : Float.NaN);
		o.o.writeFloat(Float.NaN);
		o.o.writeFloat(l.hasSpeed() ? l.getSpeed() : Float.NaN);
		o.o.writeFloat(l.hasBearing() ? l.getBearing() : Float.NaN);
		o.o.writeLong(l.getTime());
		return o.done();
	}

	// ---- camera (JSR-135 capture://video) ---------------------------------------------------
	private Camera cam;
	private SurfaceTexture camTex;
	private volatile byte[] nv21;
	private int pw, ph, rot;

	private byte[] camera(String op, DataInputStream d) throws IOException {
		switch (op) {
			case "cam.open":
				return async("cam.open", () -> {
					if (!ensure("android.permission.CAMERA")) return err("izin kamera ditolak");
					synchronized (this) {
						if (cam != null) { try { cam.release(); } catch (Throwable ignored) { } cam = null; }
						Camera.CameraInfo info = new Camera.CameraInfo();
						int id = 0;
						for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
							Camera.getCameraInfo(i, info);
							if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) { id = i; break; }
						}
						Camera.getCameraInfo(id, info);
						cam = Camera.open(id);
						Camera.Parameters p = cam.getParameters();
						Camera.Size best = null;
						for (Camera.Size s : p.getSupportedPreviewSizes()) {
							if (best == null || Math.abs(s.width * s.height - 640 * 480) < Math.abs(best.width * best.height - 640 * 480)) best = s;
						}
						if (best != null) p.setPreviewSize(best.width, best.height);
						List<String> fm = p.getSupportedFocusModes();
						if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
						cam.setParameters(p);
						Camera.Size cs = cam.getParameters().getPreviewSize();
						pw = cs.width; ph = cs.height;
						int disp = 0;
						Activity a = host.activity;
						if (a != null) {
							int r = a.getWindowManager().getDefaultDisplay().getRotation();
							disp = r == 1 ? 90 : r == 2 ? 180 : r == 3 ? 270 : 0;
						}
						rot = (info.orientation - disp + 360) % 360;
						camTex = new SurfaceTexture(11);
						cam.setPreviewTexture(camTex);
						cam.setPreviewCallback((data, c) -> nv21 = data);
					}
					Out o = new Out();
					o.o.writeInt(rot % 180 == 0 ? pw : ph);
					o.o.writeInt(rot % 180 == 0 ? ph : pw);
					return o.done();
				});
			case "cam.start":
				synchronized (this) { if (cam == null) return err("kamera belum dibuka"); cam.startPreview(); }
				return ok();
			case "cam.stop":
				synchronized (this) { if (cam != null) { try { cam.stopPreview(); } catch (Throwable ignored) { } } }
				return ok();
			case "cam.close":
				synchronized (this) {
					if (cam != null) { try { cam.setPreviewCallback(null); cam.stopPreview(); } catch (Throwable ignored) { } try { cam.release(); } catch (Throwable ignored) { } cam = null; }
					if (camTex != null) { camTex.release(); camTex = null; }
					nv21 = null;
				}
				return ok();
			case "cam.frame": {
				int w = d.readInt(), h = d.readInt();
				byte[] f = nv21;
				if (f == null || w < 1 || h < 1 || w * (long) h > 1000000) return ok(new byte[0]);
				int[] px = yuv(f, w, h);
				ByteBuffer bb = ByteBuffer.allocate(px.length * 4).order(ByteOrder.nativeOrder());
				bb.asIntBuffer().put(px);
				return ok(bb.array());
			}
			case "cam.snap": {
				boolean png = d.readInt() != 0;
				int w = d.readInt(), h = d.readInt();
				byte[] f = nv21;
				if (f == null) return err("belum ada gambar dari kamera");
				int rw = rot % 180 == 0 ? pw : ph, rh = rot % 180 == 0 ? ph : pw;
				if (w <= 0 || h <= 0) { w = rw; h = rh; }
				int[] px = yuv(f, w, h);
				Bitmap bm = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
				ByteArrayOutputStream bo = new ByteArrayOutputStream();
				bm.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 90, bo);
				bm.recycle();
				return ok(bo.toByteArray());
			}
			default: return null;
		}
	}

	/** NV21 preview frame -> ARGB of size w*h, rotated by the camera orientation (nearest-neighbour scaling). */
	private int[] yuv(byte[] f, int w, int h) {
		int sw = pw, sh = ph, rw = rot % 180 == 0 ? sw : sh, rh = rot % 180 == 0 ? sh : sw;
		int[] out = new int[w * h];
		int fs = sw * sh;
		if (f.length < fs * 3 / 2) return out;
		for (int y = 0; y < h; y++) {
			int ry = (int) ((long) y * rh / h);
			for (int x = 0; x < w; x++) {
				int rx = (int) ((long) x * rw / w), sx, sy;
				switch (rot) {
					case 90: sx = ry; sy = sh - 1 - rx; break;
					case 180: sx = sw - 1 - rx; sy = sh - 1 - ry; break;
					case 270: sx = sw - 1 - ry; sy = rx; break;
					default: sx = rx; sy = ry;
				}
				int yy = f[sy * sw + sx] & 0xFF;
				int uv = fs + (sy >> 1) * sw + (sx & ~1);
				int v = (f[uv] & 0xFF) - 128, u = (f[uv + 1] & 0xFF) - 128;
				int r = yy + (int) (1.402f * v), g = yy - (int) (0.344f * u + 0.714f * v), b = yy + (int) (1.772f * u);
				r = r < 0 ? 0 : Math.min(r, 255); g = g < 0 ? 0 : Math.min(g, 255); b = b < 0 ? 0 : Math.min(b, 255);
				out[y * w + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
			}
		}
		return out;
	}

	// ---- microphone (JSR-135 capture://audio) -----------------------------------------------
	private AudioRecord rec;
	private volatile boolean recording;
	private ByteArrayOutputStream recData;
	private Thread recThread;

	private byte[] record(String op, DataInputStream d) throws IOException {
		if (op.equals("rec.start")) {
			final int rate = d.readInt();
			return async("rec.start", () -> {
				if (!ensure("android.permission.RECORD_AUDIO")) return err("izin mikrofon ditolak");
				synchronized (this) {
					int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
					rec = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096));
					recData = new ByteArrayOutputStream();
					rec.startRecording();
					recording = true;
					final AudioRecord r = rec;
					final ByteArrayOutputStream bo = recData;
					recThread = new Thread(() -> {
						byte[] buf = new byte[2048];
						while (recording) {
							int n = r.read(buf, 0, buf.length);
							if (n > 0) synchronized (bo) { bo.write(buf, 0, n); }
							else if (n < 0) break;
						}
					}, "engine-rec");
					recThread.start();
				}
				return ok();
			});
		}
		if (op.equals("rec.stop")) {
			synchronized (this) {
				recording = false;
				if (rec == null) return ok(new byte[0]);
				try { rec.stop(); } catch (Throwable ignored) { }
				try { if (recThread != null) recThread.join(500); } catch (InterruptedException ignored) { }
				rec.release(); rec = null;
				byte[] r;
				synchronized (recData) { r = recData.toByteArray(); }
				return ok(r);
			}
		}
		return null;
	}

	// ---- SMS (JSR-120) ---------------------------------------------------------------------
	private byte[] sms(String op, DataInputStream d) throws IOException {
		if (!op.equals("sms.send")) return null;
		final String to = d.readUTF();
		final boolean bin = d.readByte() != 0;
		final int port = d.readInt();
		final String text;
		final byte[] bytes;
		if (bin) { int n = d.readInt(); bytes = new byte[n]; d.readFully(bytes); text = null; } else { text = d.readUTF(); bytes = null; }
		return async("sms.send", () -> {
			final Activity a = host.activity;
			if (a == null) return err("tidak ada layar aktif");
			final boolean[] yes = new boolean[1];
			final CountDownLatch latch = new CountDownLatch(1);
			final String shown = bin ? "(data biner, " + bytes.length + " byte)" : text;
			a.runOnUiThread(() -> new AlertDialog.Builder(a)
					.setTitle("Game ingin mengirim SMS")
					.setMessage("Ke: " + to + "\n\n" + shown + "\n\nPulsa / biaya operator bisa berlaku. Kirim?")
					.setPositiveButton("Kirim", (dl, w) -> { yes[0] = true; latch.countDown(); })
					.setNegativeButton("Batal", (dl, w) -> latch.countDown())
					.setOnCancelListener(dl -> latch.countDown())
					.show());
			try { latch.await(5, TimeUnit.MINUTES); } catch (InterruptedException ignored) { }
			if (!yes[0]) return err("SMS dibatalkan oleh pengguna");
			if (!ensure("android.permission.SEND_SMS")) return err("izin SMS ditolak");
			SmsManager sm = Build.VERSION.SDK_INT >= 31 ? a.getSystemService(SmsManager.class) : SmsManager.getDefault();
			if (bin) sm.sendDataMessage(to, null, (short) port, bytes, null, null);
			else {
				ArrayList<String> parts = sm.divideMessage(text);
				if (parts.size() > 1) sm.sendMultipartTextMessage(to, null, parts, null, null);
				else sm.sendTextMessage(to, null, text, null, null);
			}
			return ok();
		});
	}

	// ---- Bluetooth (JSR-82, RFCOMM over UUID) -------------------------------------------------
	private final HashMap<Integer, Object> bt = new HashMap<>();   // handle -> BluetoothSocket / BluetoothServerSocket
	private int btNext = 1;

	private static String colon(String a) {
		if (a.indexOf(':') >= 0 || a.length() != 12) return a.toUpperCase();
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < 12; i += 2) { if (i > 0) b.append(':'); b.append(a, i, i + 2); }
		return b.toString().toUpperCase();
	}

	private static UUID uuid(String s) {
		return UUID.fromString(s.substring(0, 8) + "-" + s.substring(8, 12) + "-" + s.substring(12, 16) + "-" + s.substring(16, 20) + "-" + s.substring(20));
	}

	private boolean btPerms() {
		if (Build.VERSION.SDK_INT >= 31) return ensure("android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_SCAN");
		return ensure("android.permission.ACCESS_FINE_LOCATION");
	}

	private android.bluetooth.BluetoothAdapter btAdapter() throws IOException {
		android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
		if (ad == null) throw new IOException("perangkat tidak punya Bluetooth");
		if (!ad.isEnabled()) throw new IOException("Bluetooth mati - nyalakan dulu");
		return ad;
	}

	private static void devEntry(Out o, android.bluetooth.BluetoothDevice dv) throws IOException {
		String n = dv.getName();
		o.o.writeUTF(dv.getAddress().replace(":", ""));
		o.o.writeUTF(n == null ? dv.getAddress() : n);
		int c = 0;
		try { if (dv.getBluetoothClass() != null) c = dv.getBluetoothClass().getDeviceClass(); } catch (Throwable ignored) { }
		o.o.writeInt(c);
	}

	@SuppressWarnings("MissingPermission")
	private byte[] bluetooth(String op, DataInputStream d) throws IOException {
		switch (op) {
			case "bt.info":
				return async("bt.info", () -> {
					if (!btPerms()) return err("izin Bluetooth ditolak");
					android.bluetooth.BluetoothAdapter ad = btAdapter();
					Out o = new Out();
					String n = ad.getName();
					o.o.writeUTF(n == null ? "Android" : n);
					o.o.writeUTF(ad.getAddress() == null ? "02:00:00:00:00:00" : ad.getAddress());
					return o.done();
				});
			case "bt.paired":
				return async("bt.paired", () -> {
					if (!btPerms()) return err("izin Bluetooth ditolak");
					java.util.Set<android.bluetooth.BluetoothDevice> s = btAdapter().getBondedDevices();
					Out o = new Out();
					o.o.writeInt(s.size());
					for (android.bluetooth.BluetoothDevice dv : s) devEntry(o, dv);
					return o.done();
				});
			case "bt.discover":
				return async("bt.discover", () -> {
					if (!btPerms()) return err("izin Bluetooth ditolak");
					final android.bluetooth.BluetoothAdapter ad = btAdapter();
					final Context c = ctx();
					final List<android.bluetooth.BluetoothDevice> found = new ArrayList<>();
					final CountDownLatch fin = new CountDownLatch(1);
					BroadcastReceiver rc = new BroadcastReceiver() {
						@Override public void onReceive(Context cx, Intent in) {
							if (android.bluetooth.BluetoothDevice.ACTION_FOUND.equals(in.getAction())) {
								android.bluetooth.BluetoothDevice dv = in.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE);
								if (dv != null) synchronized (found) { if (!found.contains(dv)) found.add(dv); }
							} else fin.countDown();
						}
					};
					IntentFilter f = new IntentFilter(android.bluetooth.BluetoothDevice.ACTION_FOUND);
					f.addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
					c.registerReceiver(rc, f);
					try {
						ad.startDiscovery();
						fin.await(20, TimeUnit.SECONDS);
					} finally {
						try { ad.cancelDiscovery(); } catch (Throwable ignored) { }
						c.unregisterReceiver(rc);
					}
					Out o = new Out();
					synchronized (found) {
						o.o.writeInt(found.size());
						for (android.bluetooth.BluetoothDevice dv : found) devEntry(o, dv);
					}
					return o.done();
				});
			case "bt.connect": {
				final String addr = colon(d.readUTF()), uu = d.readUTF();
				return async("bt.connect", () -> {
					if (!btPerms()) return err("izin Bluetooth ditolak");
					android.bluetooth.BluetoothAdapter ad = btAdapter();
					try { ad.cancelDiscovery(); } catch (Throwable ignored) { }
					android.bluetooth.BluetoothSocket s = ad.getRemoteDevice(addr).createRfcommSocketToServiceRecord(uuid(uu));
					s.connect();
					int h;
					synchronized (bt) { h = btNext++; bt.put(h, s); }
					Out o = new Out();
					o.o.writeInt(h);
					return o.done();
				});
			}
			case "bt.listen": {
				final String uu = d.readUTF(), name = d.readUTF();
				return async("bt.listen", () -> {
					if (!btPerms()) return err("izin Bluetooth ditolak");
					android.bluetooth.BluetoothServerSocket s = btAdapter().listenUsingRfcommWithServiceRecord(name.isEmpty() ? "J2ME" : name, uuid(uu));
					int h;
					synchronized (bt) { h = btNext++; bt.put(h, s); }
					Out o = new Out();
					o.o.writeInt(h);
					return o.done();
				});
			}
			case "bt.accept": {
				final int h = d.readInt();
				return async("bt.accept:" + h, () -> {
					Object s;
					synchronized (bt) { s = bt.get(h); }
					if (!(s instanceof android.bluetooth.BluetoothServerSocket)) return err("bukan soket server");
					android.bluetooth.BluetoothSocket c = ((android.bluetooth.BluetoothServerSocket) s).accept();
					int ch;
					synchronized (bt) { ch = btNext++; bt.put(ch, c); }
					Out o = new Out();
					o.o.writeInt(ch);
					o.o.writeUTF(c.getRemoteDevice().getAddress().replace(":", ""));
					return o.done();
				});
			}
			case "bt.read": {
				final int h = d.readInt(), max = d.readInt();
				return async("bt.read:" + h, () -> {
					Object s;
					synchronized (bt) { s = bt.get(h); }
					if (!(s instanceof android.bluetooth.BluetoothSocket)) return err("koneksi tertutup");
					byte[] b = new byte[Math.max(1, Math.min(max, 8192))];
					int n;
					try { n = ((android.bluetooth.BluetoothSocket) s).getInputStream().read(b); } catch (IOException e) { n = -1; }
					return ok(n <= 0 ? new byte[0] : java.util.Arrays.copyOf(b, n));
				});
			}
			case "bt.write": {
				int h = d.readInt(), n = d.readInt();
				byte[] b = new byte[n];
				d.readFully(b);
				Object s;
				synchronized (bt) { s = bt.get(h); }
				if (!(s instanceof android.bluetooth.BluetoothSocket)) return err("koneksi tertutup");
				OutputStream os = ((android.bluetooth.BluetoothSocket) s).getOutputStream();
				os.write(b);
				os.flush();
				return ok();
			}
			case "bt.avail": {
				int h = d.readInt();
				Object s;
				synchronized (bt) { s = bt.get(h); }
				Out o = new Out();
				int a = 0;
				if (s instanceof android.bluetooth.BluetoothSocket) { try { a = ((android.bluetooth.BluetoothSocket) s).getInputStream().available(); } catch (IOException ignored) { } }
				o.o.writeInt(a);
				return o.done();
			}
			case "bt.close": {
				int h = d.readInt();
				Object s;
				synchronized (bt) { s = bt.remove(h); }
				try {
					if (s instanceof android.bluetooth.BluetoothSocket) ((android.bluetooth.BluetoothSocket) s).close();
					else if (s instanceof android.bluetooth.BluetoothServerSocket) ((android.bluetooth.BluetoothServerSocket) s).close();
				} catch (IOException ignored) { }
				return ok();
			}
			default: return null;
		}
	}
}

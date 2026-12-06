package ru.playsoftware.j2meloader.savestate;

import android.graphics.Bitmap;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import ru.playsoftware.j2meloader.config.Config;

/**
 * Save states for J2ME games.
 * <p>
 * A J2ME game keeps its progress in RMS record stores (files in the app data dir). A state is a
 * snapshot of that directory plus a screenshot thumbnail. Loading restores the files and
 * restarts the game process so the game re-reads them. This is not a CPU/RAM snapshot like in
 * PPSSPP: the game resumes from whatever it had saved into RMS at that moment.
 */
public final class SaveStateManager {
	public static final int SLOTS = 8;
	private static final String PENDING = "pending_restore";

	private SaveStateManager() {
	}

	public static final class Slot {
		public final int index;
		public final File zip;
		public final File thumb;

		Slot(int index, File dir) {
			this.index = index;
			this.zip = new File(dir, "slot" + index + ".zip");
			this.thumb = new File(dir, "slot" + index + ".png");
		}

		public boolean exists() {
			return zip.isFile();
		}

		public long time() {
			return zip.lastModified();
		}
	}

	/** appPath is the path of the converted app dir, e.g. .../converted/appname. */
	public static File dataDir(String appPath) {
		File appDir = new File(appPath);
		return new File(appDir.getParentFile().getParent() + Config.MIDLET_DATA_DIR + appDir.getName());
	}

	private static volatile String subdir = "";

	/** Selects a sub-directory for states ("" = RMS snapshots, "engine" = new engine states). */
	public static void setSubdir(String s) {
		subdir = s == null ? "" : s;
	}

	public static File stateDir(String appPath) {
		File appDir = new File(appPath);
		File d = new File(appDir.getParentFile().getParent() + "/savestates/" + appDir.getName()
				+ (subdir.isEmpty() ? "" : "/" + subdir));
		//noinspection ResultOfMethodCallIgnored
		d.mkdirs();
		return d;
	}

	public static Slot slot(String appPath, int index) {
		return new Slot(index, stateDir(appPath));
	}

	public static void save(String appPath, int index, Bitmap screenshot) throws IOException {
		Slot s = slot(appPath, index);
		File data = dataDir(appPath);
		File tmp = new File(s.zip.getPath() + ".tmp");
		try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
			File[] files = data.listFiles();
			if (files != null) {
				byte[] buf = new byte[8192];
				for (File f : files) {
					if (!f.isFile()) continue;
					zos.putNextEntry(new ZipEntry(f.getName()));
					try (InputStream in = new FileInputStream(f)) {
						int n;
						while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
					}
					zos.closeEntry();
				}
			}
		}
		if (s.zip.exists() && !s.zip.delete()) throw new IOException("Can't replace old state");
		if (!tmp.renameTo(s.zip)) throw new IOException("Can't write state");
		if (screenshot != null) {
			int w = 320;
			int h = Math.max(1, screenshot.getHeight() * w / Math.max(1, screenshot.getWidth()));
			Bitmap scaled = Bitmap.createScaledBitmap(screenshot, w, h, true);
			try (OutputStream out = new FileOutputStream(s.thumb)) {
				scaled.compress(Bitmap.CompressFormat.PNG, 100, out);
			}
		}
	}

	public static void delete(String appPath, int index) {
		Slot s = slot(appPath, index);
		//noinspection ResultOfMethodCallIgnored
		s.zip.delete();
		//noinspection ResultOfMethodCallIgnored
		s.thumb.delete();
	}

	/** Marks a slot to be restored on next game launch (before any RMS access). */
	public static void requestRestore(String appPath, int index) throws IOException {
		File f = new File(stateDir(appPath), PENDING);
		try (OutputStream out = new FileOutputStream(f)) {
			out.write(Integer.toString(index).getBytes("UTF-8"));
		}
	}

	/** Called at game start before the MIDlet runs. @return true if a state was restored. */
	public static boolean applyPending(String appPath) {
		File marker = new File(stateDir(appPath), PENDING);
		if (!marker.isFile()) return false;
		int index;
		try (InputStream in = new FileInputStream(marker)) {
			byte[] b = new byte[16];
			int n = in.read(b);
			index = Integer.parseInt(new String(b, 0, Math.max(0, n), "UTF-8").trim());
		} catch (Exception e) {
			//noinspection ResultOfMethodCallIgnored
			marker.delete();
			return false;
		}
		//noinspection ResultOfMethodCallIgnored
		marker.delete();
		Slot s = slot(appPath, index);
		if (!s.exists()) return false;
		File data = dataDir(appPath);
		File[] old = data.listFiles();
		if (old != null) {
			for (File f : old) {
				//noinspection ResultOfMethodCallIgnored
				if (f.isFile()) f.delete();
			}
		}
		//noinspection ResultOfMethodCallIgnored
		data.mkdirs();
		try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(s.zip)))) {
			ZipEntry e;
			byte[] buf = new byte[8192];
			while ((e = zis.getNextEntry()) != null) {
				String name = new File(e.getName()).getName(); // no path traversal
				try (OutputStream out = new FileOutputStream(new File(data, name))) {
					int n;
					while ((n = zis.read(buf)) > 0) out.write(buf, 0, n);
				}
			}
			return true;
		} catch (IOException e) {
			android.util.Log.e("SaveState", "restore failed", e);
			return false;
		}
	}
}

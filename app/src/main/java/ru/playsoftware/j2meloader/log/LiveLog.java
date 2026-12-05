package ru.playsoftware.j2meloader.log;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Real-time log hub. Streams logcat of this app's UID (the emulator UI process also sees the
 * ":midlet" game process) into a ring buffer, mirrors it to a file and notifies live viewers.
 * In the game process only lines of the own PID are kept.
 */
public final class LiveLog {
	private static final String TAG = "LiveLog";
	private static final int MAX_LINES = 6000;
	private static final long MAX_FILE_BYTES = 3L * 1024 * 1024;
	private static final Pattern THREADTIME = Pattern.compile(
			"^(\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3})\\s+(\\d+)\\s+(\\d+)\\s+([VDIWEFA])\\s+(.*?)\\s*:\\s?(.*)$");

	public static final class Line {
		public final char level;
		public final String time;
		public final String tag;
		public final String text;
		public final int pid;

		Line(char level, String time, String tag, String text, int pid) {
			this.level = level;
			this.time = time;
			this.tag = tag;
			this.text = text;
			this.pid = pid;
		}

		public String format() {
			return time + " " + level + "/" + tag + ": " + text;
		}
	}

	public interface Listener {
		void onLines(List<Line> added);
	}

	private static LiveLog instance;

	public static synchronized LiveLog get() {
		if (instance == null) instance = new LiveLog();
		return instance;
	}

	private final ArrayList<Line> buffer = new ArrayList<>();
	private final ArrayList<Line> pending = new ArrayList<>();
	private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
	private final Handler main = new Handler(Looper.getMainLooper());
	private boolean started;
	private boolean flushScheduled;
	private File logFile;
	private PrintWriter writer;
	private long written;
	private File crashFile;

	private final Runnable flush = new Runnable() {
		@Override
		public void run() {
			ArrayList<Line> batch;
			synchronized (pending) {
				batch = new ArrayList<>(pending);
				pending.clear();
				flushScheduled = false;
			}
			if (batch.isEmpty()) return;
			for (Listener l : listeners) l.onLines(batch);
		}
	};

	private LiveLog() {
	}

	/** Starts streaming (idempotent). Call from Application.onCreate in every process. */
	public synchronized void start(Context context, boolean ownPidOnly) {
		if (started) return;
		started = true;
		File dir = new File(context.getFilesDir(), "logs");
		//noinspection ResultOfMethodCallIgnored
		dir.mkdirs();
		logFile = new File(dir, ownPidOnly ? "live-game.log" : "live-main.log");
		crashFile = new File(dir, "last_crash.txt");
		try {
			writer = new PrintWriter(new FileWriter(logFile, false), false);
		} catch (IOException e) {
			Log.w(TAG, "Can't open log file", e);
		}
		installCrashHandler(ownPidOnly);
		final int myPid = Process.myPid();
		Thread t = new Thread(() -> readLoop(ownPidOnly ? myPid : -1), "LiveLog-reader");
		t.setDaemon(true);
		t.start();
	}

	private void installCrashHandler(boolean game) {
		final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
		Thread.setDefaultUncaughtExceptionHandler((thread, ex) -> {
			try {
				StringWriter sw = new StringWriter();
				ex.printStackTrace(new PrintWriter(sw));
				String text = "Process=" + (game ? "game" : "main") + " thread=" + thread.getName()
						+ "\n" + sw;
				Log.e("FATAL", text);
				if (crashFile != null) {
					try (PrintWriter pw = new PrintWriter(new FileWriter(crashFile, false))) {
						pw.print(text);
					}
				}
				if (writer != null) {
					writer.println("FATAL " + text);
					writer.flush();
				}
			} catch (Throwable ignored) {
			}
			if (prev != null) prev.uncaughtException(thread, ex);
		});
	}

	private void readLoop(int pidFilter) {
		while (true) {
			Process proc = null;
			try {
				proc = Runtime.getRuntime().exec(new String[]{"logcat", "-v", "threadtime"});
				BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), "UTF-8"));
				String s;
				while ((s = r.readLine()) != null) {
					Line line = parse(s);
					if (pidFilter != -1 && line.pid != pidFilter && line.pid != 0) continue;
					push(line);
				}
			} catch (Throwable e) {
				Log.w(TAG, "logcat reader failed", e);
			} finally {
				if (proc != null) proc.destroy();
			}
			try {
				Thread.sleep(2000);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	private static Line parse(String s) {
		Matcher m = THREADTIME.matcher(s);
		if (m.matches()) {
			int pid = 0;
			try {
				pid = Integer.parseInt(m.group(2));
			} catch (NumberFormatException ignored) {
			}
			return new Line(m.group(4).charAt(0), m.group(1), m.group(5), m.group(6), pid);
		}
		return new Line('I', "", "", s, 0);
	}

	/** Appends a line produced by the app itself. */
	public void add(char level, String tag, String text) {
		push(new Line(level, "", tag, text, 0));
	}

	private void push(Line line) {
		synchronized (buffer) {
			buffer.add(line);
			if (buffer.size() > MAX_LINES) buffer.subList(0, MAX_LINES / 5).clear();
		}
		if (writer != null) {
			String f = line.format();
			writer.println(f);
			written += f.length() + 1;
			if (written > MAX_FILE_BYTES) {
				// keep file bounded: restart it
				writer.close();
				try {
					writer = new PrintWriter(new FileWriter(logFile, false), false);
				} catch (IOException e) {
					writer = null;
				}
				written = 0;
			} else if (line.level == 'E' || line.level == 'F') {
				writer.flush();
			}
		}
		boolean schedule;
		synchronized (pending) {
			pending.add(line);
			schedule = !flushScheduled;
			flushScheduled = true;
		}
		if (schedule) main.postDelayed(flush, 120);
	}

	public List<Line> snapshot() {
		synchronized (buffer) {
			return new ArrayList<>(buffer);
		}
	}

	public void clear() {
		synchronized (buffer) {
			buffer.clear();
		}
	}

	public void addListener(Listener l) {
		listeners.addIfAbsent(l);
	}

	public void removeListener(Listener l) {
		listeners.remove(l);
	}

	public File getLogFile() {
		return logFile;
	}

	/** @return stack trace of the last uncaught exception, or null. */
	public String readLastCrash() {
		if (crashFile == null || !crashFile.isFile()) return null;
		try (BufferedReader r = new BufferedReader(new java.io.FileReader(crashFile))) {
			StringBuilder sb = new StringBuilder();
			String s;
			while ((s = r.readLine()) != null) sb.append(s).append('\n');
			return sb.toString();
		} catch (IOException e) {
			return null;
		}
	}
}

package ru.playsoftware.j2meloader.log;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** PPSSPP-style live console: dark, monospace, colour per level, filter + search, pause. */
public class LogView extends LinearLayout implements LiveLog.Listener {
	private static final String LEVELS = "VDIWEF";
	private static final int MAX_SHOWN = 5000;

	private final ListView list;
	private final EditText search;
	private final Button levelBtn;
	private final Button pauseBtn;
	private final ArrayList<LiveLog.Line> shown = new ArrayList<>();
	private final Adapter adapter = new Adapter();
	private int minLevel = 0;
	private float textSp = 10.5f;
	private boolean paused;
	private String query = "";
	private Runnable onClose;
	private LinearLayout btnRow;

	public LogView(Context context) {
		super(context);
		setOrientation(VERTICAL);
		setBackgroundColor(0xF2081220);

		LinearLayout bar = new LinearLayout(context);
		bar.setOrientation(HORIZONTAL);
		bar.setGravity(Gravity.CENTER_VERTICAL);
		bar.setBackgroundColor(0xFF12233B);
		bar.setPadding(dp(6), dp(4), dp(6), dp(4));

		TextView title = new TextView(context);
		title.setText("LIVE LOG");
		title.setTextColor(0xFF5CB8FF);
		title.setTypeface(Typeface.DEFAULT_BOLD);
		title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
		title.setPadding(dp(6), 0, dp(10), 0);
		bar.addView(title);

		levelBtn = button("Level: V", v -> cycleLevel());
		pauseBtn = button("Pause", v -> togglePause());
		HorizontalScrollView hs = new HorizontalScrollView(context);
		hs.setHorizontalScrollBarEnabled(false);
		LinearLayout btns = new LinearLayout(context);
		btnRow = btns;
		btns.setOrientation(HORIZONTAL);
		gameBtn = button("Game", v -> toggleGame());
		btns.addView(gameBtn);
		btns.addView(levelBtn);
		btns.addView(pauseBtn);
		btns.addView(button("Clear", v -> clear()));
		btns.addView(button("Copy", v -> copy()));
		btns.addView(button("Share", v -> share()));
		btns.addView(button("Save", v -> save()));
		btns.addView(button("Crash", v -> showCrash()));
		hs.addView(btns);
		bar.addView(hs, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		Button close = button("X", v -> {
			if (onClose != null) onClose.run();
		});
		bar.addView(close);
		addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		search = new EditText(context);
		search.setHint("Filter text / tag...");
		search.setHintTextColor(0xFF6B7F99);
		search.setTextColor(Color.WHITE);
		search.setSingleLine(true);
		search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
		search.setBackgroundColor(0xFF0D1A2D);
		search.setPadding(dp(10), dp(6), dp(10), dp(6));
		search.addTextChangedListener(new TextWatcher() {
			@Override
			public void beforeTextChanged(CharSequence s, int a, int b, int c) {
			}

			@Override
			public void onTextChanged(CharSequence s, int a, int b, int c) {
			}

			@Override
			public void afterTextChanged(Editable s) {
				query = s.toString().toLowerCase(Locale.ROOT);
				rebuild();
			}
		});
		addView(search, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		list = new ListView(context);
		list.setDividerHeight(0);
		list.setAdapter(adapter);
		list.setStackFromBottom(false);
		addView(list, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
	}

	/** Compact mode for the floating in-game window: smaller text, no search box. */
	public void setCompact(boolean compact) {
		search.setVisibility(compact ? GONE : VISIBLE);
		textSp = compact ? 9f : 10.5f;
		adapter.notifyDataSetChanged();
	}

	/** Inserts an extra toolbar button at the front of the button row. */
	public void addAction(String label, Runnable r) {
		btnRow.addView(button(label, v -> r.run()), 0);
	}

	public void setOnClose(Runnable r) {
		onClose = r;
	}

	private int dp(int v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
				getResources().getDisplayMetrics());
	}

	private Button button(String text, OnClickListener l) {
		Button b = new Button(getContext());
		b.setText(text);
		b.setAllCaps(false);
		b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
		b.setTextColor(Color.WHITE);
		b.setBackgroundColor(0xFF1F3C63);
		b.setMinHeight(0);
		b.setMinimumHeight(0);
		b.setMinWidth(0);
		b.setMinimumWidth(0);
		b.setPadding(dp(10), dp(4), dp(10), dp(4));
		LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
		lp.setMargins(dp(3), 0, dp(3), 0);
		b.setLayoutParams(lp);
		b.setOnClickListener(l);
		return b;
	}

	@Override
	protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		LiveLog.get().addListener(this);
		rebuild();
	}

	@Override
	protected void onDetachedFromWindow() {
		LiveLog.get().removeListener(this);
		super.onDetachedFromWindow();
	}

	private static final String[] GAME_TAGS = {"J2ME", "JvmEngine", "FATAL", "LAST_CRASH", "EngineActivity",
			"AndroidRuntime", "System.err", "SaveState", "LiveLog", "javax.microedition", "ru.playsoftware", "MicroLoader",
			"AppClassLoader", "ACRA"};
	private boolean gameOnly = true;
	private Button gameBtn;

	private static boolean isGameTag(String tag) {
		for (String g : GAME_TAGS) if (tag.startsWith(g)) return true;
		return false;
	}

	private void toggleGame() {
		gameOnly = !gameOnly;
		gameBtn.setText(gameOnly ? "Game" : "All");
		rebuild();
	}

	private boolean accept(LiveLog.Line l) {
		if (gameOnly && !l.tag.isEmpty() && !isGameTag(l.tag)) return false;
		if (LEVELS.indexOf(l.level == 'A' ? 'F' : l.level) < minLevel) return false;
		if (!query.isEmpty()) {
			return l.text.toLowerCase(Locale.ROOT).contains(query)
					|| l.tag.toLowerCase(Locale.ROOT).contains(query);
		}
		return true;
	}

	private void rebuild() {
		shown.clear();
		for (LiveLog.Line l : LiveLog.get().snapshot()) {
			if (accept(l)) shown.add(l);
		}
		trim();
		adapter.notifyDataSetChanged();
		list.setSelection(Math.max(0, shown.size() - 1));
	}

	private void trim() {
		if (shown.size() > MAX_SHOWN) shown.subList(0, shown.size() - MAX_SHOWN).clear();
	}

	@Override
	public void onLines(List<LiveLog.Line> added) {
		if (paused) return;
		boolean atBottom = list.getLastVisiblePosition() >= shown.size() - 2;
		for (LiveLog.Line l : added) {
			if (accept(l)) shown.add(l);
		}
		trim();
		adapter.notifyDataSetChanged();
		if (atBottom) list.setSelection(Math.max(0, shown.size() - 1));
	}

	private void cycleLevel() {
		minLevel = (minLevel + 1) % LEVELS.length();
		levelBtn.setText("Level: " + LEVELS.charAt(minLevel));
		rebuild();
	}

	private void togglePause() {
		paused = !paused;
		pauseBtn.setText(paused ? "Resume" : "Pause");
		if (!paused) rebuild();
	}

	private void clear() {
		LiveLog.get().clear();
		shown.clear();
		adapter.notifyDataSetChanged();
	}

	private String dump() {
		StringBuilder sb = new StringBuilder();
		for (LiveLog.Line l : shown) sb.append(l.format()).append('\n');
		return sb.toString();
	}

	private void copy() {
		ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
		if (cm != null) {
			cm.setPrimaryClip(ClipData.newPlainText("log", dump()));
			Toast.makeText(getContext(), "Log copied (" + shown.size() + " lines)", Toast.LENGTH_SHORT).show();
		}
	}

	private void share() {
		String text = dump();
		if (text.length() > 120_000) text = text.substring(text.length() - 120_000);
		Intent i = new Intent(Intent.ACTION_SEND);
		i.setType("text/plain");
		i.putExtra(Intent.EXTRA_TEXT, text);
		Intent chooser = Intent.createChooser(i, "Share log");
		chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		getContext().startActivity(chooser);
	}

	private void save() {
		File dir = null;
		try {
			String emu = ru.playsoftware.j2meloader.config.Config.getEmulatorDir();
			if (emu != null) dir = new File(emu, "logs");
		} catch (Throwable ignored) {
		}
		if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) {
			dir = new File(getContext().getFilesDir(), "logs");
			//noinspection ResultOfMethodCallIgnored
			dir.mkdirs();
		}
		File f = new File(dir, "log-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".txt");
		try (FileOutputStream out = new FileOutputStream(f)) {
			out.write(dump().getBytes("UTF-8"));
			Toast.makeText(getContext(), "Saved: " + f.getAbsolutePath(), Toast.LENGTH_LONG).show();
		} catch (IOException e) {
			Toast.makeText(getContext(), "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
		}
	}

	private void showCrash() {
		String crash = LiveLog.get().readLastCrash();
		if (crash == null) {
			Toast.makeText(getContext(), "No crash recorded", Toast.LENGTH_SHORT).show();
			return;
		}
		for (String s : crash.split("\n")) LiveLog.get().add('E', "LAST_CRASH", s);
		rebuild();
	}

	private class Adapter extends BaseAdapter {
		@Override
		public int getCount() {
			return shown.size();
		}

		@Override
		public Object getItem(int position) {
			return shown.get(position);
		}

		@Override
		public long getItemId(int position) {
			return position;
		}

		@Override
		public View getView(int position, View convertView, ViewGroup parent) {
			TextView tv = (TextView) convertView;
			if (tv == null) {
				tv = new TextView(parent.getContext());
				tv.setTypeface(Typeface.MONOSPACE);
				tv.setPadding(dp(6), dp(1), dp(6), dp(1));
			}
			tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
			LiveLog.Line l = shown.get(position);
			tv.setText((l.time.isEmpty() ? "" : l.time.substring(6) + " ") + l.level + "/" + l.tag + ": " + l.text);
			tv.setTextColor(colorOf(l.level));
			return tv;
		}
	}

	private static int colorOf(char level) {
		switch (level) {
			case 'E':
			case 'F':
			case 'A':
				return 0xFFFF6B6B;
			case 'W':
				return 0xFFFFC857;
			case 'I':
				return 0xFF8FE3A5;
			case 'D':
				return 0xFF7FC4FF;
			default:
				return 0xFFB8C4D6;
		}
	}
}

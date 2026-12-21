package ru.playsoftware.j2meloader.savestate;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;

import ru.playsoftware.j2meloader.engine.EngineTheme;

/** Slot picker with screenshot thumbnails (tap = use slot, long-press = delete). */
public final class SaveStateDialog {
	public interface Callback {
		void onSave(int slot);

		void onLoad(int slot);
	}

	private SaveStateDialog() {
	}

	public static void show(Activity a, String appPath, boolean saveMode, Callback cb) {
		show(a, appPath, saveMode, cb, null);
	}

	/** onDismiss runs whenever the picker closes for good (cancel, back, or after a slot was chosen). */
	public static void show(Activity a, String appPath, boolean saveMode, Callback cb, Runnable onDismiss) {
		final EngineTheme th = EngineTheme.get(a);
		final boolean[] reshow = new boolean[1];
		final AlertDialog[] holder = new AlertDialog[1];
		ScrollView sv = new ScrollView(a);
		sv.setBackgroundColor(th.bg);
		GridLayout grid = new GridLayout(a);
		grid.setColumnCount(2);
		grid.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
		sv.addView(grid);

		int widthPx = a.getResources().getDisplayMetrics().widthPixels;
		int cell = Math.min(widthPx, dp(a, 560)) / 2 - dp(a, 16);

		for (int i = 1; i <= SaveStateManager.SLOTS; i++) {
			final int index = i;
			SaveStateManager.Slot s = SaveStateManager.slot(appPath, i);
			LinearLayout card = new LinearLayout(a);
			card.setOrientation(LinearLayout.VERTICAL);
			card.setBackgroundColor(th.card);
			card.setPadding(dp(a, 4), dp(a, 4), dp(a, 4), dp(a, 6));

			ImageView img = new ImageView(a);
			img.setScaleType(ImageView.ScaleType.CENTER_CROP);
			img.setBackgroundColor(th.light ? 0xFFDDE3EA : 0xFF0A111C);
			Bitmap bmp = s.thumb.isFile() ? BitmapFactory.decodeFile(s.thumb.getPath()) : null;
			if (bmp != null) img.setImageBitmap(bmp);
			card.addView(img, new LinearLayout.LayoutParams(cell - dp(a, 8), (cell - dp(a, 8)) * 3 / 4));

			TextView label = new TextView(a);
			label.setTextColor(th.text);
			label.setTypeface(Typeface.DEFAULT_BOLD);
			label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
			label.setGravity(Gravity.CENTER);
			label.setText(s.exists()
					? "Slot " + i + "\n" + DateFormat.format("dd MMM yyyy HH:mm", new Date(s.time()))
					: "Slot " + i + "\n(empty)");
			card.addView(label);
			if (s.exists()) {   // visible delete button (long-press still works too)
				android.widget.Button del = new android.widget.Button(a);
				del.setText("Hapus");
				del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
				del.setAllCaps(false);
				del.setOnClickListener(v -> EngineTheme.builder(a)
						.setMessage("Hapus save state di slot " + index + "?")
						.setPositiveButton("Hapus", (d, w) -> {
							SaveStateManager.delete(appPath, index);
							reshow[0] = true;
							holder[0].dismiss();
							show(a, appPath, saveMode, cb, onDismiss);
						})
						.setNegativeButton("Batal", null)
						.show());
				card.addView(del, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			}

			GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
			lp.width = cell;
			lp.setMargins(dp(a, 4), dp(a, 4), dp(a, 4), dp(a, 4));
			card.setLayoutParams(lp);

			card.setOnClickListener((View v) -> {
				if (saveMode) {
					cb.onSave(index);
				} else if (s.exists()) {
					cb.onLoad(index);
				} else {
					Toast.makeText(a, "Slot " + index + " is empty", Toast.LENGTH_SHORT).show();
					return;
				}
				holder[0].dismiss();
			});
			card.setOnLongClickListener(v -> {
				if (!s.exists()) return true;
				EngineTheme.builder(a)
						.setMessage("Delete state in slot " + index + "?")
						.setPositiveButton(android.R.string.ok, (d, w) -> {
							SaveStateManager.delete(appPath, index);
							reshow[0] = true;
							holder[0].dismiss();
							show(a, appPath, saveMode, cb, onDismiss);
						})
						.setNegativeButton(android.R.string.cancel, null)
						.show();
				return true;
			});
			grid.addView(card);
		}

		holder[0] = EngineTheme.builder(a)
				.setTitle(saveMode ? "Save state" : "Load state")
				.setView(sv)
				.setNegativeButton(android.R.string.cancel, null)
				.setNeutralButton("Hapus semua", (d, w) -> { reshow[0] = true; EngineTheme.builder(a)
						.setMessage("Hapus SEMUA save state game ini?")
						.setPositiveButton("Hapus semua", (d2, w2) -> {
							for (int k = 1; k <= SaveStateManager.SLOTS; k++) SaveStateManager.delete(appPath, k);
							show(a, appPath, saveMode, cb, onDismiss);
						})
						.setNegativeButton("Batal", (d2, w2) -> { show(a, appPath, saveMode, cb, onDismiss); })
						.setOnCancelListener(d2 -> show(a, appPath, saveMode, cb, onDismiss))
						.show(); })
				.setOnDismissListener(d -> { if (!reshow[0] && onDismiss != null) onDismiss.run(); })
				.create();
		holder[0].show();
	}

	private static int dp(Activity a, int v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
				a.getResources().getDisplayMetrics());
	}
}

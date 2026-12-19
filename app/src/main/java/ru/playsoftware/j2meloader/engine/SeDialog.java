package ru.playsoftware.j2meloader.engine;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.TextView;

/** Dialog builder in the Sony Ericsson phone style: orange title bar, rounded light body, orange soft-key buttons. */
public class SeDialog extends AlertDialog.Builder {
	private final Context ctx;

	public SeDialog(Context c) {
		super(c, AlertDialog.THEME_DEVICE_DEFAULT_LIGHT);
		ctx = c;
	}

	private TextView bar(CharSequence t) {
		float d = ctx.getResources().getDisplayMetrics().density;
		TextView v = new TextView(ctx);
		v.setText(t);
		v.setTextColor(Color.WHITE);
		v.setTypeface(Typeface.DEFAULT_BOLD);
		v.setTextSize(17);
		v.setGravity(Gravity.CENTER_VERTICAL);
		v.setPadding((int) (18 * d), (int) (12 * d), (int) (18 * d), (int) (12 * d));
		GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFA14D, 0xFFD95A00});
		g.setCornerRadii(new float[]{14 * d, 14 * d, 14 * d, 14 * d, 0, 0, 0, 0});
		v.setBackground(g);
		return v;
	}

	@Override
	public AlertDialog.Builder setTitle(CharSequence title) {
		return setCustomTitle(bar(title));
	}

	@Override
	public AlertDialog.Builder setTitle(int id) {
		return setCustomTitle(bar(ctx.getText(id)));
	}

	@Override
	public AlertDialog create() {
		final AlertDialog dlg = super.create();
		final float d = ctx.getResources().getDisplayMetrics().density;
		dlg.setOnShowListener((DialogInterface di) -> {
			GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFFFFF, 0xFFE6E7EA});
			bg.setCornerRadius(14 * d);
			bg.setStroke((int) (2 * d), 0xFFFF6A00);
			if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(bg);
			int[] ids = {DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL};
			for (int id : ids) {
				Button b = dlg.getButton(id);
				if (b == null) continue;
				b.setTextColor(id == DialogInterface.BUTTON_POSITIVE ? 0xFFD95A00 : 0xFF33363B);
				b.setTypeface(Typeface.DEFAULT_BOLD);
			}
		});
		return dlg;
	}
}

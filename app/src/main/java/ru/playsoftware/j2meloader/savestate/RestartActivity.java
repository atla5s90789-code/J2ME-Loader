package ru.playsoftware.j2meloader.savestate;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.util.Constants;

/**
 * Invisible trampoline that lives in the main process. The game process is killed after it
 * starts this activity, then this activity relaunches the game in a fresh process.
 */
public class RestartActivity extends Activity {
	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		final String name = getIntent().getStringExtra(Constants.KEY_MIDLET_NAME);
		final String path = getIntent().getStringExtra("app_path");
		final String args = getIntent().getStringExtra(Constants.KEY_START_ARGUMENTS);
		new Handler(Looper.getMainLooper()).postDelayed(() -> {
			if (path != null) Config.startApp(this, name, path, false, args);
			finish();
		}, 1200);
	}
}

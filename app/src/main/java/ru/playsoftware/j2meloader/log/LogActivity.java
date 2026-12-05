package ru.playsoftware.j2meloader.log;

import android.os.Bundle;
import android.view.ViewGroup;

import androidx.appcompat.app.AppCompatActivity;

/** Full-screen live log, reachable from the main menu. */
public class LogActivity extends AppCompatActivity {
	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		if (getSupportActionBar() != null) getSupportActionBar().hide();
		LogView view = new LogView(this);
		view.setOnClose(this::finish);
		setContentView(view, new ViewGroup.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
	}
}

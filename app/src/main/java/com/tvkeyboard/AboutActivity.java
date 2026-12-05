package com.tvkeyboard;

import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/** About page. Five taps on the version opens the hidden debug screen. */
public class AboutActivity extends AppCompatActivity {

    private int taps = 0;
    private long firstTapAt = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_about);

        TextView version = findViewById(R.id.tv_version);
        version.setText("版本 " + BuildConfig.VERSION_NAME);
        version.setOnClickListener(v -> {
            long now = SystemClock.elapsedRealtime();
            if (now - firstTapAt > 3000L) {
                firstTapAt = now;
                taps = 0;
            }
            taps++;
            if (taps >= 5) {
                taps = 0;
                startActivity(new Intent(this, DebugActivity.class));
            }
        });
    }
}

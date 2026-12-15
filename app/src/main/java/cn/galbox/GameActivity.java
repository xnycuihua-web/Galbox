package cn.galbox;

import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import org.tvp.kirikiri2.KR2Activity;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class GameActivity extends KR2Activity {
    private static volatile GameActivity pending;
    private byte[] path;
    private LoadingRibbon loading;
    private static volatile GameActivity awaitingFirstFrames;
    private int rendered;
    private int frames;
    private long attempt;
    private static SaveGuard guard;
    private final android.os.Handler timer = new android.os.Handler(android.os.Looper.getMainLooper());
    private PlayTime playTime;
    private boolean resumed, started;
    private long since;
    private final Runnable tick = new Runnable() {
        public void run() {
            checkpoint();
            timer.postDelayed(this, 5000);
        }
    };

    private void checkpoint() {
        if (since == 0) return;
        long now = android.os.SystemClock.elapsedRealtime();
        try {
            playTime.add(getIntent().getStringExtra("gameId"), now - since);
            since = now;
        } catch (android.database.SQLException ignored) {
            // A statistics write must never interrupt the engine.
        }
    }

    private void startTimer() {
        if (!started || !resumed || since != 0 || getIntent().getStringExtra("gameId") == null) return;
        if (playTime == null) playTime = new PlayTime(this);
        since = android.os.SystemClock.elapsedRealtime();
        timer.postDelayed(tick, 5000);
    }

    @Override public void onResume() {
        super.onResume();
        resumed = true;
        startTimer();
    }

    @Override public void onPause() {
        resumed = false;
        timer.removeCallbacks(tick);
        checkpoint();
        since = 0;
        super.onPause();
    }

    @Override public void onDestroy() {
        if (playTime != null) playTime.close();
        super.onDestroy();
    }

    @Override
    public void onCreate(Bundle state) {
        attempt = getIntent().getLongExtra("attempt", 0);
        LaunchReport.record(this, attempt, "");
        try {
            super.onCreate(state);
        } catch (UnsatisfiedLinkError error) {
            LaunchReport.record(this, attempt, LaunchReport.LINK);
            throw error;
        }
        try {
            try {
                if (guard == null) guard = new SaveGuard(getFilesDir());
            } catch (IOException busy) {
                fail(busy.getMessage());
                return;
            }
            Uri entry = getIntent().getParcelableExtra("entry");
            File file = GameFiles.resolve(entry);
            if (file == null) throw new IOException();
            System.loadLibrary("galbox");
            path = (file.getPath() + '\0').getBytes(StandardCharsets.UTF_8);
            if (getIntent().getBooleanExtra("runAnimation", true)) {
                android.widget.FrameLayout root = findViewById(android.R.id.content);
                loading = new LoadingRibbon(this);
                root.addView(loading, -1, -1);
            }
            pending = this;
            final File marker = new File(getFilesDir(), "clean-" + attempt);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try { marker.createNewFile(); } catch (IOException ignored) {}
            }));
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            fail(LaunchReport.FILE);
        } catch (UnsatisfiedLinkError ex) {
            fail(LaunchReport.LINK);
        }
    }

    private void fail(String message) {
        LaunchReport.record(this, attempt, message);
        runOnUiThread(
                () -> {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    finish();
                });
    }

    // Run once on the GL thread after initial scene setup.
    public static void onEngineFrame() {
        GameActivity ready = awaitingFirstFrames;
        if (ready != null && ++ready.rendered == 1) ready.runOnUiThread(() -> {
            if (ready.loading != null) ready.loading.stage(.84f, "正在绘制游戏画面…");
        });
        if (ready != null && ready.rendered >= 3) {
            awaitingFirstFrames = null;
            ready.runOnUiThread(() -> {
                if (ready.loading != null) ready.loading.finishLoading();
                ready.started = true;
                ready.startTimer();
            });
        }
        GameActivity game = pending;
        if (game == null || ++game.frames < 3) return;
        pending = null;
        try {
            if (!startProject(game.path)) game.fail(LaunchReport.START);
            else {
                game.runOnUiThread(() -> {
                    if (game.loading != null) game.loading.stage(.54f, "正在载入游戏…");
                });
                awaitingFirstFrames = game;
            }
        } catch (UnsatisfiedLinkError error) {
            game.fail(LaunchReport.LINK);
        }
    }

    private static native boolean startProject(byte[] path);
}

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
    private int frames;
    private long attempt;
    private static SaveGuard guard;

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
        GameActivity game = pending;
        if (game == null || ++game.frames < 3) return;
        pending = null;
        try {
            if (!startProject(game.path)) game.fail(LaunchReport.START);
        } catch (UnsatisfiedLinkError error) {
            game.fail(LaunchReport.LINK);
        }
    }

    private static native boolean startProject(byte[] path);
}

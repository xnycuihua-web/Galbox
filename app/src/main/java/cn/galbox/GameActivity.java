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

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Uri entry = getIntent().getParcelableExtra("entry");
            File file = GameFiles.resolve(entry);
            if (file == null) throw new IOException();
            System.loadLibrary("galbox");
            path = (file.getPath() + '\0').getBytes(StandardCharsets.UTF_8);
            pending = this;
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            fail("无法读取 XP3，请检查文件位置和存储权限。");
        } catch (UnsatisfiedLinkError ex) {
            fail("内置引擎加载失败，请重新安装完整的 GalBox。");
        }
    }

    private void fail(String message) {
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
        if (!startProject(game.path)) game.fail("引擎无法启动该游戏，请检查游戏目录和存档权限。");
    }

    private static native boolean startProject(byte[] path);
}

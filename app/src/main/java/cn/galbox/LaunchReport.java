package cn.galbox;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

// The game runs in a separate process. Keep only its latest attempt in private storage.
final class LaunchReport {
    static final String LINK = "内置引擎组件加载失败。请覆盖安装完整的 GalBox 安装包，保留应用数据。";
    static final String FILE = "无法读取 XP3。请确认游戏已完整解压到手机内部存储，并重新定位游戏文件夹。";
    static final String START = "引擎未能打开游戏。请检查入口文件、同目录资源和存档写入权限。";

    static File report(Context context, long time) {
        return new File(context.getFilesDir(), "launch-" + time);
    }

    static void record(Context context, long time, String message) {
        if (time <= 0) return;
        try {
            Files.write(report(context, time).toPath(),
                    (android.os.Process.myPid() + "\n" + message).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // Diagnostics must never prevent startup.
        }
    }

    static String read(Context context, long time) {
        try {
            String[] data = new String(Files.readAllBytes(report(context, time).toPath()),
                    java.nio.charset.StandardCharsets.UTF_8).split("\n", 2);
            if (data.length != 2) return null;
            if (!data[1].isEmpty()) return data[1];
            if (Build.VERSION.SDK_INT < 30) return null;
            int pid = Integer.parseInt(data[0]);
            ActivityManager manager = context.getSystemService(ActivityManager.class);
            for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(null, pid, 5)) {
                if (exit.getTimestamp() < time ||
                        !(context.getPackageName() + ":game").equals(exit.getProcessName())) continue;
                switch (exit.getReason()) {
                    case ApplicationExitInfo.REASON_EXIT_SELF:
                        if (exit.getStatus() == 0)
                            new File(context.getFilesDir(), "clean-" + time).createNewFile();
                        return null;
                    case ApplicationExitInfo.REASON_CRASH_NATIVE:
                        return "游戏进程发生原生崩溃。请检查游戏资源是否完整。若可重复出现，请记录触发步骤和游戏版本。";
                    case ApplicationExitInfo.REASON_CRASH:
                        return "游戏进程发生异常。请重试，若仍然失败，请记录出错前的操作。";
                    case ApplicationExitInfo.REASON_ANR:
                        return "游戏长时间没有响应。请关闭其他占用较大的应用后重试。";
                    case ApplicationExitInfo.REASON_LOW_MEMORY:
                        return "系统因内存不足关闭了游戏。请关闭其他应用后重试。";
                    default:
                        return null;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Missing or unavailable evidence is not a crash.
        }
        return null;
    }
}

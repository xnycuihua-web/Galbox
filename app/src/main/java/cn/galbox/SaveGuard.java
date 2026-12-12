package cn.galbox;

import java.io.*;
import java.nio.channels.*;

// Shared across the library and the engine process.
final class SaveGuard implements Closeable {
    static final class Busy extends IOException {
        Busy() { super("游戏或存档操作仍在运行，请完全退出游戏或等待操作完成。"); }
    }
    private final RandomAccessFile file;
    private final FileLock lock;

    SaveGuard(File dir) throws IOException {
        file = new RandomAccessFile(new File(dir, "save.lock"), "rw");
        try {
            lock = file.getChannel().tryLock();
            if (lock != null) return;
        } catch (OverlappingFileLockException busy) {
            // Another activity owns the lock.
        } catch (IOException e) {
            file.close();
            throw e;
        }
        file.close();
        throw new Busy();
    }

    public void close() throws IOException { file.close(); }
}

package cn.galbox;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

final class SaveVault {
    final File live, root;

    SaveVault(File game, File storage, String id) throws IOException {
        live = new File(game, "savedata");
        root = new File(storage, UUID.nameUUIDFromBytes(id.getBytes("UTF-8")).toString());
        if (Files.isSymbolicLink(live.toPath())) throw new IOException("不支持链接目录");
    }

    File[] list() throws IOException {
        Files.createDirectories(root.toPath());
        File[] items = root.listFiles(f -> f.isDirectory() && f.getName().matches("[0-9]+-[ABCI]-[a-f0-9]{64}"));
        if (items == null) throw new IOException("无法读取备份");
        Arrays.sort(items, Comparator.reverseOrder());
        return items;
    }

    private static void copy(File from, File to, DataOutputStream hash, int depth) throws IOException {
        if (depth > 48 || Files.isSymbolicLink(from.toPath())) throw new IOException("存档目录层级过深或包含链接");
        if (from.isDirectory()) {
            hash.writeByte(1);
            File[] children = from.listFiles();
            if (children == null) throw new IOException("无法读取存档目录");
            Arrays.sort(children);
            hash.writeInt(children.length);
            if (to != null) Files.createDirectory(to.toPath());
            for (File child : children) {
                hash.writeUTF(child.getName());
                copy(child, to == null ? null : new File(to, child.getName()), hash, depth + 1);
            }
        } else {
            if (!from.isFile()) throw new IOException("存档文件不可读");
            hash.writeByte(0);
            hash.writeLong(from.length());
            if (to != null) Files.copy(from.toPath(), to.toPath());
            else Files.copy(from.toPath(), hash);
        }
    }

    static String digest(File folder) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (DataOutputStream out = new DataOutputStream(new DigestOutputStream(
                    new OutputStream() { public void write(int b) {} public void write(byte[] b,int o,int n) {} }, md))) {
                copy(folder, null, out, 0);
            }
            StringBuilder result = new StringBuilder();
            for (byte b : md.digest()) result.append(String.format(Locale.ROOT, "%02x", b));
            return result.toString();
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private static void duplicate(File from, File to) throws IOException {
        copy(from, to, new DataOutputStream(new OutputStream() { public void write(int b) {} }), 0);
    }

    static void clean(File file) {
        if (!Files.isSymbolicLink(file.toPath()) && file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) clean(child);
        }
        file.delete();
    }

    File backup(boolean automatic) throws IOException {
        return snapshot(automatic ? "A" : "B");
    }

    void exportCurrent(File entry, OutputStream out) throws IOException {
        File temp = snapshot("T");
        try {
            new SaveTransfer().exportTo(entry, temp, out);
        } finally {
            clean(temp);
        }
    }

    void deleteBackup(File item) throws IOException {
        if (!Arrays.asList(list()).contains(item)) throw new IOException("备份已不存在");
        clean(item);
        if (item.exists()) throw new IOException("未能完整删除备份");
    }

    void afterExit() throws IOException {
        File[] entries = live.listFiles();
        if (entries == null || entries.length == 0) return;
        String sum = digest(live);
        for (File item : list()) {
            if (item.getName().contains("-C-")) {
                if (item.getName().endsWith(sum) && sum.equals(digest(item))) return;
                break;
            }
        }
        snapshot("C");
        int count = 0;
        for (File item : list())
            if (item.getName().contains("-C-") && ++count > 3) clean(item);
    }

    private File snapshot(String type) throws IOException {
        Files.createDirectories(root.toPath());
        File[] contents = live.listFiles();
        if (contents == null || contents.length == 0)
            throw new IOException("未找到可读存档。请先在游戏中保存并退出，确认游戏目录下有 savedata。");
        File tmp = new File(root, ".copy-" + UUID.randomUUID());
        try {
            duplicate(live, tmp);
            String sum = digest(tmp);
            if (!sum.equals(digest(live))) throw new IOException("存档发生变化，请退出游戏后重试");
            File dest = new File(root, System.currentTimeMillis() + "-" + type + "-" + sum);
            Files.move(tmp.toPath(), dest.toPath());
            return dest;
        } finally { clean(tmp); }
    }

    void restore(File source) throws IOException {
        if (!Arrays.asList(list()).contains(source)) throw new IOException("找不到该备份");
        File parent = live.getParentFile();
        File stage = new File(parent, ".galbox-new-" + UUID.randomUUID());
        File old = new File(parent, ".galbox-old-" + UUID.randomUUID());
        try {
            duplicate(source, stage);
            if (!source.getName().endsWith("-" + digest(stage))) throw new IOException("备份校验失败，未替换存档");
            boolean exists = live.exists();
            if (exists) {
                File[] entries = live.listFiles();
                if (entries == null) throw new IOException("无法读取原存档");
                if (entries.length > 0) backup(true);
                Files.move(live.toPath(), old.toPath(), StandardCopyOption.ATOMIC_MOVE);
            }
            try {
                Files.move(stage.toPath(), live.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException | SecurityException e) {
                if (exists) Files.move(old.toPath(), live.toPath(), StandardCopyOption.ATOMIC_MOVE);
                throw e;
            }
            if (exists) clean(old);
        } finally { clean(stage); }
    }
}

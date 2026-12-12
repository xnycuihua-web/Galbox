package cn.galbox;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

// Portable stream: game fingerprint, tree checksum, then bounded directory/file records.
final class SaveTransfer {
    private static final String MAGIC = "GalBox-save-1";
    private long remaining = 512L * 1024 * 1024;
    private int records = 10000;

    private static byte[] fingerprint(File entry) throws IOException {
        try (InputStream in = new FileInputStream(entry)) {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            hash.update(Long.toString(entry.length()).getBytes("UTF-8"));
            byte[] buffer = new byte[8192];
            for (int left = 65536; left > 0;) {
                int n = in.read(buffer, 0, Math.min(left, buffer.length));
                if (n < 0) break;
                hash.update(buffer, 0, n);
                left -= n;
            }
            return hash.digest();
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private void check(String name, long size, int depth) throws IOException {
        if (--records < 0 || depth > 48 || size < -1 || size > remaining ||
                name.isEmpty() || name.equals(".") || name.equals("..") ||
                name.contains("/") || name.contains("\\") || name.indexOf(0) >= 0)
            throw new IOException("存档格式异常或超出限制（512 MB、10000 项）");
        if (size > 0) remaining -= size;
    }

    void exportTo(File entry, File snapshot, OutputStream stream) throws IOException {
        String sum = SaveVault.digest(snapshot);
        if (!snapshot.getName().endsWith("-" + sum)) throw new IOException("备份校验失败");
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(stream));
        out.writeUTF(MAGIC);
        out.write(fingerprint(entry));
        out.writeUTF(sum);
        writeTree(snapshot, out, 1);
        out.flush();
    }

    private void writeTree(File dir, DataOutputStream out, int depth) throws IOException {
        File[] children = dir.listFiles();
        if (children == null) throw new IOException("备份不可读");
        out.writeInt(children.length);
        for (File child : children) {
            long size = child.isDirectory() ? -1 : child.length();
            check(child.getName(), size, depth);
            out.writeUTF(child.getName());
            out.writeLong(size);
            if (size == -1) writeTree(child, out, depth + 1);
            else Files.copy(child.toPath(), out);
        }
    }

    void importFrom(File entry, SaveVault vault, InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(stream));
        if (!MAGIC.equals(in.readUTF())) throw new IOException("请选择 GalBox 导出的 .gbsave 文件");
        byte[] key = new byte[32];
        in.readFully(key);
        if (!Arrays.equals(key, fingerprint(entry))) throw new IOException("游戏入口不匹配，请核对游戏和版本");
        String sum = in.readUTF();
        Files.createDirectories(vault.root.toPath());
        File tmp = Files.createTempDirectory(vault.root.toPath(), ".import-").toFile();
        try {
            readTree(tmp, in, 1);
            if (records == 10000 || in.read() != -1 || !SaveVault.digest(tmp).equals(sum))
                throw new IOException("存档不完整或校验失败");
            Files.move(tmp.toPath(), new File(vault.root, System.currentTimeMillis() + "-I-" + sum).toPath());
        } finally { SaveVault.clean(tmp); }
    }

    private void readTree(File dir, DataInputStream in, int depth) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > records) throw new IOException("存档结构异常");
        byte[] buffer = new byte[8192];
        for (int i = 0; i < count; i++) {
            String name = in.readUTF();
            long size = in.readLong();
            check(name, size, depth);
            File child = new File(dir, name);
            if (size == -1) {
                Files.createDirectory(child.toPath());
                readTree(child, in, depth + 1);
            } else try (OutputStream out = Files.newOutputStream(child.toPath(), StandardOpenOption.CREATE_NEW)) {
                while (size > 0) {
                    int n = (int) Math.min(size, buffer.length);
                    in.readFully(buffer, 0, n);
                    out.write(buffer, 0, n);
                    size -= n;
                }
            }
        }
    }
}

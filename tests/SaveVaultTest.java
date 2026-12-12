package cn.galbox;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class SaveVaultTest {
    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("galbox-test");
        try {
            SaveVault v = new SaveVault(base.toFile(), base.resolve("vault").toFile(), "one");
            Path file = base.resolve("savedata/slot/进度.bin");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "A");
            File a = v.backup(false);
            Files.writeString(file, "B");
            Path extra = base.resolve("savedata/new");
            Files.writeString(extra, "new");
            v.restore(a);
            assert Files.readString(file).equals("A") && !Files.exists(extra);
            File b = Arrays.stream(v.list()).filter(f -> f.getName().contains("-A-")).findFirst().get();
            v.restore(b);
            assert Files.readString(file).equals("B") && Files.exists(extra);
            Files.writeString(a.toPath().resolve("slot/进度.bin"), "broken");
            try { v.restore(a); throw new AssertionError(); } catch (IOException expected) {}
            assert Files.readString(file).equals("B");
            assert new SaveVault(base.toFile(), base.resolve("vault").toFile(), "two").list().length == 0;
            try (SaveGuard guard = new SaveGuard(base.toFile())) {
                try { new SaveGuard(base.toFile()); throw new AssertionError(); } catch (IOException expected) {}
            }
            try (SaveGuard guard = new SaveGuard(base.toFile())) {}
            for (int i = 0; i < 5; i++) {
                Files.writeString(file, "slot" + i);
                Thread.sleep(5);
                v.afterExit();
            }
            File[] before = v.list();
            v.afterExit();
            assert Arrays.equals(before, v.list());
            assert Arrays.stream(before).filter(t -> t.getName().contains("-C-")).count() == 3;
            assert Arrays.asList(before).contains(b);
            File entry = Files.writeString(base.resolve("data.xp3"), "example").toFile();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new SaveTransfer().exportTo(entry, b, out);
            SaveVault second = new SaveVault(base.toFile(), base.resolve("vault").toFile(), "second");
            byte[] bytes = out.toByteArray();
            new SaveTransfer().importFrom(entry, second, new ByteArrayInputStream(bytes));
            assert second.list().length == 1 && Files.readString(file).equals("slot4");
            assert SaveVault.digest(second.list()[0]).equals(SaveVault.digest(b));
            File[] original = v.list();
            ByteArrayOutputStream current = new ByteArrayOutputStream();
            v.exportCurrent(entry, current);
            assert Arrays.equals(original, v.list());
            SaveVault fresh = new SaveVault(base.toFile(), base.resolve("vault").toFile(), "fresh");
            new SaveTransfer().importFrom(entry, fresh, new ByteArrayInputStream(current.toByteArray()));
            assert SaveVault.digest(fresh.list()[0]).equals(SaveVault.digest(v.live));
            try { fresh.deleteBackup(b); throw new AssertionError(); } catch (IOException expected) {}
            fresh.deleteBackup(fresh.list()[0]);
            assert fresh.list().length == 0 && b.exists() && Files.readString(file).equals("slot4");
            Files.writeString(entry.toPath(), "another game");
            try { new SaveTransfer().importFrom(entry, second, new ByteArrayInputStream(bytes)); throw new AssertionError(); }
            catch (IOException expected) {}
            Files.writeString(entry.toPath(), "example");
            bytes[bytes.length - 1] ^= 1;
            try { new SaveTransfer().importFrom(entry, second, new ByteArrayInputStream(bytes)); throw new AssertionError(); }
            catch (IOException expected) {}
            assert second.list().length == 1;
            System.out.println("PASS");
        } finally {
            try (var paths = Files.walk(base)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}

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
            System.out.println("PASS");
        } finally {
            try (var paths = Files.walk(base)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}

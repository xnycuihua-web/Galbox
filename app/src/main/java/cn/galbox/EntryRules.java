package cn.galbox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// Recognition is per folder. Named resource archives are never automatic launch targets.
final class EntryRules {
    final List<String> archives = new ArrayList<>();
    String data;
    String image;
    String unsupported;
    private int imageRank = Integer.MAX_VALUE;

    void add(String filename, String documentId) {
        String name = filename.toLowerCase(Locale.ROOT);
        if (name.equals("data.xp3")) data = documentId;
        if (name.endsWith(".xp3")) archives.add(documentId);
        if (name.equals("nscript.dat")) unsupported = "ONScripter";
        if (name.endsWith(".rpa")) unsupported = "Ren’Py";
        if (name.endsWith(".noa")) unsupported = "NOA";
        if (name.endsWith(".wad")) unsupported = "WAD";
        if (unsupported == null && name.matches(".+\\.(zip|rar|7z)")) unsupported = "压缩包";
        if (name.matches("(cover|folder|title|封面|icon)\\.(jpg|jpeg|png|webp)")) {
            int rank =
                    java.util.Arrays.asList("cover", "封面", "folder", "title", "icon")
                            .indexOf(name.substring(0, name.indexOf('.')));
            if (rank < imageRank) {
                imageRank = rank;
                image = documentId;
            }
        }
    }

    String automatic() {
        if (data != null) return data;
        if (archives.size() != 1) return null;
        String name = archives.get(0);
        name = name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        return name.matches(
                        "(patch|voice|bgm|sound|image|video|adult|music|movie|system|bg|fg)[0-9_-]*\\.xp3")
                ? null
                : archives.get(0);
    }
}

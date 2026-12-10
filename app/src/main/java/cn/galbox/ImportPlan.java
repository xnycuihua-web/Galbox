package cn.galbox;

import java.util.*;

// Resolve all selections against one snapshot, before changing the library.
final class ImportPlan {
    final List<Game> choices = new ArrayList<>();
    final Map<String, Game> existing = new HashMap<>();
    final Game target;
    final String notes;
    final boolean[] checked;
    final String[] labels;
    final boolean onlyDuplicates;

    ImportPlan(LibraryStore store, FolderScanner scan, Game target) {
        this.target = target;
        for (Game game : store.games) {
            if (!game.folder().isEmpty()) existing.put(game.folder(), game);
        }
        int duplicates = 0;
        for (Game candidate : scan.found) {
            Game old = existing.get(candidate.folder());
            if (old == null || old == target || (target == null && old.removed)) {
                choices.add(candidate);
            } else {
                duplicates++;
            }
        }
        onlyDuplicates =
                duplicates > 0
                        && choices.isEmpty()
                        && target == null
                        && scan.skipped == 0
                        && scan.ambiguous == 0
                        && scan.unsupported.isEmpty();
        StringBuilder summary = new StringBuilder();
        if (duplicates > 0) summary.append("已在库中 ").append(duplicates).append(" 项。");
        if (scan.skipped > 0) summary.append("无法读取 ").append(scan.skipped).append(" 个目录。");
        if (!scan.unsupported.isEmpty())
            summary.append("暂不支持 ").append(String.join("、", scan.unsupported)).append("。");
        if (scan.ambiguous > 0) summary.append("非标准 XP3 需要单独选择作品目录并确认主文件。");
        notes = summary.toString();
        checked = new boolean[choices.size()];
        labels = new String[choices.size()];
        for (int i = 0; i < choices.size(); i++) {
            Game candidate = choices.get(i);
            boolean restore = target == null && existing.containsKey(candidate.folder());
            labels[i] = (restore ? "恢复 · " : "") + candidate.title + "\n" + candidate.displayPath();
            checked[i] =
                    target == null
                            && !restore
                            && candidate
                                    .displayPath()
                                    .toLowerCase(Locale.ROOT)
                                    .endsWith("/data.xp3");
        }
    }

    List<Game> selection() {
        List<Game> picked = new ArrayList<>();
        Set<String> unique = new HashSet<>();
        for (int i = 0; i < checked.length; i++) {
            if (!checked[i]) continue;
            Game game = choices.get(i);
            if (!unique.add(game.folder())) {
                throw new IllegalArgumentException("同一目录只能选择一个启动文件，请优先选择 data.xp3。");
            }
            picked.add(game);
        }
        if (picked.isEmpty()) throw new IllegalArgumentException("请先选择游戏入口。");
        return picked;
    }

    Set<String> apply(LibraryStore store, List<Game> picked) {
        Set<String> previous = new HashSet<>();
        for (Game candidate : picked) {
            Game old = target == null ? existing.get(candidate.folder()) : target;
            if (old == null) store.games.add(candidate);
            else {
                previous.add(old.tree);
                old.reconnect(candidate);
            }
        }
        store.save();
        return previous;
    }
}

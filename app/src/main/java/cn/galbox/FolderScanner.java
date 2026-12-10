package cn.galbox;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import org.json.JSONObject;

import java.util.*;

final class FolderScanner {
    private static final String[] COLUMNS = {
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
    };
    final CancellationSignal cancellation = new CancellationSignal();
    final List<Game> found = new ArrayList<>();
    final Set<String> unsupported = new TreeSet<>();
    final Uri tree;
    int skipped;
    int ambiguous;
    private final ContentResolver resolver;

    FolderScanner(ContentResolver resolver, Uri tree) {
        this.resolver = resolver;
        this.tree = tree;
    }

    interface Progress {
        void scanned(int folders, int games);
    }

    private String uri(String id) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, id).toString();
    }

    void scan(Progress progress) {
        String root = DocumentsContract.getTreeDocumentId(tree);
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            cancellation.throwIfCanceled();
            String id = queue.removeFirst();
            if (!seen.add(id)) continue;
            EntryRules rules = new EntryRules();
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
            try (Cursor cursor =
                    resolver.query(children, COLUMNS, null, null, null, cancellation)) {
                if (cursor == null) {
                    skipped++;
                    continue;
                }
                while (cursor.moveToNext()) {
                    cancellation.throwIfCanceled();
                    String child = cursor.getString(0);
                    String name = cursor.getString(1);
                    if (child == null || name == null) continue;
                    if (Document.MIME_TYPE_DIR.equals(cursor.getString(2))) {
                        queue.addLast(child);
                    } else {
                        rules.add(name, child);
                    }
                }
            } catch (SecurityException | IllegalArgumentException e) {
                skipped++;
                continue;
            }
            String chosen = rules.automatic();
            if (chosen != null) {
                found.add(candidate(id, chosen, rules.image));
            } else if (!rules.archives.isEmpty()) {
                ambiguous++;
                if (id.equals(root)) {
                    for (String archive : rules.archives)
                        found.add(candidate(id, archive, rules.image));
                }
            } else if (rules.unsupported != null) {
                unsupported.add(rules.unsupported);
            }
            if (seen.size() % 10 == 0 || seen.size() == 1)
                progress.scanned(seen.size(), found.size());
        }
    }

    private Game candidate(String folder, String entry, String cover) {
        Game game = new Game(new JSONObject());
        game.tree = tree.toString();
        game.title = folder.substring(folder.lastIndexOf('/') + 1);
        game.engine = "吉里吉里";
        game.entry = uri(entry);
        if (cover != null) game.cover = uri(cover);
        return game;
    }
}

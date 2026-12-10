package cn.galbox;

import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;

final class Game {
    final String id;
    String title;
    String tree;
    String entry;
    String engine;
    String cover;
    String customCover;
    long lastPlayed;
    boolean favorite;
    boolean removed;

    Game(JSONObject data) {
        tree = data.optString("tree");
        entry = data.optString("entry");
        // Legacy 0.3 rows have no ID. Reopening the picker must resolve the same row.
        String storedId = data.optString("id");
        if (!storedId.isEmpty()) id = storedId;
        else if (!tree.isEmpty()) id = UUID.nameUUIDFromBytes((tree + "\n" + entry)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        else id = UUID.randomUUID().toString();
        title = data.optString("title", "未命名作品");
        engine = data.optString("engine", "未知格式");
        cover = data.optString("cover");
        customCover = data.optString("customCover");
        lastPlayed = data.optLong("lastPlayed");
        favorite = data.optBoolean("favorite");
        removed = data.optBoolean("removed");
    }

    JSONObject json() throws JSONException {
        return new JSONObject()
                .put("id", id)
                .put("title", title)
                .put("tree", tree)
                .put("entry", entry)
                .put("engine", engine)
                .put("cover", cover)
                .put("customCover", customCover)
                .put("lastPlayed", lastPlayed)
                .put("favorite", favorite)
                .put("removed", removed);
    }

    // A file selected through its parent and through its own folder has different tree URIs.
    String documentId() {
        try {
            return DocumentsContract.getDocumentId(Uri.parse(entry));
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    String folder() {
        String path = documentId();
        int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : "";
    }

    String displayPath() {
        return documentId().replaceFirst("^primary:", "");
    }

    void reconnect(Game source) {
        tree = source.tree;
        entry = source.entry;
        engine = source.engine;
        cover = source.cover;
        removed = false;
    }
}

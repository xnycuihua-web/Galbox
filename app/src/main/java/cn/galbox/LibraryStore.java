package cn.galbox;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

final class LibraryStore {
    private final SharedPreferences prefs;
    final List<Game> games = new ArrayList<>();
    private String snapshot;
    boolean recovered;

    LibraryStore(SharedPreferences prefs) throws JSONException {
        this.prefs = prefs;
        String current = prefs.getString("games", "[]");
        try {
            read(current);
        } catch (JSONException broken) {
            String backup = prefs.getString("previousGames", null);
            if (backup == null) throw broken;
            read(backup);
            prefs.edit().putString("games", backup).apply();
            recovered = true;
        }
    }

    private void read(String raw) throws JSONException {
        JSONArray rows = new JSONArray(raw);
        List<Game> parsed = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) parsed.add(new Game(rows.getJSONObject(i)));
        games.clear();
        games.addAll(parsed);
        snapshot = raw;
    }

    Game find(String id) {
        for (Game game : games) if (game.id.equals(id)) return game;
        return null;
    }

    // One preferences transaction keeps the previous complete library available for recovery.
    void save() {
        JSONArray rows = new JSONArray();
        try {
            for (Game game : games) rows.put(game.json());
        } catch (JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
        String next = rows.toString();
        prefs.edit().putString("previousGames", snapshot).putString("games", next).apply();
        snapshot = next;
    }
}

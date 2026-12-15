package cn.galbox;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class PlayTime extends SQLiteOpenHelper {
    PlayTime(Context context) {
        super(context, "play-time.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE totals (game TEXT PRIMARY KEY, millis INTEGER NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {}

    void add(String game, long millis) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("INSERT OR IGNORE INTO totals VALUES (?, 0)", new Object[]{game});
            db.execSQL("UPDATE totals SET millis = millis + ? WHERE game = ?", new Object[]{millis, game});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    String duration(String game) {
        try (Cursor row = getReadableDatabase().rawQuery("SELECT millis FROM totals WHERE game = ?", new String[]{game})) {
            long seconds = row.moveToFirst() ? row.getLong(0) / 1000 : 0;
            if (seconds < 60) return seconds + " 秒";
            long minutes = seconds / 60;
            if (minutes < 60) return minutes + " 分钟";
            return minutes / 60 + " 小时 " + minutes % 60 + " 分钟";
        }
    }
}

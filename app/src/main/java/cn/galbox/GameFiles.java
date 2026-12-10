package cn.galbox;

import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

final class GameFiles {
    static File resolve(Uri entry) {
        if (entry == null
                || !"content".equals(entry.getScheme())
                || !"com.android.externalstorage.documents".equals(entry.getAuthority()))
            return null;
        try {
            String id = DocumentsContract.getDocumentId(entry);
            if (!id.startsWith("primary:")) return null;
            File root = Environment.getExternalStorageDirectory().getCanonicalFile();
            File file = new File(root, id.substring(8)).getCanonicalFile();
            if (!file.getPath().startsWith(root.getPath() + "/")
                    || !file.getName().toLowerCase(Locale.ROOT).endsWith(".xp3")
                    || !file.isFile()
                    || !file.canRead()) return null;
            return file;
        } catch (IOException | IllegalArgumentException | SecurityException e) {
            return null;
        }
    }
}

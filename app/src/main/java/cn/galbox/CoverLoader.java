package cn.galbox;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class CoverLoader {
    private final ContentResolver resolver;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> cache = new LruCache<>(32);

    CoverLoader(ContentResolver resolver) {
        this.resolver = resolver;
    }

    void loadGame(ImageView view, Game game, Runnable failed) {
        String address = game.customCover.isEmpty() ? game.cover : game.customCover;
        String entry = game.entry;
        String key = address.isEmpty() ? "auto:" + entry : address;

        view.setTag(key);
        view.setImageResource(R.drawable.hoshino);

        Bitmap cached = cache.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        work.execute(
                () -> {
                    try {
                        Bitmap image;
                        if (address.isEmpty()) {
                            java.io.File file = GameFiles.resolve(Uri.parse(entry));
                            if (file == null) throw new IOException();
                            image = GameArtwork.find(file.getParentFile());
                            if (image == null) throw new IOException();
                        } else {
                        ImageDecoder.Source source =
                                ImageDecoder.createSource(resolver, Uri.parse(address));
                        image =
                                ImageDecoder.decodeBitmap(
                                        source,
                                        (decoder, info, ignored) -> {
                                            int edge =
                                                    Math.max(
                                                            info.getSize().getWidth(),
                                                            info.getSize().getHeight());
                                            decoder.setTargetSampleSize(
                                                    Math.max(1, (edge + 319) / 320));
                                        });
                        }
                        cache.put(key, image);
                        view.post(
                                () -> {
                                    if (key.equals(view.getTag())) view.setImageBitmap(image);
                                });
                    } catch (IOException | RuntimeException e) {
                        if (failed != null)
                            view.post(
                                    () -> {
                                        if (key.equals(view.getTag())) failed.run();
                                    });
                    }
                });
    }

    void close() {
        work.shutdownNow();
    }
}

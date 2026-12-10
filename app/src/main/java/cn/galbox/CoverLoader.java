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

    void load(ImageView view, String address, Runnable failed) {
        view.setTag(address);
        view.setImageResource(R.drawable.hoshino);
        if (address.isEmpty()) return;
        Bitmap cached = cache.get(address);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        work.execute(
                () -> {
                    try {
                        ImageDecoder.Source source =
                                ImageDecoder.createSource(resolver, Uri.parse(address));
                        Bitmap image =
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
                        cache.put(address, image);
                        view.post(
                                () -> {
                                    if (address.equals(view.getTag())) view.setImageBitmap(image);
                                });
                    } catch (IOException | RuntimeException e) {
                        if (failed != null)
                            view.post(
                                    () -> {
                                        if (address.equals(view.getTag())) failed.run();
                                    });
                    }
                });
    }

    void close() {
        work.shutdownNow();
    }
}

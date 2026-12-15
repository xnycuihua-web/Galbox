package cn.galbox;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Locale;

/** Reads artwork only. Windows launchers are opened as resource containers. */
final class GameArtwork {
    static Bitmap find(File folder) throws IOException {
        File[] files = folder.listFiles(File::isFile);
        if (files == null) return null;
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File file : files) {
            String name = file.getName().toLowerCase(Locale.ROOT);
            String stem = name.replaceFirst("\\.[^.]+$", "");
            if (name.matches(".+\\.(png|jpe?g|webp|bmp)") &&
                    (stem.matches("cover|folder|title|icon|gameicon|封面") ||
                     stem.equalsIgnoreCase(folder.getName()))) {
                try {
                    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), (d, info, src) ->
                            d.setTargetSampleSize(Math.max(1, (Math.max(info.getSize().getWidth(),
                                    info.getSize().getHeight()) + 511) / 512)));
                } catch (IOException | RuntimeException ignored) {}
            }
        }
        for (File file : files) {
            if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".ico")) continue;
            try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
                GameArtwork reader = new GameArtwork(input);
                if (reader.word(0) != 0 || reader.word(2) != 1) continue;
                int count = reader.word(4);
                if (count > 96) continue;
                Bitmap best = null;
                for (int i = 0; i < count; i++) {
                    long slot = 6L + 16L * i;
                    long size = reader.number(slot + 8);
                    if (size < 40 || size > 1024 * 1024) continue;
                    byte[] bytes = new byte[(int) size];
                    input.seek(reader.number(slot + 12));
                    input.readFully(bytes);
                    Bitmap icon = decode(bytes);
                    if (icon != null && (best == null || icon.getWidth() > best.getWidth())) best = icon;
                }
                if (best != null) return best;
            } catch (IOException | RuntimeException ignored) {}
        }
        for (File file : files) {
            String name = file.getName().toLowerCase(Locale.ROOT);
            if (!name.endsWith(".exe") || name.matches(".*(unins|setup|install|config|patch|updat|crash|unpack|locale).*")) continue;
            try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
                Bitmap icon = new GameArtwork(input).readIcon();
                if (icon != null) return icon;
            } catch (IOException | RuntimeException ignored) {}
        }
        return null;
    }

    private final RandomAccessFile file;
    private long sectionTable, resources;
    private int sections;
    private GameArtwork(RandomAccessFile file) { this.file = file; }

    private int word(long offset) throws IOException {
        file.seek(offset);
        return Short.toUnsignedInt(Short.reverseBytes(file.readShort()));
    }

    private long number(long offset) throws IOException {
        file.seek(offset);
        return Integer.toUnsignedLong(Integer.reverseBytes(file.readInt()));
    }

    private long mapped(long rva) throws IOException {
        for (int i = 0; i < sections; i++) {
            long section = sectionTable + 40L * i;
            long delta = rva - number(section + 12);
            if (delta >= 0 && delta < number(section + 16)) return number(section + 20) + delta;
        }
        throw new IOException();
    }

    private int entries(long dir) throws IOException {
        int count = word(dir + 12) + word(dir + 14);
        if (count > 1024) throw new IOException();
        return count;
    }

    private Bitmap readIcon() throws IOException {
        if (word(0) != 0x5a4d) return null;
        long pe = number(60);
        if (number(pe) != 0x4550) return null;
        sections = word(pe + 6);
        if (sections > 96) return null;
        long optional = pe + 24;
        sectionTable = optional + word(pe + 20);
        int magic = word(optional);
        if (magic != 0x20b && magic != 0x10b) return null;
        long rva = number(optional + (magic == 0x20b ? 112 : 96) + 16);
        if (rva == 0) return null;
        resources = mapped(rva);
        int types = entries(resources);
        for (int i = 0; i < types; i++) {
            long slot = resources + 16 + 8L * i;
            if (number(slot) != 3) continue;
            long icons = directory(slot);
            Bitmap best = null;
            int count = Math.min(entries(icons), 96);
            for (int n = 0; n < count; n++) {
                long languages = directory(icons + 16 + 8L * n);
                if (entries(languages) == 0) continue;
                long data = resources + number(languages + 20);
                long size = number(data + 4);
                if (size < 40 || size > 1024 * 1024) continue;
                byte[] bytes = new byte[(int) size];
                file.seek(mapped(number(data)));
                file.readFully(bytes);
                Bitmap icon = decode(bytes);
                if (icon != null && (best == null || best.getWidth() < icon.getWidth())) best = icon;
            }
            return best;
        }
        return null;
    }

    private long directory(long slot) throws IOException {
        long value = number(slot + 4);
        if ((value & 0x80000000L) == 0) throw new IOException();
        return resources + (value & 0x7fffffffL);
    }

    private static Bitmap decode(byte[] bytes) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(0) == 0x474e5089) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            if (o.outWidth <= 0 || o.outWidth > 512 || o.outHeight <= 0 || o.outHeight > 512) return null;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        }
        int w = b.getInt(4), h = b.getInt(8) / 2;
        if (b.getInt(0) != 40 || b.getShort(14) != 32 || b.getInt(16) != 0 ||
                w < 1 || w > 512 || h < 1 || h > 512 || 40 + 4 * w * h > bytes.length) return null;
        int[] pixels = new int[w * h];
        boolean alpha = false;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int pixel = b.getInt(40 + 4 * ((h - y - 1) * w + x));
                pixels[y * w + x] = pixel;
                alpha |= (pixel >>> 24) != 0;
            }
        }
        if (!alpha) {
            int mask = 40 + 4 * w * h, stride = ((w + 31) / 32) * 4;
            for (int i = 0; i < pixels.length; i++) {
                int bit = i % w, offset = mask + (h - 1 - i / w) * stride + bit / 8;
                if (offset >= bytes.length || (bytes[offset] & (128 >> (bit % 8))) == 0)
                    pixels[i] |= 0xff000000;
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }
}

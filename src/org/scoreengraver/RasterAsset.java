package org.scoreengraver;

import java.util.Arrays;

/** Immutable PNG or JPEG payload with dimensions in pixels. */
public final class RasterAsset {
    static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final long MAX_PIXELS = 32_000_000L;
    private final byte[] bytes;
    private final String mime;
    private final int width, height, hash;

    private RasterAsset(byte[] bytes, String mime, int width, int height) {
        if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS)
            throw new IllegalArgumentException("Unsupported image dimensions");
        this.bytes = bytes.clone();
        this.hash = Arrays.hashCode(this.bytes);
        this.mime = mime;
        this.width = width;
        this.height = height;
    }

    private static boolean startsWith(byte[] bytes, byte[] signature) {
        for (int i = 0; i < signature.length; i++) if (bytes[i] != signature[i]) return false;
        return true;
    }

    public static RasterAsset read(byte[] bytes) {
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Image exceeds size limit");
        byte[] png = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        if (bytes.length >= 33 && startsWith(bytes, png)
                && int32(bytes, 8) == 13 && int32(bytes, 12) == 0x49484452 && completePng(bytes))
            return new RasterAsset(bytes, "image/png", int32(bytes, 16), int32(bytes, 20));
        if (bytes.length >= 4 && u8(bytes, 0) == 255 && u8(bytes, 1) == 216) {
            for (int at = 2; at + 3 < bytes.length;) {
                if (u8(bytes, at++) != 255) break;
                while (at < bytes.length && u8(bytes, at) == 255) at++;
                if (at + 2 >= bytes.length) break;
                int marker = u8(bytes, at++);
                if (marker == 217 || marker == 218) break;
                int length = u16(bytes, at);
                if (length < 2 || at + length > bytes.length) break;
                if (marker >= 192 && marker <= 207 && marker != 196 && marker != 200 && marker != 204) {
                    if (length < 8) break;
                    return new RasterAsset(bytes, "image/jpeg", u16(bytes, at + 5), u16(bytes, at + 3));
                }
                at += length;
            }
        }
        throw new IllegalArgumentException("Expected a PNG or JPEG image");
    }

    private static boolean completePng(byte[] bytes) {
        boolean pixels = false;
        for (int at = 8; at <= bytes.length - 12;) {
            int length = int32(bytes, at), type = int32(bytes, at + 4);
            if (length < 0 || length > bytes.length - at - 12) return false;
            if (type == 0x49444154) pixels = true; // IDAT
            if (type == 0x49454e44) return pixels && length == 0; // IEND
            at += length + 12;
        }
        return false;
    }

    private static int u8(byte[] bytes, int index) { return bytes[index] & 255; }
    private static int u16(byte[] bytes, int index) {
        return u8(bytes, index) << 8 | u8(bytes, index + 1);
    }
    private static int int32(byte[] bytes, int index) {
        return u16(bytes, index) << 16 | u16(bytes, index + 2);
    }

    public int width() { return width; }
    public int height() { return height; }
    public String mime() { return mime; }
    public byte[] bytes() { return bytes.clone(); }

    @Override public boolean equals(Object other) {
        return other instanceof RasterAsset asset && Arrays.equals(bytes, asset.bytes);
    }

    @Override public int hashCode() { return hash; }
}

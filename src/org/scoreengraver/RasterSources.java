package org.scoreengraver;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

/** Resolves local image references within the score directory or score archive. */
final class RasterSources {
    @FunctionalInterface
    interface Resolver {
        RasterAsset read(String source);
    }

    static final Resolver NONE = RasterSources::inline;

    private RasterSources() {}

    static Resolver local(Path score) {
        Path parent = score.toAbsolutePath().normalize().getParent();
        return source -> {
            if (source.startsWith("data:")) return inline(source);
            String name = relative(source);
            if (name == null || parent == null) return null;
            try {
                Path base = parent.toRealPath();
                Path file = base.resolve(name).normalize();
                if (!file.startsWith(base)) return null;
                file = file.toRealPath();
                if (!file.startsWith(base) || !Files.isRegularFile(file)) return null;
                try (var input = Files.newInputStream(file)) { return asset(input); }
            } catch (IOException | IllegalArgumentException unavailable) { return null; }
        };
    }

    static Resolver archive(ZipFile zip, String member) {
        int slash = member.lastIndexOf('/');
        String folder = slash < 0 ? "" : member.substring(0, slash + 1);
        return source -> {
            if (source.startsWith("data:")) return inline(source);
            String name = relative(source);
            if (name == null) return null;
            String key = folder + name;
            var entry = zip.getEntry(key);
            if (entry == null) entry = zip.getEntry("Pictures/" + name);
            if (entry == null || entry.isDirectory()) return null;
            try (var input = zip.getInputStream(entry)) {
                return asset(input);
            } catch (IOException | IllegalArgumentException unavailable) { return null; }
        };
    }

    private static RasterAsset inline(String source) {
        if (source.length() > 4L * RasterAsset.MAX_BYTES / 3 + 64) return null;
        int comma = source.indexOf(',');
        if (comma < 0) return null;
        String header = source.substring(0, comma);
        if (!header.equals("data:image/png;base64") && !header.equals("data:image/jpeg;base64")) return null;
        try {
            var image = RasterAsset.read(java.util.Base64.getDecoder().decode(source.substring(comma + 1)));
            return header.startsWith("data:" + image.mime() + ";") ? image : null;
        } catch (IllegalArgumentException invalid) { return null; }
    }

    private static String relative(String source) {
        try {
            if (source.isBlank() || source.indexOf('\\') >= 0) return null;
            URI uri = URI.create(source.replace(" ", "%20"));
            if (uri.isAbsolute() || uri.getAuthority() != null || uri.getQuery() != null || uri.getFragment() != null)
                return null;
            String name = uri.getPath();
            if (name == null || name.startsWith("/") || name.indexOf('\\') >= 0) return null;
            Path path = java.nio.file.Paths.get(name).normalize();
            if (path.isAbsolute() || path.startsWith("..")) return null;
            return path.toString().replace('\\', '/');
        } catch (IllegalArgumentException invalid) { return null; }
    }

    private static RasterAsset asset(InputStream input) throws IOException {
        byte[] bytes = JavaCompat.readAtMost(input, RasterAsset.MAX_BYTES + 1);
        if (bytes.length > RasterAsset.MAX_BYTES) return null;
        return RasterAsset.read(bytes);
    }
}

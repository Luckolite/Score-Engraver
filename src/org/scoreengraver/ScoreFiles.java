package org.scoreengraver;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/** Content-based dispatch. Archive members are read in place, never extracted. */
public final class ScoreFiles {
    private static final int MAX_SCORE = 32 * 1024 * 1024;
    private ScoreFiles() {}

    public static Score read(Path path) throws IOException, SAXException, ParserConfigurationException {
        try (var input = new BufferedInputStream(Files.newInputStream(path))) {
            input.mark(2);
            boolean archive = input.read() == 'P' && input.read() == 'K';
            input.reset();
            if (archive) return archive(path);
            return read(parse(input, MAX_SCORE), null, path, RasterSources.local(path));
        }
    }

    private static Score read(Element root, Element style, Path path, RasterSources.Resolver images) throws SAXException, IOException {
        return switch (root.getTagName()) {
            case "score-partwise", "score-timewise" -> MusicXml.read(root, images);
            case "museScore" -> MuseScore.read(root, style, PageText.fileMacros(path), images);
            default -> throw new SAXException("Unsupported score root " + root.getTagName());
        };
    }

    private static Score archive(Path path) throws IOException, SAXException, ParserConfigurationException {
        try (var zip = new ZipFile(path.toFile())) {
            ZipEntry manifest = zip.getEntry("META-INF/container.xml");
            if (manifest == null) throw new IOException("Missing score manifest");
            Element container = parse(zip.getInputStream(manifest), 512 * 1024);
            for (Element files : Xml.children(container, "rootfiles")) {
                for (Element file : Xml.children(files, "rootfile")) {
                    String name = file.getAttribute("full-path");
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (!lower.endsWith(".mscx") && !lower.endsWith(".musicxml")
                            && !lower.endsWith(".xml")) continue;
                    ZipEntry entry = zip.getEntry(name);
                    if (entry == null) throw new IOException("Missing score member");
                    Element root = parse(zip.getInputStream(entry), MAX_SCORE);
                    ZipEntry style = zip.getEntry("score_style.mss");
                    return read(root, style == null || !lower.endsWith(".mscx")
                            ? null : parse(zip.getInputStream(style), 2 * 1024 * 1024), path, RasterSources.archive(zip, name));
                }
            }
            throw new IOException("No score member in manifest");
        }
    }

    private static Element parse(InputStream input, int limit)
            throws IOException, SAXException, ParserConfigurationException {
        byte[] data = JavaCompat.readAtMost(input, limit + 1);
        if (data.length > limit) throw new IOException("Score XML exceeds size limit");
        return Xml.parse(new ByteArrayInputStream(data));
    }
}

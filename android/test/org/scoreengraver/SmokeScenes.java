package org.scoreengraver;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;

/** The same page fingerprint on a JDK and Android's runtime. */
final class SmokeScenes {
    static String fingerprint(String name, Score score, List<Pagination.Page> pages) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        int anchors = 0;
        for (var page : pages) {
            String svg = Svg.render(page.scene(), new byte[0], score.paper().spaceMm());
            digest.update(svg.getBytes(StandardCharsets.UTF_8));
            anchors += page.scene().anchors().size();
        }
        var hash = new StringBuilder();
        for (byte part : digest.digest()) hash.append(String.format(java.util.Locale.ROOT, "%02x", part & 255));
        return name + "\t" + pages.size() + "\t" + anchors + "\t" + hash;
    }

    public static void main(String[] args) throws Exception {
        for (String arg : args) {
            Path path = java.nio.file.Paths.get(arg);
            var score = ScoreFiles.read(path);
            System.out.println(fingerprint(path.getFileName().toString(), score, Layout.pages(score, score.paper())));
        }
    }
}

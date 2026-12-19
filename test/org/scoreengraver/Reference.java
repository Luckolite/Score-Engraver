package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;

/** Compare drawn symbol inventory to MuseScore SVG. Geometry is evaluated separately. */
public final class Reference {
    private static String category(Ink ink) {
        if (ink instanceof Curve c) return c.kind() == Score.CurveKind.TIE ? "TieSegment" : "SlurSegment";
        if (ink instanceof Beam) return "Beam";
        if (ink instanceof Line l && l.x() != l.endX() && l.y() != l.endY()) return "StemSlash";
        if (ink instanceof Glyph g) {
            int code = g.code();
            if (code >= 0xe240 && code <= 0xe24f) return "Hook";
            if (code >= 0xe0a2 && code <= 0xe0a4) return "Note";
            if (code >= 0xe4e3 && code <= 0xe4ea) return "Rest";
            if (code >= 0xe4a0 && code <= 0xe4bf) return "Articulation";
            if (code == 0xe1e7) return "NoteDot";
            if (code == 0xe56c) return "Ornament";
        }
        return "";
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("Input score followed by reference SVG pages");
        Map<String, Integer> reference = new TreeMap<>(), actual = new TreeMap<>();
        for (int i = 1; i < args.length; i++) {
            try (var input = Files.newInputStream(Path.of(args[i]))) {
                var nodes = Xml.parse(input).getElementsByTagName("*");
                for (int j = 0; j < nodes.getLength(); j++) {
                    var tag = nodes.item(j).getAttributes().getNamedItem("class");
                    if (tag != null) reference.merge(tag.getNodeValue(), 1, Integer::sum);
                }
            }
        }
        var scene = Layout.engrave(ScoreFiles.read(Path.of(args[0])), Layout.DEFAULT_WIDTH);
        for (Ink ink : scene.ink()) actual.merge(category(ink), 1, Integer::sum);
        int errors = 0;
        for (String key : new String[]{"Note", "Rest", "NoteDot", "SlurSegment", "TieSegment",
                "StemSlash", "Hook", "Beam", "Articulation", "Ornament"}) {
            int count = actual.getOrDefault(key, 0), target = reference.getOrDefault(key, 0);
            if (count != target) {
                System.err.printf("%s %d, reference %d%n", key, count, target);
                errors++;
            }
        }
        actual.remove("");
        System.out.println(actual);
        if (errors != 0) throw new AssertionError(errors + " category differences");
    }
}

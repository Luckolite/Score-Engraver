package org.scoreengraver;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.scoreengraver.Notation.Stem;
import static java.util.Map.entry;

/** SMuFL combining marks whose origin sits on a shaft instead of in an articulation row. */
record StemAttachment(Sign sign, MarkAppearance appearance) {
    record Sign(int code, double left, double right, double ascent, double descent) {
        double height() { return ascent + descent; }
    }
    private static final Map<String, Sign> SIGNS = Map.ofEntries(
            entry("harpStringNoiseStem", new Sign(0xe694, -.728, .724, 1.424, 1.424)),
            entry("pictRimShotOnStem", new Sign(0xe7fd, -.496, .492, .504, .504)),
            entry("pictSwishStem", new Sign(0xe808, -.992, .992, .988, .992)),
            entry("pictTurnRightStem", new Sign(0xe809, -1.736, 1.736, .528, .520)),
            entry("pictTurnLeftStem", new Sign(0xe80a, -1.736, 1.736, .528, .520)),
            entry("pictTurnRightLeftStem", new Sign(0xe80b, -1.712, 1.708, .5, .512)),
            entry("pictCrushStem", new Sign(0xe80c, -1.032, 1.012, .324, .324)),
            entry("pictDeadNoteStem", new Sign(0xe80d, -.644, .644, .644, .644)),
            entry("pluckedDampOnStem", new Sign(0xe63b, -.856, .864, .608, .608)),
            entry("vocalSprechgesang", new Sign(0xe645, -.644, .644, 1.284, .004)),
            entry("vocalHalbGesungen", new Sign(0xe64b, -.3, .3, .372, 0)),
            entry("windMultiphonicsBlackStem", new Sign(0xe607, -1.116, 1.112, 1.192, 1.172)),
            entry("windMultiphonicsWhiteStem", new Sign(0xe608, -1.196, 1.196, 1.364, 1.36)),
            entry("windMultiphonicsBlackWhiteStem", new Sign(0xe609, -1.196, 1.196, 1.372, 1.352)));
    private static final Map<Integer, Sign> GLYPHS;
    static {
        Map<Integer, Sign> glyphs = new java.util.HashMap<>();
        for (Sign sign : SIGNS.values()) glyphs.put(sign.code(), sign);
        GLYPHS = Map.copyOf(glyphs);
    }

    static boolean recognized(String name) { return SIGNS.containsKey(name); }
    static String mark(String name) { return "stem/" + name; }
    static Sign glyph(int code) { return code >= 0xe607 && code <= 0xe80d ? GLYPHS.get(code) : null; }

    static StemAttachment read(String mark) {
        int start = mark.indexOf(':') + 1;
        if (!mark.startsWith("stem/", start)) return null;
        var appearance = MarkAppearance.read(mark.substring(start));
        Sign sign = SIGNS.get(appearance.name().substring(5));
        return sign == null ? null : new StemAttachment(sign, appearance);
    }

    static List<StemAttachment> from(Collection<String> marks) {
        if (marks == null) return List.of();
        List<StemAttachment> signs = null;
        for (String mark : marks) {
            var sign = read(mark);
            if (sign == null) continue;
            if (signs == null) signs = new ArrayList<>();
            signs.add(sign);
        }
        return signs == null ? List.of() : List.copyOf(signs);
    }

    private static double height(Stem stem) {
        double height = 0;
        for (var sign : stem.attachments()) height += sign.sign.height() * sign.appearance.scale() + .22;
        return Math.max(0, height - .22) * stem.size();
    }

    private static double tipMargin(Stem stem, boolean beamed) {
        int levels = Notation.levels(stem);
        return beamed ? .05 * stem.size() + stem.note().style().beamShape().depth(levels, stem.size())
                : stem.size() * (levels > 0 ? 1.6 + .35 * (levels - 1) : .45);
    }

    static double minimum(Stem stem, boolean beamed) {
        if (stem.attachments().isEmpty()) return 0;
        double shaft = Math.abs(stem.base() - stem.edge(stem.direction()));
        return Math.max(0, height(stem) + .4 * stem.size() + tipMargin(stem, beamed) - shaft);
    }

    static void draw(List<Scene.Ink> ink, Stem stem, double tip, boolean beamed) {
        draw(ink, stem, tip, beamed, 0, 0, 0);
    }

    static void draw(List<Scene.Ink> ink, Stem stem, double tip, boolean beamed,
                     double staffTop, double staffHeight, double staffSpacing) {
        if (stem.attachments().isEmpty()) return;
        double length = Math.abs(tip - stem.base());
        double headMargin = .4 * stem.size(), tipMargin = tipMargin(stem, beamed);
        if (length < headMargin + tipMargin + .1) {
            double shrink = Math.max(0, (length - .1) / (headMargin + tipMargin));
            headMargin *= shrink;
            tipMargin *= shrink;
        }
        double available = Math.max(.1, length - headMargin - tipMargin);
        double height = height(stem);
        double fit = Math.min(1, available / height);
        double center = (tip + stem.base() + stem.direction() * (tipMargin - headMargin)) / 2;
        // Tiny stem marks disappear against a horizontal rule. Use the nearest
        // clear space when the authored shaft leaves enough room for a shift.
        if (stem.attachments().size() == 1 && height * fit < staffSpacing * .7
                && center > staffTop && center < staffTop + staffHeight) {
            double space = staffTop + (Math.floor((center - staffTop) / staffSpacing) + .5) * staffSpacing;
            double low = Math.min(tip, stem.base()) + (stem.direction() > 0 ? tipMargin : headMargin) + height * fit / 2;
            double high = Math.max(tip, stem.base()) - (stem.direction() > 0 ? headMargin : tipMargin) - height * fit / 2;
            if (space >= low && space <= high) center = space;
        }
        double y = center - height * fit / 2;
        double staffScale = stem.baseSize() == 0 ? 1 : stem.baseSize() / stem.baseNote().headScale();
        for (var attachment : stem.attachments()) {
            var sign = attachment.sign;
            var appearance = attachment.appearance;
            double scale = stem.size() * appearance.scale() * fit;
            double x = stem.axis() + appearance.position().x() * staffScale;
            ink.add(new Scene.Glyph(sign.code(), x, y + sign.ascent() * scale + appearance.position().y() * staffScale,
                    scale, appearance.argb()));
            y += (sign.height() * appearance.scale() + .22) * stem.size() * fit;
        }
    }
}

package org.scoreengraver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.TextStyle;
import static org.scoreengraver.Xml.*;

/** Per-score defaults. The text and elision runs may still override individual properties. */
final class LyricFonts {
    static final TextStyle PLAIN = new TextStyle(false, false, Lyric.SIZE);

    private LyricFonts() {}

    static final class MusicXml {
        private record Verse(String number, String name) {}
        private final List<Element> rules;
        private final Map<Verse, TextStyle> cache = new HashMap<>();

        MusicXml(Element root) {
            rules = children(root, "defaults").stream().flatMap(e -> children(e, "lyric-font").stream()).collect(JavaCompat.immutableList());
        }

        TextStyle base(Element lyric) {
            if (rules.isEmpty()) return PLAIN;
            String number = lyric.getAttribute("number");
            return cache.computeIfAbsent(new Verse(number.isBlank() ? "1" : number, lyric.getAttribute("name")), this::resolve);
        }

        private TextStyle resolve(Verse verse) {
            TextStyle style = PLAIN;
            // General defaults apply first, regardless of declaration order.
            for (int level = 0; level <= 2; level++) {
                for (Element rule : rules) {
                    String number = rule.getAttribute("number"), name = rule.getAttribute("name");
                    int specificity = (number.isBlank() ? 0 : 1) + (name.isBlank() ? 0 : 1);
                    if (specificity != level || !number.isBlank() && !number.equals(verse.number)
                            || !name.isBlank() && !name.equals(verse.name)) continue;
                    style = run(rule, style);
                }
            }
            return style;
        }

        static TextStyle run(Element item, TextStyle base) {
            var style = TextMetrics.musicXmlStyle(item, base.size());
            if (base == PLAIN) return style;
            return style.withFlags(item.hasAttribute("font-weight") ? style.bold() : base.bold(),
                    item.hasAttribute("font-style") ? style.italic() : base.italic())
                    .withFamilies(style.families().isEmpty() ? base.families() : style.families())
                    .withColor(NoteColors.color(item, base.argb()));
        }
    }

    record Native(TextStyle odd, TextStyle even, Lyric.Position above, Lyric.Position below, Lyric.DashStyle dash,
                  StyledText.NativeScale.Scope oddScope, StyledText.NativeScale.Scope evenScope) {
        static Native read(Element styles) {
            boolean modern = styles.getOwnerDocument().getDocumentElement().getAttribute("version").startsWith("4.");
            TextStyle odd = PLAIN, even = PLAIN;
            var oddScope = StyledText.NativeScale.Scope.STAFF;
            var evenScope = StyledText.NativeScale.Scope.STAFF;
            var above = Lyric.Position.standard(true);
            var below = Lyric.Position.standard(false);
            var dash = modern ? Lyric.DashStyle.NATIVE : Lyric.DashStyle.DEFAULT;
            for (Element style : children(styles, "Style")) {
                odd = apply(style, "lyricsOddFont", odd);
                even = apply(style, "lyricsEvenFont", even);
                if (has(style, "lyricsOddFontSpatiumDependent"))
                    oddScope = NativeTextSizing.scope(style, "lyricsOdd", StyledText.NativeScale.Scope.STAFF);
                if (has(style, "lyricsEvenFontSpatiumDependent"))
                    evenScope = NativeTextSizing.scope(style, "lyricsEven", StyledText.NativeScale.Scope.STAFF);
                above = placement(style, true, above);
                below = placement(style, false, below);
                dash = dash(style, dash);
            }
            return new Native(odd, even, above, below, dash, oddScope, evenScope);
        }

        private static Lyric.DashStyle dash(Element style, Lyric.DashStyle fallback) {
            double minimum = Math.max(0, decimal(style, "lyricsDashMinLength", fallback.minimumLength()));
            double maximum = Math.max(minimum, decimal(style, "lyricsDashMaxLength", fallback.maximumLength()));
            boolean limited = fallback.maximumCount() != Integer.MAX_VALUE;
            boolean limit = number(style, "lyricsLimitDashCount", limited ? 1 : 0) != 0;
            int maximumCount = limit ? Math.max(1, number(style, "lyricsMaxDashCount", limited ? fallback.maximumCount() : 1))
                    : Integer.MAX_VALUE;
            return new Lyric.DashStyle(minimum, maximum,
                    Math.max(.1, decimal(style, "lyricsDashMaxDistance", fallback.maximumDistance())),
                    Math.max(0, decimal(style, "lyricsDashPad", fallback.padding())),
                    Math.max(.01, decimal(style, "lyricsDashLineThickness", fallback.thickness())),
                    Math.max(0, decimal(style, "lyricsDashYposRatio", fallback.heightRatio())),
                    fallback.scaleHeight() || has(style, "lyricsDashYposRatio"),
                    number(style, "lyricsDashFirstAndLastGapAreHalf", fallback.halfEnds() ? 1 : 0) != 0,
                    number(style, "lyricsDashForce", fallback.force() ? 1 : 0) != 0, maximumCount);
        }

        private static Lyric.Position placement(Element style, boolean above, Lyric.Position fallback) {
            var item = children(style, above ? "lyricsPosAbove" : "lyricsPosBelow").stream().findFirst().orElse(null);
            double y = item == null || !item.hasAttribute("y") ? fallback.coordinates().staffY()
                    : NativeLinePositions.coordinate(item, "y");
            var ordered = new LabelPlacement(null, y, 0, 0, null, LabelPlacement.Vertical.BASELINE, !above, true);
            return new Lyric.Position(ordered, decimal(style, "lyricsMinTopDistance", fallback.musicGap()),
                    decimal(style, "lyricsLineHeight", fallback.lineHeight()),
                    decimal(style, "lyricsMinBottomDistance", fallback.outerGap()));
        }

        Lyric.Position position(Element node, boolean isAbove) {
            var base = isAbove ? above : below;
            var offset = children(node, "offset").stream().findFirst().orElse(null);
            boolean automatic = number(node, "autoplace", 1) != 0;
            if (offset == null && automatic) return base;
            double y = offset == null || !offset.hasAttribute("y") ? base.coordinates().staffY()
                    : NativeLinePositions.coordinate(offset, "y");
            if (offset != null && !automatic) y += (isAbove ? -1 : 1) * base.musicGap();
            var requested = new LabelPlacement(null, y, 0, 0, null, LabelPlacement.Vertical.BASELINE, !isAbove, automatic);
            return new Lyric.Position(requested, base.musicGap(), base.lineHeight(), base.outerGap());
        }

        StyledText.NativeScale.Scope scope(Element node, int verse) {
            var inherited = verse % 2 == 0 ? evenScope : oddScope;
            return NativeTextSizing.localScope(node, inherited, StyledText.NativeScale.Scope.STAFF);
        }

        TextStyle base(Element node, int verse) {
            return apply(node, "", verse % 2 == 0 ? even : odd);
        }

        private static TextStyle apply(Element node, String prefix, TextStyle base) {
            return NativeText.font(node, prefix, base, false);
        }
    }
}

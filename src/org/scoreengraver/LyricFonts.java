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
                  StyledText.NativeScale.Scope oddScope, StyledText.NativeScale.Scope evenScope, boolean defaultAbove,
                  Lyric.MelismaStyle melisma, Enclosure oddFrame, Enclosure evenFrame, double oddMusicPoints, double evenMusicPoints) {
        static Native read(Element styles) {
            String version = styles.getOwnerDocument().getDocumentElement().getAttribute("version");
            boolean modern = version.startsWith("4.");
            boolean authoredNative = !version.isBlank();
            TextStyle legacyDefault = version.startsWith("2.") ? PLAIN.withSize(2.2).withFamilies(List.of("FreeSerif", "serif")) : PLAIN;
            TextStyle odd = legacyDefault, even = legacyDefault;
            var oddScope = StyledText.NativeScale.Scope.STAFF;
            var evenScope = StyledText.NativeScale.Scope.STAFF;
            var above = authoredNative ? Lyric.Position.nativeStandard(true) : Lyric.Position.standard(true);
            var below = authoredNative ? Lyric.Position.nativeStandard(false) : Lyric.Position.standard(false);
            boolean defaultAbove = false;
            var dash = modern ? Lyric.DashStyle.NATIVE : Lyric.DashStyle.DEFAULT;
            var melisma = authoredNative ? Lyric.MelismaStyle.NATIVE : Lyric.MelismaStyle.DEFAULT;
            var oddFrame = new Enclosure(Enclosure.Shape.NONE, .2, .1, 0, NoteColors.BLACK, 0);
            var evenFrame = oddFrame;
            double oddMusicPoints = 10, evenMusicPoints = 10;
            for (Element style : children(styles, "Style")) {
                if (version.startsWith("2.")) {
                    for (Element legacy : children(style, "TextStyle")) {
                        switch (text(legacy, "name")) {
                            case "Lyrics Odd Lines" -> {
                                odd = legacyFont(legacy, odd);
                                oddScope = NativeTextSizing.localScope(legacy, oddScope, StyledText.NativeScale.Scope.STAFF);
                            }
                            case "Lyrics Even Lines" -> {
                                even = legacyFont(legacy, even);
                                evenScope = NativeTextSizing.localScope(legacy, evenScope, StyledText.NativeScale.Scope.STAFF);
                            }
                        }
                    }
                }
                odd = apply(style, "lyricsOddFont", odd);
                even = apply(style, "lyricsEvenFont", even);
                oddMusicPoints = NativeText.musicPoints(style, "lyricsOddMusicalSymbolSize", oddMusicPoints);
                evenMusicPoints = NativeText.musicPoints(style, "lyricsEvenMusicalSymbolSize", evenMusicPoints);
                if (has(style, "lyricsOddFontSpatiumDependent"))
                    oddScope = NativeTextSizing.scope(style, "lyricsOdd", StyledText.NativeScale.Scope.STAFF);
                if (has(style, "lyricsEvenFontSpatiumDependent"))
                    evenScope = NativeTextSizing.scope(style, "lyricsEven", StyledText.NativeScale.Scope.STAFF);
                above = placement(style, true, above);
                below = placement(style, false, below);
                dash = dash(style, dash);
                melisma = melisma(style, melisma);
                oddFrame = Enclosure.nativeFrame(style, "lyricsOddFrame", oddFrame);
                evenFrame = Enclosure.nativeFrame(style, "lyricsEvenFrame", evenFrame);
                defaultAbove = switch (text(style, "lyricsPlacement")) {
                    case "0", "above" -> true;
                    case "1", "below" -> false;
                    default -> defaultAbove;
                };
            }
            return new Native(odd, even, above, below, dash, oddScope, evenScope, defaultAbove, melisma, oddFrame, evenFrame, oddMusicPoints, evenMusicPoints);
        }

        private static Lyric.MelismaStyle melisma(Element style, Lyric.MelismaStyle fallback) {
            if (!fallback.nativeStyle()) return fallback;
            String value = text(style, "lyricsMelismaAlign");
            String align = value.contains(",") ? value.substring(0, value.indexOf(',')) : value;
            var horizontal = switch (align) {
                case "left" -> Scene.Align.LEFT;
                case "right" -> Scene.Align.RIGHT;
                case "center" -> Scene.Align.CENTER;
                default -> fallback.align();
            };
            return new Lyric.MelismaStyle(horizontal, Math.max(0, decimal(style, "lyricsMelismaPad", fallback.padding())),
                    Math.max(0, decimal(style, "lyricsMelismaMinLength", fallback.minimumLength())),
                    Math.max(.01, decimal(style, "lyricsLineThickness", fallback.thickness())),
                    number(style, "lyricsMelismaForce", fallback.force() ? 1 : 0) != 0, true);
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
            double x = item == null || !item.hasAttribute("x") ? fallback.coordinates().x()
                    : 2 * NativeLinePositions.coordinate(item, "x");
            var ordered = new LabelPlacement(null, y, x, 0, null, LabelPlacement.Vertical.BASELINE, !above, true);
            Double gap = fallback.wordGap();
            if (has(style, "lyricsMinDistance")) gap = Math.max(0, decimal(style, "lyricsMinDistance", .25));
            return new Lyric.Position(ordered, decimal(style, "lyricsMinTopDistance", fallback.musicGap()),
                    decimal(style, "lyricsLineHeight", fallback.lineHeight()),
                    decimal(style, "lyricsMinBottomDistance", fallback.outerGap()), gap,
                    number(style, "lyricsAlignVerseNumber", fallback.opticalVerseAlign() ? 1 : 0) != 0);
        }

        Lyric.Position position(Element node, boolean isAbove, int verse) {
            var frame = Enclosure.nativeFrame(node, "frame", verse % 2 == 0 ? evenFrame : oddFrame);
            var base = (isAbove ? above : below).withEnclosure(frame);
            var offset = children(node, "offset").stream().findFirst().orElse(null);
            boolean automatic = number(node, "autoplace", 1) != 0;
            if (offset == null && automatic) return base;
            double y = offset == null ? base.coordinates().staffY()
                    : offset.hasAttribute("y") ? NativeLinePositions.coordinate(offset, "y") : 0;
            double x = offset == null ? base.coordinates().x()
                    : offset.hasAttribute("x") ? NativeLinePositions.coordinate(offset, "x") : 0;
            var requested = new LabelPlacement(null, y, x, 0, null, LabelPlacement.Vertical.BASELINE, !isAbove, automatic);
            if (offset != null) requested = requested.withScoreCoordinates();
            return new Lyric.Position(requested, base.musicGap(), base.lineHeight(), base.outerGap(), base.wordGap(),
                    base.opticalVerseAlign(), base.enclosure());
        }

        StyledText.NativeScale.Scope scope(Element node, int verse) {
            var inherited = verse % 2 == 0 ? evenScope : oddScope;
            return NativeTextSizing.localScope(node, inherited, StyledText.NativeScale.Scope.STAFF);
        }

        double musicSize(Element node, int verse) {
            return NativeText.musicPoints(node, "musicSymbolSize", verse % 2 == 0 ? evenMusicPoints : oddMusicPoints) / 5;
        }

        TextStyle base(Element node, int verse) {
            return apply(node, "", verse % 2 == 0 ? even : odd);
        }

        private static TextStyle legacyFont(Element item, TextStyle inherited) {
            var font = NativeText.font(item, "", inherited, false);
            return font.withFlags(number(item, "bold", font.bold() ? 1 : 0) != 0,
                    number(item, "italic", font.italic() ? 1 : 0) != 0);
        }

        private static TextStyle apply(Element node, String prefix, TextStyle base) {
            return NativeText.font(node, prefix, base, false);
        }
    }
}

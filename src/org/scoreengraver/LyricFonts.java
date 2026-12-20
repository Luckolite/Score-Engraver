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
            rules = children(root, "defaults").stream().flatMap(e -> children(e, "lyric-font").stream()).toList();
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
                    .withFamilies(style.families().isEmpty() ? base.families() : style.families());
        }
    }

    record Native(TextStyle odd, TextStyle even) {
        static Native read(Element styles) {
            TextStyle odd = PLAIN, even = PLAIN;
            for (Element style : children(styles, "Style")) {
                odd = apply(style, "lyricsOddFont", odd);
                even = apply(style, "lyricsEvenFont", even);
            }
            return new Native(odd, even);
        }

        TextStyle base(Element node, int verse) {
            return apply(node, "", verse % 2 == 0 ? even : odd);
        }

        private static TextStyle apply(Element node, String prefix, TextStyle base) {
            boolean local = prefix.isEmpty();
            int flags = number(node, local ? "fontStyle" : prefix + "Style", -1);
            if (flags >= 0) base = base.withFlags((flags & 1) != 0, (flags & 2) != 0)
                    .withDecoration(TextDecoration.nativeFlags(flags));
            String face = text(node, local ? "family" : prefix + "Face");
            if (!face.isBlank()) base = base.withFamilies(TextFonts.parse(face));
            String size = text(node, local ? "size" : prefix + "Size");
            return size.isBlank() ? base : base.withSize(TextMetrics.staffSize(size, base.size()));
        }
    }
}

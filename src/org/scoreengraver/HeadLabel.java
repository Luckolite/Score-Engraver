package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** A custom MusicXML note name which has no precomposed notehead in the music font. */
public record HeadLabel(StyledText content, boolean filled) {
    static HeadLabel musicXml(Element note, Notehead shape, int value, int headColor) {
        if (shape != Notehead.NORMAL) return null;
        var label = children(note, "notehead-text").stream().findFirst().orElse(null);
        if (label == null) return null;
        boolean filled = value > 2;
        var builder = new StyledText.Builder();
        for (Element item : children(label, null)) {
            String words = item.getTextContent();
            if (item.getTagName().equals("accidental-text")) words = accidental(words.strip());
            else if (!item.getTagName().equals("display-text")) continue;
            var style = new Score.TextStyle(!"normal".equals(item.getAttribute("font-weight")),
                    "italic".equals(item.getAttribute("font-style")), MarkAppearance.fontScale(item, .55 / 4))
                    .withColor(NoteColors.color(item, filled ? 0xffffffff : headColor))
                    .withFamilies(TextFonts.parse(item.getAttribute("font-family")));
            builder.append(words, style);
        }
        StyledText content = builder.buildLine().strip();
        return content.value().isBlank() ? null : new HeadLabel(content, filled);
    }

    private static String accidental(String words) {
        return switch (words) {
            case "flat" -> "\u266d";
            case "sharp" -> "\u266f";
            case "natural" -> "\u266e";
            case "double-sharp", "sharp-sharp" -> "\u266f\u266f";
            case "double-flat", "flat-flat" -> "\u266d\u266d";
            default -> words;
        };
    }

    void draw(Drawing drawing, Scene.Glyph head) {
        double radius = Notehead.radius(head.code()) * head.scale();
        double factor = Math.min((filled ? .7 : .52) * head.verticalScale() / content.height(1),
                (filled ? 1.55 : 1.16) * radius / content.width(1));
        double center = head.x() + radius;
        double size = content.height(1) * factor;
        if (!filled) {
            // Shield a custom hollow-head label from a staff or ledger rule, without clipping the perimeter.
            double half = Math.min(.43 * radius, .5 * content.width(1) * factor + .04 * head.scale());
            double h = .13 * head.verticalScale();
            drawing.color(0xffffffff);
            drawing.begin("HeadLabelBacking", 0, true, false);
            drawing.move(center - half, head.y() - h);
            drawing.line(center + half, head.y() - h);
            drawing.line(center + half, head.y() + h);
            drawing.line(center - half, head.y() + h);
            drawing.close();
            drawing.end();
            drawing.restore();
        }
        drawing.styled(content.scaled(factor), center, head.y() + size * .32, Scene.Align.CENTER);
    }
}

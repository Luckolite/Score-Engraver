package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Jazz inflections touch one chord; a glissando instead connects two attacks. */
record ChordLine(boolean incoming, boolean upper, double length, double height, SlideStyle style, int argb, LabelPlacement position) {
    private static final StrokePattern SOLID = new StrokePattern(0, 0, StrokePattern.Cap.SQUARE);

    private enum Wave {
        SHORT(0xe5d1, 0xe5dd, 1.692, 1.86), MEDIUM(0xe5d2, 0xe5de, 3.244, 3.408), LONG(0xe5d3, 0xe5df, 4.78, 4.944);
        final int lift, fall;
        final double width, height;
        Wave(int lift, int fall, double width, double height) {
            this.lift = lift;
            this.fall = fall;
            this.width = width;
            this.height = height;
        }
        static Wave length(String value) {
            return value.equals("long") ? LONG : value.equals("medium") ? MEDIUM : SHORT;
        }
        static Wave glyph(int code) {
            for (var wave : values()) if (code == wave.lift || code == wave.fall) return wave;
            throw new IllegalArgumentException("Unknown chord-line glyph " + code);
        }
    }

    private static String mark(String name, String length, String line, boolean straight) {
        return "jazz/" + name + "/" + length + "/" + line + "/" + (straight ? "straight" : "curved");
    }

    static String musicXml(Element item) {
        boolean straight = "straight".equals(item.getAttribute("line-shape"));
        String line = item.getAttribute("line-type");
        String mark = mark(item.getTagName(), item.getAttribute("line-length"), line, straight);
        if (!line.equals("dashed") || (!item.hasAttribute("dash-length") && !item.hasAttribute("space-length")))
            return mark;
        var base = straight ? StrokePattern.TEXT : SlideStyle.CURVED;
        return mark + "/" + StrokePattern.length(item, "dash-length", base.ink()) + "/"
                + StrokePattern.length(item, "space-length", base.gap());
    }

    static String nativeMark(Element item) {
        String name = switch (Xml.text(item, "subtype")) {
            case "1", "fall" -> "falloff";
            case "2", "doit" -> "doit";
            case "3", "plop" -> "plop";
            case "4", "scoop" -> "scoop";
            default -> null;
        };
        if (name == null) return null;
        return mark(name, "", Xml.number(item, "wavy", 0) == 1 ? "wavy" : "",
                Xml.number(item, "straight", 0) == 1);
    }

    static ChordLine read(String value) {
        int start = value.indexOf(':') + 1;
        if (!value.startsWith("jazz/", start)) return null;
        var appearance = MarkAppearance.read(value);
        value = appearance.name();
        String[] fields = value.substring(start).split("/");
        if (fields.length != 5 && fields.length != 7) return null;
        boolean incoming = fields[1].equals("plop") || fields[1].equals("scoop");
        boolean upper = fields[1].equals("plop") || fields[1].equals("doit");
        double length = switch (fields[2]) {
            case "short" -> .85;
            case "long" -> 2.1;
            default -> 1.2;
        };
        double height = length * 5 / 6;
        var line = switch (fields[3]) {
            case "dashed" -> SlideLine.DASHED;
            case "dotted" -> SlideLine.DOTTED;
            case "wavy" -> SlideLine.WAVY;
            default -> SlideLine.SOLID;
        };
        var shape = fields[4].equals("straight") || line == SlideLine.WAVY ? SlideStyle.Shape.STRAIGHT
                : incoming ? SlideStyle.Shape.APPROACH : SlideStyle.Shape.RELEASE;
        var style = new SlideStyle(line, "", shape);
        if (line == SlideLine.WAVY) {
            Wave wave = Wave.length(fields[2]);
            length = wave.width;
            height = wave.height;
            style = style.withChordGlyph(incoming == upper ? wave.fall : wave.lift);
        } else if (line == SlideLine.SOLID) {
            style = new SlideStyle(line, "", shape, SOLID, .16);
        }
        if (fields.length == 7 && line == SlideLine.DASHED) {
            var stroke = new StrokePattern(Double.parseDouble(fields[5]), Double.parseDouble(fields[6]), style.stroke().cap());
            style = new SlideStyle(line, "", shape, stroke);
        }
        return new ChordLine(incoming, upper, length, height, style, appearance.argb(), appearance.position());
    }

    private double nearX(Chord chord) {
        double size = chord.size();
        double natural = incoming ? -chord.before() - .99 * size : chord.after() - chord.shift() + .99 * size;
        return (position.measureX() == null ? natural : chord.left() - Chord.STANDARD_RADIUS * size
                + position.measureX()) + position.x();
    }

    double reach(Chord chord) {
        return Math.max(0, (incoming ? -nearX(chord) : nearX(chord)) + length * chord.size());
    }

    double samePitchReach(Chord chord) {
        // The distant half of a short rough chord line is well above or below
        // a same-pitch notehead. Keep the full reach for differently pitched
        // heads, longer glyphs, and authored vertical placement.
        if ((style.chordGlyph() == Wave.SHORT.lift || style.chordGlyph() == Wave.SHORT.fall)
                && position.staffY() == null && position.y() == 0)
            return Math.max(0, (incoming ? -nearX(chord) : nearX(chord)) + .75 * chord.size());
        return reach(chord);
    }

    void place(List<Ink> ink, Chord chord, double x, double high, double low, double top) {
        double size = chord.size();
        double nearX = x + nearX(chord);
        double farX = nearX + (incoming ? -1 : 1) * length * size;
        double nearOffset = style.wavy() ? .15 : .25;
        double midShift = style.wavy() ? -.03 : 0;
        double nearY = (upper ? high : low) + ((upper ? -nearOffset : nearOffset) + midShift) * size;
        nearY = (position.staffY() == null ? nearY : top + position.staffY()) + position.y();
        double farY = nearY + (upper ? -1 : 1) * height * size;
        ink.add(incoming ? new Slide(farX, farY, nearX, nearY, style, argb) : new Slide(nearX, nearY, farX, farY, style, argb));
    }

    static void wave(Drawing drawing, Slide slide) {
        int code = slide.style().chordGlyph();
        Wave shape = Wave.glyph(code);
        double sx = Math.abs(slide.endX() - slide.x()) / shape.width;
        double sy = Math.abs(slide.endY() - slide.y()) / shape.height;
        drawing.text(Character.toString(code), Math.min(slide.x(), slide.endX()), Math.max(slide.y(), slide.endY()),
                Align.LEFT, new Drawing.Type(Drawing.Face.MUSIC, 4 * sx, false, false, 4 * sy), false);
    }

    static void draw(Drawing drawing, Slide slide) {
        double dx = slide.endX() - slide.x(), dy = slide.endY() - slide.y();
        boolean approach = slide.style().shape() == SlideStyle.Shape.APPROACH;
        drawing.begin("ChordLine", slide.style().width(), false, slide.style().stroke().fitted(slide.length() * 1.08));
        drawing.move(slide.x(), slide.y());
        drawing.cubic(slide.x() + (approach ? 0 : .5) * dx, slide.y() + (approach ? .5 : 0) * dy,
                slide.x() + (approach ? .5 : 1) * dx, slide.y() + (approach ? 1 : .5) * dy,
                slide.endX(), slide.endY());
        drawing.end();
    }
}

package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Jazz inflections touch one chord; a glissando instead connects two attacks. */
record ChordLine(boolean incoming, boolean upper, double length, SlideStyle style, int argb, LabelPlacement position) {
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
            case "short" -> 1.25;
            case "long" -> 3.3;
            default -> 1.95;
        };
        var line = switch (fields[3]) {
            case "dashed" -> SlideLine.DASHED;
            case "dotted" -> SlideLine.DOTTED;
            case "wavy" -> SlideLine.WAVY;
            default -> SlideLine.SOLID;
        };
        var shape = fields[4].equals("straight") || line == SlideLine.WAVY ? SlideStyle.Shape.STRAIGHT
                : incoming ? SlideStyle.Shape.APPROACH : SlideStyle.Shape.RELEASE;
        var style = new SlideStyle(line, "", shape);
        if (fields.length == 7 && line == SlideLine.DASHED) {
            var stroke = new StrokePattern(Double.parseDouble(fields[5]), Double.parseDouble(fields[6]), style.stroke().cap());
            style = new SlideStyle(line, "", shape, stroke);
        }
        return new ChordLine(incoming, upper, length, style, appearance.argb(), appearance.position());
    }

    double reserve(Chord chord) {
        double flank = incoming ? chord.before() : chord.after() - chord.shift();
        double natural = flank + .99 * chord.size();
        double near = position.measureX() == null ? natural
                : (incoming ? -1 : 1) * (chord.left() - Chord.STANDARD_RADIUS * chord.size() + position.measureX());
        near += (incoming ? -1 : 1) * position.x();
        return flank + (length + .6) * chord.size() + Math.max(0, near - natural);
    }

    void place(List<Ink> ink, Chord chord, double x, double high, double low, double top) {
        double size = chord.size();
        double nearX = incoming ? x - chord.before() - .99 * size : x + chord.after() - chord.shift() + .99 * size;
        nearX = (position.measureX() == null ? nearX : x + chord.left() - Chord.STANDARD_RADIUS * size
                + position.measureX()) + position.x();
        double farX = nearX + (incoming ? -1 : 1) * length * size;
        double nearY = (upper ? high : low) + (upper ? -.23 : .23) * size;
        nearY = (position.staffY() == null ? nearY : top + position.staffY()) + position.y();
        double farY = nearY + (upper ? -1 : 1) * Math.min(length, 1.65) * size;
        ink.add(incoming ? new Slide(farX, farY, nearX, nearY, style, argb) : new Slide(nearX, nearY, farX, farY, style, argb));
    }

    static void draw(Drawing drawing, Slide slide) {
        double dx = slide.endX() - slide.x(), dy = slide.endY() - slide.y();
        boolean approach = slide.style().shape() == SlideStyle.Shape.APPROACH;
        drawing.begin("ChordLine", slide.style().width(), false, slide.style().stroke().fitted(slide.length() * 1.08));
        drawing.move(slide.x(), slide.y());
        drawing.cubic(slide.x() + (approach ? .1 : .46) * dx, slide.y() + (approach ? .57 : .04) * dy,
                slide.endX() - (approach ? .46 : .1) * dx, slide.endY() - (approach ? .04 : .57) * dy,
                slide.endX(), slide.endY());
        drawing.end();
    }
}

package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;

/** A scale change around the shared rhythmic column and fixed staff top. */
record StaffCoordinates(double column, double top, double factor) {
    static final StaffCoordinates IDENTITY = new StaffCoordinates(0, 0, 1);

    StaffCoordinates {
        if (!(factor > 0) || !Double.isFinite(factor)) throw new IllegalArgumentException("Invalid local staff scale");
    }

    double x(double value) { return factor == 1 ? value : column + (value - column) * factor; }
    double y(double value) { return factor == 1 ? value : top + (value - top) * factor; }
    double length(double value) { return value * factor; }

    Scaled transform(List<Ink> items) {
        return new Scaled(column * (1 - factor), top * (1 - factor), factor, items);
    }

    Ink ink(Ink item) {
        if (factor == 1) return item;
        if (item instanceof Line line) {
            var pattern = line.stroke();
            if (!pattern.solid()) pattern = new StrokePattern(length(pattern.ink()), length(pattern.gap()), pattern.cap());
            return new Line(x(line.x()), y(line.y()), x(line.endX()), y(line.endY()), length(line.thickness()),
                    line.role(), pattern, line.argb());
        }
        if (item instanceof AmbitusMark mark)
            return new AmbitusMark(mark.parts().stream().map(this::ink).collect(JavaCompat.immutableList()),
                    x(mark.left()), x(mark.right()), y(mark.top()), y(mark.bottom()));
        if (item instanceof SymbolMark mark)
            return new SymbolMark((Glyph) ink(mark.glyph()), x(mark.left()), x(mark.right()),
                    y(mark.top()), y(mark.bottom()), mark.role());
        if (item instanceof PageFrame frame) return frame.placed(x(frame.x()), y(frame.y()), factor);
        if (item instanceof Caption caption) {
            var enclosure = caption.enclosure();
            if (enclosure.visible()) enclosure = enclosure.withPadding(length(enclosure.padding()))
                    .withStroke(length(enclosure.stroke())).scaleRadius(factor);
            var content = caption.role() == Credits.Role.LYRIC ? caption.content().scaledForStaff(factor) : caption.content().scaled(factor);
            Double lyricHalfWidth = caption.lyricHalfWidth() == null ? null : length(caption.lyricHalfWidth());
            return new Caption(caption.role(), content, x(caption.x()), y(caption.y()), length(caption.size()),
                    caption.align(), enclosure, length(caption.frameStroke()), lyricHalfWidth);
        }
        if (item instanceof Raster image)
            return new Raster(x(image.x()), y(image.y()), length(image.width()), length(image.height()), image.asset(), image.pageCredit());
        Ink flat = ScaledObstacles.place(item, transform(List.of()));
        return flat == null ? transform(List.of(item)) : flat;
    }

    Anchor anchor(Anchor original) {
        if (factor == 1) return original;
        return new Anchor(original.staff(), original.bar(), original.index(), original.x(), y(original.y()),
                top, x(original.headX()), original.stem(), original.staffScale() * factor,
                x(original.stemX()), length(original.stemWidth()));
    }

    Chord chord(Chord original) {
        if (factor == 1) return original;
        var heads = original.heads().stream().map(head -> new Chord.Head(head.index(), length(head.offset()),
                length(head.y()), length(head.accidental()), length(head.dotShift()), length(head.dotY()), head.shared()))
                .collect(JavaCompat.immutableList());
        double placement = original.event().style().placement().chord().x();
        double shift = length(original.shift() + placement) - placement;
        return new Chord(original.event(), heads, original.group(), original.direction(), length(original.size()),
                length(original.high()), length(original.low()), length(original.left()), length(original.right()),
                length(original.before()), length(original.after()), shift, length(original.dotOrigin()));
    }
}

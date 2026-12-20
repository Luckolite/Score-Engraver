package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.Slide;
import static org.scoreengraver.Score.Offset;

/** Authored native line tip translations for each printed fragment. */
public record SlidePlacement(List<Segment> segments, double continuationY) {
    public static final SlidePlacement NONE = new SlidePlacement(List.of(), 0);

    public record Segment(Offset start, Offset end) {}
    private static final Segment ZERO = new Segment(Offset.ZERO, Offset.ZERO);

    public SlidePlacement { segments = List.copyOf(segments); }

    static SlidePlacement nativeScore(Element mark) { return nativeScore(mark, true); }

    static SlidePlacement nativeScore(Element mark, boolean globalOffset) {
        var global = globalOffset ? NativeLinePositions.style(mark, "offset") : null;
        double y = global == null || global.y() == null ? 0 : global.y();
        var segments = new ArrayList<Segment>();
        for (Element item : Xml.children(mark, "Segment")) {
            var source = NativeLinePositions.segment(item, new NativeLinePositions.Segment(0, y, 0, true), true);
            if (source.y() != null) y = source.y();
            segments.add(new Segment(new Offset(source.x(), y), new Offset(source.endX(), source.endY())));
        }
        return segments.isEmpty() && y == 0 ? NONE : new SlidePlacement(segments, y);
    }

    Segment segment(int index) {
        if (index < segments.size()) return segments.get(index);
        if (continuationY == 0) return ZERO;
        Offset offset = new Offset(0, continuationY);
        return new Segment(offset, offset);
    }

    Offset finalEnd() { return segment(Math.max(0, segments.size() - 1)).end(); }

    Slide apply(Slide slide, int index, double scale) {
        if (index >= segments.size() && continuationY == 0) return slide;
        Segment segment = segment(index);
        if (segment.start.equals(Offset.ZERO) && segment.end.equals(Offset.ZERO)) return slide;
        double x = slide.x() + scale * segment.start.x(), endX = slide.endX() + scale * segment.end.x();
        if (endX <= x + .1) { x = slide.x(); endX = slide.endX(); }
        return new Slide(x, slide.y() + scale * segment.start.y(), endX,
                slide.endY() + scale * segment.end.y(), slide.style(), slide.argb());
    }
}

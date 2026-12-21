package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Physical printed intervals of one staff section, before staff scaling. */
final class TimedStaffInk {
    private record Span(double left, double right) {}
    private final List<HorizontalClip> windows = new ArrayList<>();

    void add(double left, double right) {
        if (!(right > left)) return;
        int last = windows.size() - 1;
        if (last >= 0 && windows.get(last).right() >= left - 1e-8) {
            HorizontalClip prior = windows.get(last);
            windows.set(last, new HorizontalClip(prior.left(), Math.max(prior.right(), right)));
        } else windows.add(new HorizontalClip(left, right));
    }

    void apply(List<Ink> ink, int first) {
        var ranges = List.copyOf(windows);
        for (int i = ink.size() - 1; i >= first; i--) {
            Ink item = ink.get(i);
            if (item instanceof Label label && label.mark() == Score.Mark.LEGATO) {
                double center = label.x() + label.value().length() * .46;
                if (windows.stream().noneMatch(window -> window.left() <= center && window.right() >= center)) ink.remove(i);
                continue;
            }
            Span span = span(item);
            if (span == null) continue;
            if (windows.stream().anyMatch(window -> window.left() <= span.left() && window.right() >= span.right()))
                continue;
            if (windows.stream().noneMatch(window -> window.left() < span.right() && window.right() > span.left()))
                ink.remove(i);
            else ink.set(i, new Clipped(item, ranges));
        }
    }

    private static Span span(Ink item) {
        if (item instanceof Curve curve) {
            double left = Math.min(curve.x(), curve.endX() - curve.rightArm());
            double right = Math.max(curve.endX(), curve.x() + curve.arm());
            return padded(left, right, Math.max(curve.thickness(), curve.strokeWidth()));
        }
        if (item instanceof Hairpin hairpin) return padded(hairpin.x(), hairpin.endX(), hairpin.width() + .5);
        if (item instanceof Ottava octave) return padded(octave.x(), octave.endX(), 1.5);
        if (item instanceof ExtensionLine extension) return padded(extension.x(), extension.endX(), 1.5);
        if (item instanceof TupletMark tuplet) return padded(tuplet.left(), tuplet.right(), Math.max(.3, tuplet.halfLabel()));
        if (item instanceof BendStroke bend) return new Span(bend.left(), bend.right());
        if (item instanceof Slide slide) return padded(slide.x(), slide.endX(), slide.clearance() + slide.captionClearance());
        if (item instanceof Beam beam) return padded(beam.x(), beam.endX(), Math.abs(beam.thickness()));
        if (item instanceof Line line && line.role() == LineRole.PLAIN && Math.abs(line.endX() - line.x()) > .1)
            return padded(line.x(), line.endX(), line.thickness());
        if (item instanceof ExtensionFragment fragment) return fragmentSpan(fragment);
        return null;
    }

    private static Span fragmentSpan(ExtensionFragment fragment) {
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        for (Ink item : fragment.parts()) {
            Span bounds = span(item);
            if (bounds == null && item instanceof Line line)
                bounds = padded(line.x(), line.endX(), line.thickness());
            if (bounds == null && item instanceof Glyph glyph) {
                var metrics = SmuflGlyphs.find(glyph.code());
                if (metrics != null) {
                    double x = glyph.x() + metrics.left() * glyph.scale();
                    bounds = padded(x, x + metrics.width() * glyph.scale(), .08);
                }
            }
            if (bounds == null && item instanceof Label label) {
                double width = label.content().width(label.style().size(), TextMetrics::instrumentEms);
                for (var row : label.rows()) width = Math.max(width, row.width(label.style().size(), TextMetrics::instrumentEms));
                bounds = padded(label.x(), label.x() + width * 1.15, .5);
            }
            if (bounds == null) return new Span(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
            left = Math.min(left, bounds.left());
            right = Math.max(right, bounds.right());
        }
        return new Span(left, right);
    }

    private static Span padded(double first, double last, double padding) {
        return new Span(Math.min(first, last) - padding, Math.max(first, last) + padding);
    }
}

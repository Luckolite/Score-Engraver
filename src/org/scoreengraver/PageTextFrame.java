package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;

/** Fit a native page text enclosure to the actual caption ink. */
final class PageTextFrame {
    private PageTextFrame() {}

    static PageFrame around(List<Caption> captions, Enclosure enclosure, double strokeScale) {
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (var caption : captions) {
            var optical = NativeFrameMetrics.measure(caption.content(), caption.size());
            double x = caption.x() - switch (caption.align()) {
                case LEFT -> 0;
                case CENTER -> optical.width() / 2;
                case RIGHT -> optical.width();
            };
            left = Math.min(left, x);
            right = Math.max(right, x + optical.width());
            top = Math.min(top, caption.y() - optical.rise());
            bottom = Math.max(bottom, caption.y() + optical.drop());
        }
        var padded = enclosure.withPadding(enclosure.padding() + enclosure.stroke() / 2);
        var box = TextFrame.fit(padded, right - left, bottom - top, 0, 0, List.of());
        return new PageFrame(captions.get(0).role(), (left + right - box.width()) / 2,
                (top + bottom - box.height()) / 2, box.width(), box.height(), enclosure.withStroke(enclosure.stroke() * strokeScale));
    }
}

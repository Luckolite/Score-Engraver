package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Credits.Role;

/** Typeset the title block in physical point sizes, reserving space before pagination. */
final class Heading {
    private final double left, right, top, capacity, unitsPerPoint, spaceMm;
    private final List<Credits.Entry> credits;

    Heading(List<Credits.Entry> credits, Paper paper, double width) {
        this(credits, paper, width, new Paper.Margins(0, 0, 0, 0));
    }

    private Heading(List<Credits.Entry> credits, Paper paper, double width, Paper.Margins margins) {
        this.credits = credits;
        top = paper.top();
        capacity = paper.capacity();
        left = paper.left() + margins.left() / paper.spaceMm();
        right = width - paper.right() - margins.right() / paper.spaceMm();
        if (left >= right) throw new IllegalArgumentException("Frame margins exceed printable width");
        spaceMm = paper.spaceMm();
        unitsPerPoint = 25.4 / (72 * spaceMm);
    }

    double above(List<Ink> ink, double edge) {
        return above(ink, edge, 0, 2, false);
    }

    // Resolve page anchors before pagination. A wrapped or overlapping line
    // displaces only the following text in its horizontal range.
    private double positioned(List<Ink> ink, double edge, double reserved, double byline, List<Row> rows) {
        record Box(double left, double right, double top, double bottom) {}
        var boxes = new ArrayList<Box>();
        int start = ink.size();
        double depth = 0, natural = 0;
        Role previous = null;
        for (var row : rows) {
            if (row.role != previous && (row.role == Role.LYRICIST || row.role == Role.COMPOSER
                    || row.role == Role.ARRANGER && previous != Role.COMPOSER)) natural = byline;
            previous = row.role;
            var pos = row.position;
            Align align = pos != null && pos.align() != null ? pos.align() : switch (row.role) {
                case LYRICIST -> Align.LEFT;
                case COMPOSER, ARRANGER -> Align.RIGHT;
                default -> Align.CENTER;
            };
            double fraction = switch (align) {
                case LEFT -> 0;
                case CENTER -> .5;
                case RIGHT -> 1;
            };
            double width = row.text.width(row.size);
            double anchor = pos != null && pos.x() != null ? pos.x() : left + fraction * (right - left);
            double x = Math.max(left, Math.min(right - width, anchor - fraction * width));
            double y = natural;
            natural += row.advance();
            boolean positioned = false;
            if (pos != null && pos.y() != null) {
                double requested = pos.y() - top - row.anchorInset(pos.baselineFraction());
                if (requested + (row.opticalInk == null ? row.size : row.collisionHeight()) < capacity / 2) {
                    y = Math.max(0, requested);
                    positioned = true;
                }
            }
            for (var prior : boxes)
                if (prior.left < x + width && x < prior.right && y < prior.bottom
                        && prior.top < y + row.collisionHeight()) y = prior.bottom;
            boxes.add(new Box(x, x + width, y, y + row.collisionHeight()));
            boxes.sort(java.util.Comparator.comparingDouble(Box::top));
            double baseline = y + row.rise();
            if (positioned && row.opticalInk == null && pos.baselineFraction() != .91) {
                var bounds = TextMetrics.inkBounds(row.text, row.size);
                double verticalAnchor = y + pos.baselineFraction() * row.size;
                double ascent = bounds.rise(), descent = bounds.drop();
                if (pos.baselineFraction() == 0) baseline = verticalAnchor + ascent;
                else if (pos.baselineFraction() == 1) baseline = verticalAnchor - descent;
                else baseline = verticalAnchor + (ascent - descent) / 2;
            }
            ink.add(new Caption(row.role, row.text, x + fraction * width, baseline, row.size, align));
            depth = Math.max(depth, y + row.advance());
        }
        // Absorb small offsets in the normal gap before moving the music.
        double origin = edge - Math.max(reserved, depth + .5);
        StaffShift.move(ink.subList(start, ink.size()), new ArrayList<>(), origin);
        return origin;
    }

    private double above(List<Ink> ink, double edge, double minimum, double gap, boolean section) {
        double bottom = edge - gap;
        // Work upwards from the music. The two attribution columns share their top.
        var lyrics = lines(Role.LYRICIST);
        var music = lines(Role.COMPOSER, Role.ARRANGER);
        var titles = section ? lines(Role.TITLE, Role.SUBTITLE, Role.RIGHTS) : lines(Role.TITLE, Role.SUBTITLE);
        double byline = bottom - Math.max(height(lyrics), height(music));
        double separation = byline < bottom && !titles.isEmpty() ? .55 : 0;
        double y = Math.min(byline - separation - height(titles), bottom - minimum);
        if (credits.stream().anyMatch(c -> c.position() != null)) {
            var rows = new ArrayList<>(titles);
            rows.addAll(lyrics);
            rows.addAll(music);
            return positioned(ink, edge, edge - y, byline - y, rows);
        }
        draw(ink, lyrics, left, byline, Align.LEFT);
        draw(ink, music, right, byline, Align.RIGHT);
        draw(ink, titles, (left + right) / 2, y, Align.CENTER);
        return y == bottom ? edge : y;
    }

    // A modern frame keeps clearance from projected notation. This is a soft
    // preference because a tightly authored page may use that spare space.
    static double frameInkClearance(List<SystemLayout.Frame> frames, List<Credits.Entry> opening, double staffClearance,
                                    Paper paper, double width) {
        var frame = frames.get(frames.size() - 1);
        if (!frame.modernGaps() || !Double.isFinite(staffClearance)) return 0;
        var entries = frames.size() == 1 && !opening.isEmpty() ? opening : frame.entries();
        boolean content = !entries.isEmpty() || !frame.images().isEmpty() || !frame.horizontalChildren().isEmpty();
        // Attribution rows already carry their own measured clearance below the title.
        boolean attribution = entries.stream().anyMatch(entry -> entry.role() == Role.COMPOSER
                || entry.role() == Role.ARRANGER || entry.role() == Role.LYRICIST || entry.role() == Role.RIGHTS);
        if (!content || attribution) return 0;
        double natural = Math.max(0, frame.bottomGap() - staffClearance);
        double preference = Math.max(0, Math.min(frame.bottomGap(), 2.5) - natural);
        if (nativeTextFrame(frame, entries)) {
            var block = new Heading(entries, paper, width, frame.marginsMm());
            double available = block.nativePlan(frame.height(), frame.autoSize()).available();
            double intrusion = Math.max(0, staffClearance - frame.bottomGap());
            return Math.max(0, intrusion + preference - available) - Math.max(0, intrusion - available);
        }
        return preference;
    }

    private static boolean nativeTextFrame(SystemLayout.Frame frame, List<Credits.Entry> entries) {
        return frame.positionedText() && entries.stream().anyMatch(entry -> entry.framePosition() != null);
    }

    // Stack from the following system upwards so adjacent frames retain file order.
    static double frames(List<Ink> ink, List<SystemLayout.Frame> frames, double edge,
                         Paper paper, double width, List<Credits.Entry> opening) {
        return frames(ink, frames, edge, paper, width, opening, Double.POSITIVE_INFINITY);
    }

    static double frames(List<Ink> ink, List<SystemLayout.Frame> frames, double edge,
                         Paper paper, double width, List<Credits.Entry> opening, double staffClearance) {
        for (int i = frames.size() - 1; i >= 0; i--) {
            var frame = frames.get(i);
            var entries = frame.entries();
            if (i == 0 && !opening.isEmpty()) {
                if (frames.size() == 1) entries = opening;
                else {
                    var first = new ArrayList<>(entries);
                    for (var entry : opening)
                        if (frames.stream().noneMatch(f -> f.entries().contains(entry))) first.add(entry);
                    entries = first;
                }
            }
            var margins = frame.marginsMm();
            var block = new Heading(entries, paper, width, margins);
            double top = margins.top() / paper.spaceMm(), bottom = margins.bottom() / paper.spaceMm();
            double minimum = frame.autoSize() ? 0 : Math.max(0, frame.height() - top - bottom);
            for (HorizontalFrame child : frame.horizontalChildren()) minimum = Math.max(minimum, child.naturalHeight(paper));
            double textEdge = edge - bottom;
            double gap;
            boolean nativeText = nativeTextFrame(frame, entries);
            if (i + 1 < frames.size()) gap = frame.gapToNext(frames.get(i + 1));
            else if (nativeText && Double.isFinite(staffClearance))
                gap = frame.bottomGap() - staffClearance;
            else if (frame.separateGaps() && Double.isFinite(staffClearance))
                gap = Math.min(frame.bottomGap(), 2);
            else if (frame.modernGaps() && Double.isFinite(staffClearance))
                gap = Math.max(0, frame.bottomGap() - staffClearance);
            else gap = frame.horizontalChildren().isEmpty() ? frame.bottomGap()
                    : Math.max(frame.bottomGap(), frame.interFrameGap() - staffClearance);
            double contentBottom = textEdge - gap;
            if (!frame.images().isEmpty()) {
                double imageTop = block.imagesAbove(ink, frame.images(), textEdge - gap);
                minimum = Math.max(0, minimum - (textEdge - imageTop));
                textEdge = imageTop;
                gap = entries.isEmpty() ? 0 : .5;
            }
            double contentTop;
            if (nativeText)
                contentTop = block.nativeFrame(ink, textEdge - gap, frame.height(), frame.autoSize(), Math.max(0, -gap));
            else contentTop = block.above(ink, textEdge, minimum, gap, opening.isEmpty());
            if (!frame.horizontalChildren().isEmpty())
                new HorizontalFrame.Placement(frame.horizontalChildren(), block.left).draw(ink, contentTop, contentBottom,
                        paper, block.left, block.right);
            // Keep the leading legacy gap as a page or system spacing preference.
            double before = i == 0 && (frame.modernGaps()
                    || frame.separateGaps() && Double.isFinite(staffClearance)) ? 0 : frame.topGap();
            edge = contentTop - top - before;
        }
        return edge;
    }

    private record NativeBlock(Credits.FramePosition position, List<Row> rows, double depth) {}
    private record NativePlan(List<NativeBlock> blocks, double height, double available) {}

    private NativePlan nativePlan(double height, boolean autoSize) {
        List<NativeBlock> blocks = new ArrayList<>();
        double width = right - left;
        for (var entry : credits) {
            var position = entry.framePosition();
            if (position == null) position = Credits.FramePosition.defaults(entry.role());
            var rows = rows(entry, width);
            if (rows.isEmpty()) continue;
            Row last = rows.get(rows.size() - 1);
            double rowHeight = height(rows);
            double depth = rowHeight - .29 * last.size;
            if (last.opticalInk != null)
                depth = Math.max(depth, rowHeight - last.advance() + last.opticalInk.rise() + last.opticalInk.drop());
            if (position.enclosure().visible()) {
                var frame = textFrame(position, captions(rows, 0, 0, position.align()));
                depth = Math.max(depth, frame.bottom() - frame.top());
            }
            blocks.add(new NativeBlock(position, rows, depth));
            if (autoSize) height = Math.max(height, depth);
        }
        // Projecting notation may occupy unused space below a top-aligned
        // title, while actual text maintains its staff clearance.
        double textBottom = 0;
        for (var block : blocks) {
            double y = block.position().yMm() / spaceMm;
            textBottom = Math.max(textBottom, nativeTop(block.position(), height, block.depth(), block.rows()) + y + block.depth());
        }
        return new NativePlan(blocks, height, Math.max(0, height - textBottom - .5));
    }

    private double nativeFrame(List<Ink> ink, double bottom, double height, boolean autoSize, double intrusion) {
        var plan = nativePlan(height, autoSize);
        height = plan.height();
        bottom -= Math.max(0, intrusion - plan.available());
        double start = bottom - height;
        for (var block : plan.blocks()) {
            var position = block.position();
            double x = switch (position.align()) {
                case LEFT -> left;
                case CENTER -> (left + right) / 2;
                case RIGHT -> right;
            };
            x += position.xMm() / spaceMm;
            double y = nativeTop(position, height, block.depth(), block.rows());
            double rowTop = start + y + position.yMm() / spaceMm;
            if (!position.enclosure().visible()) draw(ink, block.rows(), x, rowTop, position.align());
            else {
                var group = captions(block.rows(), x, rowTop, position.align());
                var frame = textFrame(position, group);
                // The authored optical anchor can place a large circle above the physical page.
                // Shift the complete enclosure and its text together only by the unavoidable amount.
                double shift = Math.max(0, start - top - frame.top());
                if (shift > 0) {
                    group = captions(block.rows(), x, rowTop + shift, position.align());
                    frame = textFrame(position, group);
                }
                ink.add(frame);
                ink.addAll(group);
            }
        }
        return start;
    }

    private PageFrame textFrame(Credits.FramePosition position, List<Caption> captions) {
        double strokeScale = position.staffDependent() ? 1 : TextMetrics.NATIVE_REFERENCE_SPACE_MM / spaceMm;
        return PageTextFrame.around(captions, position.enclosure(), strokeScale);
    }

    private static List<Caption> captions(List<Row> rows, double x, double y, Align align) {
        List<Caption> captions = new ArrayList<>();
        draw(captions, rows, x, y, align);
        return captions;
    }

    private static double nativeTop(Credits.FramePosition placement, double height, double depth, List<Row> rows) {
        return switch (placement.vertical()) {
            case TOP -> 0;
            case MIDDLE -> (height - depth) / 2;
            case BOTTOM -> height - depth;
            case BASELINE -> -rows.get(0).rise();
        };
    }

    private double imagesAbove(List<Ink> ink, List<SystemLayout.FrameImage> images, double bottom) {
        var placed = new ArrayList<Raster>();
        double height = 0;
        for (var item : images) {
            var image = item.image();
            double ratio = Math.min(1, (right - left) / image.width());
            double width = image.width() * ratio, tall = image.height() * ratio;
            double x = item.x() == null ? (left + right - width) / 2 : left + item.x();
            x = Math.max(left, Math.min(x, right - width));
            placed.add(new Raster(x, item.y(), width, tall, image.asset()));
            height = Math.max(height, item.y() + tall);
        }
        double top = bottom - height;
        for (var image : placed) ink.add(StaffShift.shift(image, 0, top));
        return top;
    }

    static double trailing(List<Ink> ink, List<SystemLayout.Frame> frames, double edge,
                           Paper paper, double width) {
        if (frames.isEmpty()) return edge;
        return standalone(ink, frames, edge + 2, paper, width);
    }

    static double standalone(List<Ink> ink, List<SystemLayout.Frame> frames, double top,
                             Paper paper, double width) {
        int start = ink.size();
        double height = -frames(ink, frames, 0, paper, width, List.of());
        double bottom = top + height;
        StaffShift.move(ink.subList(start, ink.size()), new ArrayList<>(), bottom);
        return bottom;
    }

    double below(List<Ink> ink, double edge) {
        var rights = lines(Role.RIGHTS);
        if (rights.isEmpty()) return edge;
        draw(ink, rights, (left + right) / 2, edge + 2, Align.CENTER);
        return edge + 2 + height(rights);
    }

    private record Row(Role role, StyledText text, double size, Credits.Position position, TextMetrics.InkBounds opticalInk) {
        Row(Role role, StyledText text, double size, Credits.Position position) {
            this(role, text, size, position, NativeFrameMetrics.richBounds(text, size));
        }
        double rise() { return opticalInk == null ? size * .91 : opticalInk.rise(); }
        double collisionHeight() { return opticalInk == null ? size * 1.06 : Math.max(size * 1.06, opticalInk.rise() + opticalInk.drop()); }
        double advance() { return opticalInk == null ? size * 1.23 : Math.max(size * 1.23, collisionHeight() + size * .17); }
        double anchorInset(double fraction) {
            if (opticalInk == null) return fraction * size;
            if (fraction == .91) return opticalInk.rise();
            return fraction * (opticalInk.rise() + opticalInk.drop());
        }
    }

    private static double height(List<Row> rows) {
        return rows.stream().mapToDouble(Row::advance).sum();
    }

    private static void draw(List<? super Caption> ink, List<Row> rows, double x, double y, Align align) {
        for (var row : rows) {
            ink.add(new Caption(row.role, row.text, x, y + row.rise(), row.size, align));
            y += row.advance();
        }
    }

    private List<Row> rows(Credits.Entry entry, double width) {
        boolean dependent = entry.content().nativeScale().scope() == StyledText.NativeScale.Scope.SCORE
                || entry.framePosition() != null && entry.framePosition().staffDependent();
        double unit = dependent ? 25.4 / (72 * TextMetrics.NATIVE_REFERENCE_SPACE_MM) : unitsPerPoint;
        double size = entry.points() * unit;
        var content = entry.content().scaled(unit);
        var rows = new ArrayList<Row>();
        for (var line : content.wrap(width, size)) {
            double scale = Math.min(1, width / line.width(size));
            var contentLine = line.scaled(scale);
            double rowSize = line.height(size) * scale;
            var row = new Row(entry.role(), contentLine, rowSize, entry.position());
            if (row.opticalInk == null && entry.framePosition() != null && entry.framePosition().enclosure().visible()) {
                var measured = NativeFrameMetrics.measure(contentLine, rowSize);
                row = new Row(entry.role(), contentLine, rowSize, entry.position(),
                        new TextMetrics.InkBounds(measured.rise(), measured.drop()));
            }
            rows.add(row);
        }
        return rows;
    }

    private List<Row> lines(Role... roles) {
        var rows = new ArrayList<Row>();
        boolean split = credits.stream().anyMatch(c -> c.role() == Role.LYRICIST)
                && credits.stream().anyMatch(c -> c.role() == Role.COMPOSER || c.role() == Role.ARRANGER);
        for (Role role : roles) {
            double width = right - left;
            if (split && (role == Role.COMPOSER || role == Role.ARRANGER || role == Role.LYRICIST))
                width = width * .48;
            for (var entry : credits) {
                if (entry.role() != role) continue;
                rows.addAll(rows(entry, width));
            }
        }
        return rows;
    }
}

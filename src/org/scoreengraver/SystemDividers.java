package org.scoreengraver;

import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Staff-space system separators, drawn only between printed systems on the same page. */
public record SystemDividers(Pair defaults, Map<Integer, Pair> overrides) {
    static final SystemDividers NONE = new SystemDividers(Pair.NONE, Map.of());

    public SystemDividers {
        java.util.Objects.requireNonNull(defaults);
        overrides = Map.copyOf(overrides);
    }

    record Bounds(double left, double right, double top, double bottom) {}

    record Pair(Side left, Side right) {
        static final Pair NONE = new Pair(null, null);
        boolean visible() { return left != null || right != null; }

        static Pair xml(Element item) {
            var left = children(item, "left-divider");
            var right = children(item, "right-divider");
            return new Pair(left.isEmpty() ? null : Side.xml(left.get(0)),
                    right.isEmpty() ? null : Side.xml(right.get(0)));
        }
    }

    record Side(int glyph, double scale, double points, boolean nativeStyle, boolean alignToBarline,
                Align align, LabelPlacement.Vertical vertical, double x, Double staffY, double y, int color) {
        Side {
            if (!(scale > 0 && Double.isFinite(scale + points + x + y)) || points < 0
                    || staffY != null && !Double.isFinite(staffY))
                throw new IllegalArgumentException("Invalid system divider dimensions");
        }

        static Side nativeStyle(Element style, String prefix, boolean left) {
            if (number(style, prefix, 0) == 0) return null;
            int glyph = switch (text(style, prefix + "Sym")) {
                case "systemDividerLong" -> 0xe008;
                case "systemDividerExtraLong" -> 0xe009;
                default -> 0xe007;
            };
            double scale = decimal(style, prefix + "Size", 1);
            if (!(scale > 0 && scale <= 10)) scale = 1;
            boolean alignToBarline = number(style, prefix + "AlignToSystemBarline", 1) != 0;
            Align align = alignToBarline ? Align.CENTER : left ? Align.LEFT : Align.RIGHT;
            return new Side(glyph, scale, 0, true, alignToBarline, align, LabelPlacement.Vertical.MIDDLE,
                    decimal(style, prefix + "X", 0), null, decimal(style, prefix + "Y", 0), NoteColors.BLACK);
        }

        static Side xml(Element item) {
            if ("no".equals(item.getAttribute("print-object"))) return null;
            var placement = LabelPlacement.musicXml(item);
            String fontSize = item.getAttribute("font-size");
            double scale = switch (fontSize) {
                case "xx-small" -> .58;
                case "x-small" -> .7;
                case "small" -> .83;
                case "large" -> 1.2;
                case "x-large" -> 1.44;
                case "xx-large" -> 1.73;
                default -> 1;
            };
            double points = TextMetrics.points(fontSize, 0);
            var vertical = item.hasAttribute("valign") ? placement.vertical() : LabelPlacement.Vertical.MIDDLE;
            return new Side(0xe007, scale, points, false, false,
                    placement.align() == null ? Align.CENTER : placement.align(), vertical,
                    (placement.measureX() == null ? 0 : placement.measureX()) + placement.x(),
                    placement.staffY(), placement.y(), NoteColors.color(item, NoteColors.BLACK));
        }

        void draw(List<Ink> ink, boolean left, Paper paper, SystemLayout.Insets insets, Bounds previous, Bounds current) {
            double size = points > 0 ? points * 25.4 / (72 * 4 * paper.spaceMm()) : scale;
            // Bravura outline dimensions in staff spaces, at the ordinary glyph scale.
            double width = size * switch (glyph) { case 0xe008 -> 6.252; case 0xe009 -> 9.276; default -> 4.232; };
            double rise = size * switch (glyph) { case 0xe008 -> 4.2; case 0xe009 -> 4.244; default -> 4.24; };
            double drop = size * switch (glyph) { case 0xe008 -> .24; case 0xe009 -> .28; default -> .272; };
            double margin = left ? paper.left() + (nativeStyle ? 0 : insets.left())
                    : paper.width() - paper.right() - (nativeStyle ? 0 : insets.right());
            double barline = left ? current.left : Math.max(previous.right, current.right);
            double horizontal = nativeStyle && alignToBarline ? barline : margin;
            double verticalAnchor = staffY == null ? (previous.bottom + current.top) / 2 : current.top + staffY;
            double dx = switch (align) { case LEFT -> 0; case CENTER -> -width / 2; case RIGHT -> -width; };
            double dy = switch (vertical) {
                case TOP -> rise;
                case MIDDLE -> (rise - drop) / 2;
                case BOTTOM -> -drop;
                case BASELINE -> 0;
            };
            ink.add(new Glyph(glyph, horizontal + x + dx, verticalAnchor + y + dy, size, false, size, color));
        }
    }

    static SystemDividers nativeScore(Element styles) {
        for (Element style : children(styles, "Style")) {
            var pair = new Pair(Side.nativeStyle(style, "dividerLeft", true),
                    Side.nativeStyle(style, "dividerRight", false));
            if (pair.visible()) return new SystemDividers(pair, Map.of());
        }
        return NONE;
    }

    boolean visible() {
        return defaults.visible() || overrides.values().stream().anyMatch(Pair::visible);
    }

    void draw(List<Ink> ink, int measure, Paper paper, SystemLayout.Insets insets, Bounds previous, Bounds current) {
        var pair = overrides.getOrDefault(measure, defaults);
        if (pair.left != null) pair.left.draw(ink, true, paper, insets, previous, current);
        if (pair.right != null) pair.right.draw(ink, false, paper, insets, previous, current);
    }

    static Bounds bounds(List<Ink> ink) {
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (Ink item : ScaledObstacles.collect(ink)) {
            if (!(unclipped(item) instanceof Line line) || line.role() != LineRole.STAFF) continue;
            double a = Math.min(line.x(), line.endX()), b = Math.max(line.x(), line.endX());
            if (item instanceof Clipped) {
                var ranges = visibleRanges(item, a, b);
                if (ranges.isEmpty()) continue;
                a = ranges.get(0).left();
                b = ranges.get(ranges.size() - 1).right();
            }
            left = Math.min(left, a);
            right = Math.max(right, b);
            top = Math.min(top, line.y());
            bottom = Math.max(bottom, line.y());
        }
        return top == Double.POSITIVE_INFINITY ? null : new Bounds(left, right, top, bottom);
    }
}

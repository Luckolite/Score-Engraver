package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;
import org.scoreengraver.StyledText.NativeScale.Scope;

/** A native note-to-note bend. Pitches are sounding semitones, independent of displayed frets. */
public record GuitarBend(int pitch, Kind kind, NativeStyle style, int argb, SlidePlacement placement) {
    public GuitarBend(int pitch, Kind kind) { this(pitch, kind, NativeStyle.DEFAULT, NoteColors.BLACK, SlidePlacement.NONE); }
    public enum Kind { NORMAL, PRE_BEND, GRACE, SLIGHT }

    record NativeStyle(double lineWidth, double arrowWidth, TextStyle caption, Scope scope) {
        static final NativeStyle DEFAULT = new NativeStyle(.13, 1,
                TextStyle.standard(Mark.WORDS).withSize(1.6).withFamilies(List.of("Edwin")), Scope.SCORE);

        static NativeStyle read(Element styles) {
            double lineWidth = DEFAULT.lineWidth, arrowWidth = DEFAULT.arrowWidth;
            TextStyle caption = DEFAULT.caption;
            Scope scope = DEFAULT.scope;
            for (Element style : children(styles, "Style")) {
                double width = decimal(style, "guitarBendLineWidth", lineWidth);
                if (width > 0 && Double.isFinite(width)) lineWidth = width;
                double arrow = decimal(style, "guitarBendArrowWidth", arrowWidth);
                if (arrow > 0 && Double.isFinite(arrow)) arrowWidth = arrow;
                caption = NativeText.font(style, "bendFont", caption, false);
                if (has(style, "bendFontSpatiumDependent")) scope = NativeTextSizing.scope(style, "bend", Scope.SCORE);
            }
            return new NativeStyle(lineWidth, arrowWidth, caption, scope);
        }

        BendAppearance appearance(boolean tab, int color, double staffScale, double spaceMm) {
            double ratio = tab ? new StyledText.NativeScale(scope, 1).ratio(staffScale, spaceMm) : 1;
            return new BendAppearance(tab ? .15 : lineWidth, arrowWidth, 1, caption.withSize(caption.size() * ratio), color);
        }
    }

    static void read(Element note, Element span, List<Endpoint> endpoints, NativeStyle style) {
        int pitch = number(note, "pitch", -1);
        if (pitch < 0) return;
        int string = number(note, "string", 0) + 1;
        if (has(span, "prev")) endpoints.add(endpoint(false, string, pitch, Kind.NORMAL, style, CurveAppearance.DEFAULT, SlidePlacement.NONE));
        if (!has(span, "next")) return;
        Kind kind = Kind.NORMAL;
        CurveAppearance appearance = CurveAppearance.nativeItem(span);
        SlidePlacement placement = SlidePlacement.NONE;
        for (Element detail : children(span, "GuitarBend")) {
            appearance = CurveAppearance.nativeItem(detail, appearance);
            placement = SlidePlacement.nativeScore(detail, false);
            kind = switch (text(detail, "guitarBendType")) {
                case "1" -> Kind.PRE_BEND;
                case "2" -> Kind.GRACE;
                case "3" -> Kind.SLIGHT;
                default -> Kind.NORMAL;
            };
        }
        endpoints.add(endpoint(true, string, pitch, kind, style, appearance, placement));
    }

    private static Endpoint endpoint(boolean start, int string, int pitch, Kind kind, NativeStyle style,
                                     CurveAppearance appearance, SlidePlacement placement) {
        return new Endpoint(CurveKind.BEND, start, string, 0, SlideStyle.PLAIN, "",
                new GuitarBend(pitch, kind, style, appearance.argb(), placement), StrokePattern.SOLID, 0, SlurPlacement.NONE, appearance);
    }

    // Adjacent bend arrows share their sounding level and use distinct lanes
    // when a partial release or another bend follows the previous peak.
    private record Chain(int basePitch, int fret) {
        Chain(int basePitch, Fret position) { this(basePitch, position == null ? 0 : position.number()); }
    }

    record Link(Chain chain, double start, double end, double startHeight, double endHeight,
                Kind kind, boolean targetPreBend, NativeStyle style, int argb, SlidePlacement placement,
                Offset carriedStart, Offset carriedEnd) {
        static Link join(Link previous, GuitarBend from, GuitarBend to, Event source) {
            Chain chain = previous == null
                    ? new Chain(Math.min(from.pitch, to.pitch), source.style().fret()) : previous.chain;
            double start = previous == null ? from.pitch - chain.basePitch : previous.end;
            double end = from.kind == Kind.SLIGHT ? start + .5 : Math.max(0, to.pitch - chain.basePitch);
            double initialHeight = previous == null ? (start == 0 ? 0 : 3.25) : previous.endHeight;
            double finalHeight = endHeight(start, end, initialHeight);
            Offset carry = previous == null || start == 0 ? Offset.ZERO : previous.endTranslation();
            Offset carryEnd = end == 0 ? Offset.ZERO : new Offset(0, carry.y());
            return new Link(chain, start, end, initialHeight, finalHeight, from.kind,
                    from.kind == Kind.PRE_BEND && !source.visible(), from.style, from.argb, from.placement, carry, carryEnd);
        }

        private static double endHeight(double start, double end, double height) {
            if (end == 0) return 0;
            if (start == 0) return 3.25;
            if (end > start) return height + 2.425;
            if (end < start) return Math.max(.675, height - 2.575);
            return height;
        }

        private Offset endTranslation() {
            Offset authored = placement.finalEnd();
            return new Offset(authored.x() + carriedEnd.x(), authored.y() + carriedEnd.y());
        }

        int fret() { return chain.fret; }

        BendStroke fragment(Curves.SystemLine line, Anchor a, Anchor b, boolean tab, int side, int fragment,
                            double staffScale, double spaceMm) {
            double x = a == null ? line.left() : a.headX();
            double right = b == null ? line.right() - .4 : b.headX();
            if (!tab) {
                if (side == 0) {
                    boolean downStem = a != null && a.stem() < 0 || b != null && b.stem() < 0;
                    side = downStem ? 1 : -1;
                }
                double y = a != null ? a.y() : b != null ? b.y() : line.top() + 2;
                double target = b == null ? y : b.y();
                // On the stem side, enter the gap beyond the stem instead of crossing it.
                x += a != null && a.stem() == 1 && side == 1 ? .85 : .2;
                right -= b != null && b.stem() == -1 && side == -1 ? .85 : .2;
                var segment = placement.segment(fragment);
                return new BendStroke(x, y - side * .73, right, target - side * .73,
                        "", side > 0 ? BendStroke.Shape.ABOVE : BendStroke.Shape.BELOW, style.appearance(false, argb, staffScale, spaceMm), 0)
                        .positioned(segment.start(), segment.end(), true);
            }
            double base = line.top();
            double y = start == 0 ? (a == null ? base : a.y()) - .6 : base - startHeight;
            double target = end == 0 ? (b == null ? base : b.y()) - .925 : base - endHeight;
            if (targetPreBend && b != null) {
                x = right;
                y = b.y() - .85;
            } else if (kind == Kind.PRE_BEND && a != null) right = x;
            else if (a != null && start == 0) x += BendLayout.tabInset(fret());
            if (end == 0 && b != null) right -= .05;
            String label = end > 0 && end != start ? Bend.label(end, true) : "";
            var segment = placement.segment(fragment);
            Offset carry = a == null ? new Offset(0, carriedStart.y()) : carriedStart;
            return new BendStroke(x, y, Math.max(x, right), target, label, BendStroke.Shape.TAB,
                    style.appearance(true, argb, staffScale, spaceMm), Double.compare(start, end))
                    .positioned(carry, carriedEnd, false).positioned(segment.start(), segment.end(), true);
        }
    }
}

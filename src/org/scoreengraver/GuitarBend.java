package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** A native note-to-note bend. Pitches are sounding semitones, independent of displayed frets. */
public record GuitarBend(int pitch, Kind kind) {
    public enum Kind { NORMAL, PRE_BEND, GRACE, SLIGHT }

    static void read(Element note, Element span, List<Endpoint> endpoints) {
        int pitch = number(note, "pitch", -1);
        if (pitch < 0) return;
        int string = number(note, "string", 0) + 1;
        if (has(span, "prev")) endpoints.add(endpoint(false, string, pitch, Kind.NORMAL));
        if (!has(span, "next")) return;
        Kind kind = Kind.NORMAL;
        for (Element detail : children(span, "GuitarBend")) {
            if ("0".equals(text(detail, "visible"))) return;
            kind = switch (text(detail, "guitarBendType")) {
                case "1" -> Kind.PRE_BEND;
                case "2" -> Kind.GRACE;
                case "3" -> Kind.SLIGHT;
                default -> Kind.NORMAL;
            };
        }
        endpoints.add(endpoint(true, string, pitch, kind));
    }

    private static Endpoint endpoint(boolean start, int string, int pitch, Kind kind) {
        return new Endpoint(CurveKind.BEND, start, string, 0, SlideStyle.PLAIN, "", new GuitarBend(pitch, kind));
    }

    // Rank the sounding levels across the complete chain before drawing its first
    // arrow. A partial release needs a lane between the peak and the printed fret.
    private static final class Chain {
        final int basePitch, fret;
        private final java.util.SortedSet<Double> levels = new java.util.TreeSet<>();

        Chain(int basePitch, Fret position) {
            this.basePitch = basePitch;
            fret = position == null ? 0 : position.number();
        }

        double height(double amount) { return 3.1 + 2.5 * levels.headSet(amount).size(); }
    }

    record Link(Chain chain, double start, double end, Kind kind, boolean targetPreBend) {
        static Link join(Link previous, GuitarBend from, GuitarBend to, Event source) {
            Chain chain = previous == null
                    ? new Chain(Math.min(from.pitch, to.pitch), source.style().fret()) : previous.chain;
            double start = previous == null ? from.pitch - chain.basePitch : previous.end;
            double end = from.kind == Kind.SLIGHT ? start + .5 : Math.max(0, to.pitch - chain.basePitch);
            if (start > 0) chain.levels.add(start);
            if (end > 0) chain.levels.add(end);
            return new Link(chain, start, end, from.kind, from.kind == Kind.PRE_BEND && !source.visible());
        }

        int fret() { return chain.fret; }

        BendStroke fragment(Curves.SystemLine line, Anchor a, Anchor b, boolean tab, int side) {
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
                x += a != null && a.stem() == 1 && side == 1 ? .85 : .25;
                right -= b != null && b.stem() == -1 && side == -1 ? .85 : .25;
                return new BendStroke(x, y - side * .72, right, target - side * .72,
                        "", side > 0 ? BendStroke.Shape.ABOVE : BendStroke.Shape.BELOW);
            }
            double base = line.top();
            double y = start == 0 ? (a == null ? base : a.y()) - .65 : base - chain.height(start);
            double target = end == 0 ? (b == null ? base : b.y()) - .9 : base - chain.height(end);
            if (targetPreBend && b != null) {
                x = right;
                y = b.y() - .85;
            } else if (kind == Kind.PRE_BEND && a != null) right = x;
            else if (a != null && start == 0) x += BendLayout.tabInset(fret());
            if (end == 0 && b != null) right -= .05;
            String label = end > 0 && end != start ? Bend.label(end, true) : "";
            return new BendStroke(x, y, Math.max(x, right), target, label, BendStroke.Shape.TAB);
        }
    }
}

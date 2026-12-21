package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** A native staff-range sign. Its two pitches are written pitch references, independent of transposition. */
public record Ambitus(Tone upper, Tone lower, Notehead head, int value, boolean line, double lineWidth,
                      int argb, Offset offset) {
    public record Tone(int step, int alteration) {
        public Tone {
            if (alteration < -3 || alteration > 3)
                throw new IllegalArgumentException("Invalid ambitus accidental");
        }
    }

    public Ambitus {
        java.util.Objects.requireNonNull(head);
        java.util.Objects.requireNonNull(offset);
        if (!(lineWidth > 0) || !Double.isFinite(lineWidth))
            throw new IllegalArgumentException("Invalid ambitus stroke width");
    }

    static Ambitus nativeScore(Element item) throws SAXException {
        if (number(item, "visible", 1) == 0) return null;
        Tone upper = tone(item, "top"), lower = tone(item, "bottom");
        var head = Notehead.parse(text(item, "head"));
        int value = HeadType.nativeScore(item, HeadType.FILLED).value(4);
        double lineWidth = decimal(item, "lineWidth", .12);
        if (!Double.isFinite(lineWidth) || lineWidth <= 0) lineWidth = .12;
        return new Ambitus(upper, lower, head, value, number(item, "hasLine", 1) != 0, lineWidth,
                NoteColors.nativeColor(item, NoteColors.BLACK), NativeNotes.offset(item));
    }

    private static Tone tone(Element item, String prefix) throws SAXException {
        int midi = number(item, prefix + "Pitch", -1);
        int tpc = number(item, prefix + "Tpc", -9);
        if (midi < 0 || midi > 127) return null;
        // Old range records with no saved spelling use a conventional chromatic name.
        if (tpc < -1 || tpc > 33) tpc = NativeNotes.defaultTpc(midi);
        var written = NativeNotes.pitch(midi, tpc, false);
        return new Tone(written.step(), written.alter());
    }

    private record End(double y, Accidental accidental) {}

    private record Geometry(End upper, End lower, int code, double scale, double headWidth,
                            double accidentalWidth, double secondOffset, boolean duplicate) {
        double headLeft() { return accidentalWidth > 0 ? accidentalWidth + .25 : 0; }
        double width() { return headLeft() + headWidth + secondOffset; }
    }

    private Geometry geometry(Signature signature, double height, double spacing) {
        double[] defaults = new double[7];
        Accidentals.keyDefaults(defaults, signature.key());
        End high = end(upper, 0, signature, height, spacing, defaults);
        End low = end(lower, height, signature, height, spacing, defaults);
        if (high.y > low.y) { End swap = high; high = low; low = swap; }
        int code = head == Notehead.NONE ? Notehead.NORMAL.glyph(value) : head.glyph(value);
        double scale = Notehead.opticalScaleForGlyph(code);
        double width = 2 * Notehead.radius(code) * scale;
        double accidental = Math.max(accidentalWidth(high.accidental), accidentalWidth(low.accidental));
        // Adjacent heads are printed on separate horizontal axes so a narrow range remains readable.
        boolean duplicate = Math.abs(high.y - low.y) < .01 && high.accidental.equals(low.accidental);
        double shift = !duplicate && low.y - high.y < .95 * spacing
                ? width + .12 + (low.accidental.code() == 0 ? 0 : Accidental.inkWidth(low.accidental.code()) + .25) : 0;
        return new Geometry(high, low, code, scale, width, accidental, shift, duplicate);
    }

    private static double accidentalWidth(Accidental accidental) {
        return accidental.code() == 0 ? 0 : Accidental.inkWidth(accidental.code());
    }

    private static End end(Tone tone, double fallback, Signature signature, double height, double spacing, double[] defaults) {
        if (tone == null) return new End(fallback, Accidental.NONE);
        double y = height - (tone.step - signature.clef().bottomStep()) * spacing / 2;
        double expected = defaults[Math.floorMod(tone.step, 7)];
        var accidental = tone.alteration == expected ? Accidental.NONE : Accidental.explicit(Accidentals.spelling(tone.alteration));
        return new End(y, accidental);
    }

    double width(Signature signature, double height, double spacing) {
        return geometry(signature, height, spacing).width() + Math.max(0, offset.x());
    }

    void draw(List<Ink> ink, Signature signature, double origin, double staffTop, double height, double spacing) {
        var g = geometry(signature, height, spacing);
        double x = origin + offset.x(), y = staffTop + offset.y();
        double firstX = x + g.headLeft(), lastX = firstX + g.secondOffset;
        List<Ink> parts = new ArrayList<>();
        if (line && !g.duplicate) {
            double cx = firstX + g.headWidth / 2;
            double dx = lastX - firstX, dy = g.lower.y - g.upper.y;
            double length = Math.hypot(dx, dy);
            double trim = Math.min(.8, length * .35) / length;
            parts.add(new Line(cx + dx * trim, y + g.upper.y + dy * trim,
                    cx + dx * (1 - trim), y + g.upper.y + dy * (1 - trim), lineWidth,
                    LineRole.PLAIN, StrokePattern.SOLID, argb));
        }
        var lines = signature.key().spacing().lines();
        var ledgers = new TreeMap<Integer, double[]>();
        ledger(ledgers, firstX, g.upper.y, height, spacing, g.headWidth, lines.extension());
        if (!g.duplicate) ledger(ledgers, lastX, g.lower.y, height, spacing, g.headWidth, lines.extension());
        for (var ledger : ledgers.entrySet()) {
            double at = y + ledger.getKey() * spacing;
            var span = ledger.getValue();
            parts.add(new Line(span[0], at, span[1], at, lines.ledger(), LineRole.LEDGER, StrokePattern.SOLID, argb));
        }
        drawHead(parts, g.upper, g, firstX, y);
        if (!g.duplicate) drawHead(parts, g.lower, g, lastX, y);
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (Ink part : parts) {
            if (part instanceof Glyph glyph) {
                double width = glyph.noteAccidental() ? Accidental.inkWidth(glyph.code()) : g.headWidth;
                left = Math.min(left, glyph.x()); right = Math.max(right, glyph.x() + width);
                double ascent = glyph.noteAccidental() ? glyph.reach(-1)
                        : Notehead.verticalReach(glyph.code(), -1) * glyph.verticalScale();
                double descent = glyph.noteAccidental() ? glyph.reach(1)
                        : Notehead.verticalReach(glyph.code(), 1) * glyph.verticalScale();
                top = Math.min(top, glyph.y() - ascent); bottom = Math.max(bottom, glyph.y() + descent);
            } else if (part instanceof Line stroke) {
                double half = stroke.thickness() / 2;
                left = Math.min(left, Math.min(stroke.x(), stroke.endX()) - half);
                right = Math.max(right, Math.max(stroke.x(), stroke.endX()) + half);
                top = Math.min(top, Math.min(stroke.y(), stroke.endY()) - half);
                bottom = Math.max(bottom, Math.max(stroke.y(), stroke.endY()) + half);
            }
        }
        ink.add(new AmbitusMark(parts, left, right, top, bottom));
    }

    private void drawHead(List<Ink> parts, End note, Geometry g, double x, double y) {
        if (note.accidental.code() != 0)
            note.accidental.draw(parts, x - Accidental.inkWidth(note.accidental.code()) - .25,
                    y + note.y, 1, argb);
        parts.add(new Glyph(g.code, x, y + note.y, g.scale, false, g.scale, argb));
    }

    private static void ledger(TreeMap<Integer, double[]> ledgers, double x, double y, double height,
                               double spacing, double width, double extension) {
        if (y >= 0 && y <= height) return;
        int line = y < 0 ? -1 : (int) Math.round(height / spacing) + 1;
        int direction = y < 0 ? -1 : 1;
        while ((line * spacing - y) * direction <= .000001) {
            var span = ledgers.computeIfAbsent(line, ignored -> new double[]{x - extension, x + width + extension});
            span[0] = Math.min(span[0], x - extension);
            span[1] = Math.max(span[1], x + width + extension);
            line += direction;
        }
    }
}

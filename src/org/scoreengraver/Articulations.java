package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import org.w3c.dom.Element;
import static java.util.Map.entry;
import static org.scoreengraver.Scene.*;

/** Chord marks are fitted after the stems and beams of all voices in a measure are known. */
record Articulations(Set<String> marks, Chord chord, double x, double high, double low) {
    record Symbol(int code, double width, double ascent, double descent) {
        boolean ornament() { return code >= 0xe567 && code <= 0xe5c8; }
    }

    private static final Map<String, Symbol> SYMBOLS = Map.ofEntries(
            entry("accent", new Symbol(0xe4a0, 1.36, .98, 0)),
            entry("staccato", new Symbol(0xe4a2, .34, .34, 0)),
            entry("tenuto", new Symbol(0xe4a4, 1.35, .20, 0)),
            entry("staccatissimo", new Symbol(0xe4a6, .40, 1.18, .01)),
            entry("strong-accent", new Symbol(0xe4ac, .94, 1.02, .01)),
            entry("staccatissimo-wedge", new Symbol(0xe4a8, .36, 1.16, 0)),
            entry("spiccato", new Symbol(0xe4aa, .20, 1.16, 0)),
            entry("marcato-staccato", new Symbol(0xe4ae, .95, 1.82, 0)),
            entry("accent-staccato", new Symbol(0xe4b0, 1.36, 1.68, 0)),
            entry("tenuto-staccato", new Symbol(0xe4b2, 1.36, .97, 0)),
            entry("tenuto-accent", new Symbol(0xe4b4, 1.36, 1.38, 0)),
            entry("stress", new Symbol(0xe4b6, .95, .95, 0)),
            entry("unstress", new Symbol(0xe4b8, 1.54, .83, 0)),
            entry("marcato-tenuto", new Symbol(0xe4bc, 1.36, 1.72, 0)),
            entry("soft-accent", new Symbol(0xed40, 2.84, .98, 0)),
            entry("soft-staccato", new Symbol(0xed42, 3.52, .98, 0)),
            entry("soft-tenuto", new Symbol(0xed44, 3.84, .98, 0)),
            entry("soft-tenuto-staccato", new Symbol(0xed46, 3.84, .98, 0)),
            entry("turn", new Symbol(0xe567, 1.84, .88, 0)),
            entry("inverted-turn", new Symbol(0xe568, 1.84, .88, 0)),
            entry("slashed-turn", new Symbol(0xe569, 1.84, 1.23, .36)),
            entry("vertical-turn", new Symbol(0xe56a, .88, 1.84, 0)),
            entry("inverted-vertical-turn", new Symbol(0xe56b, .88, 1.84, 0)),
            entry("inverted-mordent", new Symbol(0xe56c, 2.9, .98, 0)),
            entry("mordent", new Symbol(0xe56d, 2.92, 1.28, .30)),
            entry("long-inverted-mordent", new Symbol(0xe56e, 3.94, .98, 0)),
            entry("haydn", new Symbol(0xe56f, 2, .86, .16)),
            entry("shake", new Symbol(0xe589, 2.44, .68, 0)),
            entry("schleifer", new Symbol(0xe5b0, 4.44, 1.24, 0)),
            entry("lower-prall", new Symbol(0xe5b5, 4.60, .98, 1.47)),
            entry("slide-trill-suffix", new Symbol(0xe5b6, 4.45, 1.53, 1.47)),
            entry("long-mordent", new Symbol(0xe5bd, 3.96, 1.34, .25)),
            entry("prall-upper", new Symbol(0xe5c5, 2.78, 1.54, 0)),
            entry("upper-prall", new Symbol(0xe5c6, 4.90, 1.57, 0)),
            entry("upper-mordent", new Symbol(0xe5c7, 4.89, 1.56, .25)),
            entry("prall-lower", new Symbol(0xe5c8, 3.44, .99, .89)));

    static String placed(String mark, String side) {
        return switch (side) {
            case "above", "up" -> "above:" + mark;
            case "below", "down" -> "below:" + mark;
            default -> mark;
        };
    }

    static String musicXml(Element mark) {
        String tag = mark.getTagName();
        return switch (tag) {
            case "scoop", "plop", "doit", "falloff" -> ChordLine.musicXml(mark);
            case "turn", "delayed-turn" -> "yes".equals(mark.getAttribute("slash"))
                    ? tag.replace("turn", "slashed-turn") : tag;
            case "mordent", "inverted-mordent" -> {
                if (!"yes".equals(mark.getAttribute("long"))) yield tag;
                boolean inverted = tag.equals("inverted-mordent");
                yield switch (mark.getAttribute("approach")) {
                    case "above" -> inverted ? "upper-prall" : "upper-mordent";
                    case "below" -> inverted ? "lower-prall" : "lower-mordent";
                    default -> switch (mark.getAttribute("departure")) {
                        case "above" -> inverted ? "prall-upper" : "mordent-upper";
                        case "below" -> inverted ? "prall-lower" : "mordent-lower";
                        default -> inverted ? "long-inverted-mordent" : "long-mordent";
                    };
                };
            }
            case "other-articulation", "other-ornament" -> {
                String id = mark.getAttribute("smufl").replaceFirst("(Above|Below)$", "");
                String name = nativeMark(id);
                yield name == null ? tag : name;
            }
            default -> tag;
        };
    }

    static String nativeMark(String id) {
        return switch (id) {
            case "articStaccatissimoWedge" -> "staccatissimo-wedge";
            case "articStaccatissimoStroke" -> "spiccato";
            case "articMarcatoStaccato" -> "marcato-staccato";
            case "articAccentStaccato" -> "accent-staccato";
            case "articTenutoStaccato" -> "tenuto-staccato";
            case "articTenutoAccent" -> "tenuto-accent";
            case "articStress" -> "stress";
            case "articUnstress" -> "unstress";
            case "articMarcatoTenuto" -> "marcato-tenuto";
            case "articSoftAccent" -> "soft-accent";
            case "articSoftAccentStaccato" -> "soft-staccato";
            case "articSoftAccentTenuto" -> "soft-tenuto";
            case "articSoftAccentTenutoStaccato" -> "soft-tenuto-staccato";
            case "ornamentHaydn" -> "haydn";
            case "ornamentTremblementCouperin" -> "shake";
            case "ornamentPrecompSlide", "schleifer" -> "schleifer";
            case "ornamentPrecompTrillWithMordent", "ornamentPrallMordent", "prallmordent" -> "long-mordent";
            case "ornamentPrecompMordentUpperPrefix", "ornamentLinePrall", "lineprall" -> "upper-prall";
            case "ornamentPrecompInvertedMordentUpperPrefix", "ornamentDownMordent", "downmordent" -> "upper-mordent";
            case "ornamentPrecompSlideTrillDAnglebert", "ornamentUpPrall", "upprall" -> "lower-prall";
            case "ornamentPrecompSlideTrillMarpurg" -> "slide-trill-suffix";
            case "ornamentUpMordent", "upmordent" -> "lower-mordent";
            case "ornamentPrecompMordentRelease", "ornamentPrallUp", "prallup" -> "prall-upper";
            case "ornamentPrecompTrillLowerSuffix", "ornamentPrallDown", "pralldown" -> "prall-lower";
            default -> null;
        };
    }

    // A lower articulation uses a separate, reflected glyph. Ornaments keep
    // the same glyph and its original bearing on either side of the staff.
    private static final Symbol[] ARTICULATIONS = new Symbol[0x20];
    private static final Symbol[] SOFT = new Symbol[8];
    private static final Symbol[] ORNAMENTS = new Symbol[0xe5c9 - 0xe567];
    static {
        ORNAMENTS[0xe59f - 0xe567] = new Symbol(0xe59f, .13, 1.33, .25);
        for (Symbol s : SYMBOLS.values()) {
            if (s.ornament()) ORNAMENTS[s.code - 0xe567] = s;
            else {
                boolean soft = s.code >= 0xed40;
                Symbol[] pair = soft ? SOFT : ARTICULATIONS;
                int index = s.code - (soft ? 0xed40 : 0xe4a0);
                pair[index] = s;
                pair[index + 1] = new Symbol(s.code + 1, s.width, s.descent, s.ascent);
            }
        }
    }

    static Symbol symbol(int code) {
        if (code >= 0xe4a0 && code <= 0xe4bf) return ARTICULATIONS[code - 0xe4a0];
        if (code >= 0xed40 && code <= 0xed47) return SOFT[code - 0xed40];
        return code >= 0xe567 && code <= 0xe5c8 ? ORNAMENTS[code - 0xe567] : null;
    }

    private boolean polyphonic(List<Chord> chords) {
        var note = chord.event();
        for (var other : chords) {
            var event = other.event();
            if (event.voice().equals(note.voice()) || !event.visible() || event.grace()) continue;
            if (event.onset().compareTo(note.onset()) <= 0
                    && event.onset().plus(event.duration()).compareTo(note.onset()) > 0) return true;
        }
        return false;
    }

    // Wide turns and mordents can span more than one rhythmic column.
    // Reuse the nearest clear row instead of building a staircase.
    private static double clearMarks(List<Ink> ink, int first, Symbol symbol, double left, int side, double edge) {
        double height = symbol.ascent + symbol.descent;
        for (int i = first; i < ink.size(); i++) {
            if (!(ink.get(i) instanceof Glyph g)) continue;
            Symbol other = symbol(g.code());
            if (other == null && !g.noteAccidental()) continue;
            double width = other == null ? Accidental.advance(g.code()) * g.scale() : other.width;
            if (g.x() >= left + symbol.width || g.x() + width <= left) continue;
            double near = side * g.y() - g.reach(-side);
            double far = side * g.y() + g.reach(side);
            if (edge + height + .32 > near && edge < far + .32) {
                edge = far + .32;
                i = first - 1; // The new row may meet a previously cleared mark.
            }
        }
        return edge;
    }

    // A delayed turn belongs between attacks of its own voice. At a line
    // break keep it in the remaining space before the barline.
    private double delayedCenter(List<Chord> chords, ToDoubleFunction<Score.Event> position, double end) {
        var event = chord.event();
        Chord next = null;
        for (var other : chords) {
            var note = other.event();
            if (!note.visible() || note.grace() || !note.voice().equals(event.voice())
                    || note.onset().compareTo(event.onset()) <= 0) continue;
            if (next == null || note.onset().compareTo(next.event().onset()) < 0) next = other;
        }
        if (next != null) end = Math.min(end, next.origin(position.applyAsDouble(next.event())));
        return x + Math.max(0, end - x) / 2;
    }

    void draw(List<Ink> ink, int first, List<Chord> chords, double top,
              ToDoubleFunction<Score.Event> position, double measureEnd) {
        int automatic = polyphonic(chords) ? -chord.direction() : chord.direction();
        double above = Math.min(top, high) - 1, below = Math.max(top + 4, low) + 1;
        for (String mark : marks) {
            var inflection = ChordLine.read(mark);
            if (inflection != null) {
                inflection.place(ink, chord, x, high, low);
                continue;
            }
            int split = mark.indexOf(':');
            String name = mark.substring(split + 1);
            int separator = name.indexOf('|');
            var signs = OrnamentSigns.parse(name, separator);
            if (separator >= 0) name = name.substring(0, separator);
            double center = x;
            if (name.startsWith("delayed-")) {
                center = delayedCenter(chords, position, measureEnd);
                name = name.substring(8);
            }
            // Cross the centre of the trill, preserving its approach or release.
            double cross = switch (name) {
                case "lower-mordent" -> 2.94;
                case "mordent-upper", "mordent-lower" -> 1.10;
                default -> 0;
            };
            Symbol s = SYMBOLS.get(cross == 0 ? name : name.replace("mordent", "prall"));
            if (name.equals("accidental-mark") && !signs.signs().isEmpty())
                s = new Symbol(0, signs.width(), 0, 0);
            if (s == null) continue;
            if (cross != 0) s = new Symbol(s.code, s.width, Math.max(1.33, s.ascent), Math.max(.25, s.descent));
            int side = split < 0 ? (s.ornament() || s.code == 0 ? -1 : automatic) : mark.startsWith("above:") ? -1 : 1;
            double ascent = s.ascent, descent = s.descent, glyphLeft = center - s.width / 2;
            if (!signs.signs().isEmpty()) s = new Symbol(s.code, Math.max(s.width, signs.width()),
                    ascent + signs.depth(false), descent + signs.depth(true));
            double left = center - s.width / 2;
            double edge = side < 0 ? -above : below;
            for (int i = first; i < ink.size(); i++) {
                Ink op = ink.get(i);
                double obstacle;
                if (op instanceof Line l && l.x() == l.endX()) {
                    // Even a narrow dot must clear its own stem on the stem side.
                    if (Math.abs(l.x() - center) > Math.max(.65, s.width / 2 + .15)) continue;
                    obstacle = Math.max(side * l.y(), side * l.endY());
                } else if (op instanceof Beam b) {
                    double start = Math.max(left, Math.min(b.x(), b.endX()));
                    double end = Math.min(left + s.width, Math.max(b.x(), b.endX()));
                    if (start > end) continue;
                    obstacle = Math.max(side * b.yAt(start), side * b.yAt(end)) + Math.max(0, side * b.thickness());
                } else if (op instanceof Glyph g) {
                    double radius = Notehead.radius(g.code());
                    boolean rest = g.rest();
                    if (radius == 0 && !rest && !g.flag()) continue;
                    if (g.x() > left + s.width || g.x() + Math.max(1.4, 2 * radius) * g.scale() < left) continue;
                    obstacle = side * g.y() + (radius > 0 ? .5 * g.scale() : g.reach(side));
                } else continue;
                edge = Math.max(edge, obstacle + .42);
            }
            edge = clearMarks(ink, first, s, left, side, edge);
            double y = side * edge + (side > 0 && (s.ornament() || s.code == 0) ? s.ascent : side * s.descent);
            if (s.code != 0) ink.add(new Glyph(s.code + (side > 0 && !s.ornament() ? 1 : 0), glyphLeft, y, 1));
            if (cross != 0) ink.add(new Glyph(0xe59f, glyphLeft + cross, y, 1));
            signs.draw(ink, center, y - ascent, y + descent);
            double next = edge + Math.max(1, s.ascent + s.descent + .36);
            if (side < 0) above = -next;
            else below = next;
        }
    }
}

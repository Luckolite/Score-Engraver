package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import org.w3c.dom.Element;
import static java.util.Map.entry;
import static org.scoreengraver.Scene.*;

/** Chord marks are fitted after the stems and beams of all voices in a measure are known. */
record Articulations(Set<String> marks, Chord chord, double x, double high, double low, boolean tablature, double spacing) {
    record Symbol(int code, double width, double ascent, double descent) {
        Symbol scaled(double scale) { return scale == 1 ? this : new Symbol(code, width * scale, ascent * scale, descent * scale); }
        boolean ornament() { return code >= 0xe566 && code <= 0xe5c8; }
        boolean lift() { return code >= 0xe5ec && code <= 0xe5ee; }
        boolean arpeggio() { return code == 0xe634 || code == 0xe635 || code == 0xe63c; }
        boolean beside() { return lift() || arpeggio() || code == 0xe575 || code == 0xe576 || code >= 0xe579 && code <= 0xe580; }
        boolean incoming() { return arpeggio() || !lift() && (code & 1) != 0; }

        // Chord bearings already include displaced heads, accidentals, dots and parentheses.
        double flank(Chord chord) {
            if (incoming()) return chord.before();
            double right = chord.after() - chord.shift();
            if (chord.direction() > 0 && chord.event().value() >= 8 && !chord.event().style().placement().stemless())
                right = Math.max(right, chord.right() + Chord.FLAG_WIDTH * chord.size());
            return right;
        }

        double reserve(Chord chord) { return flank(chord) + (width + .45) * chord.size(); }
    }

    static Symbol beside(String mark) {
        int start = mark.indexOf(':') + 1;
        if (!mark.startsWith("ornament", start) && !mark.startsWith("brassLiftSmooth", start)
                && !mark.startsWith("arpeggiato", start)) return null;
        int end = mark.indexOf('|');
        var appearance = MarkAppearance.read(mark.substring(start, end < 0 ? mark.length() : end));
        var symbol = SYMBOLS.get(appearance.name());
        return symbol != null && symbol.beside() ? symbol.scaled(appearance.scale()) : null;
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
            entry("articLaissezVibrer", new Symbol(0xe4ba, 1.47, .58, 0)),
            entry("brassLiftSmoothShort", new Symbol(0xe5ec, 1.628, 1.624, 0)),
            entry("brassLiftSmoothMedium", new Symbol(0xe5ed, 3.588, 3.588, 0)),
            entry("brassLiftSmoothLong", new Symbol(0xe5ee, 5.456, 5.448, 0)),
            entry("arpeggiatoUp", new Symbol(0xe634, .912, 6.044, -.028)),
            entry("arpeggiatoDown", new Symbol(0xe635, .912, 6, .016)),
            entry("arpeggiato", new Symbol(0xe63c, .484, 5.468, -.036)),
            entry("ornamentPortDeVoixV", new Symbol(0xe570, 1.78, 1.91, 0)),
            entry("ornamentRightFacingHalfCircle", new Symbol(0xe571, .64, 1.9, 0)),
            entry("ornamentLeftFacingHalfCircle", new Symbol(0xe572, .64, 1.9, 0)),
            entry("ornamentRightFacingHook", new Symbol(0xe573, .87, 1.9, 0)),
            entry("ornamentLeftFacingHook", new Symbol(0xe574, .88, 1.9, 0)),
            entry("ornamentHookBeforeNote", new Symbol(0xe575, 1.5, 1.42, 0)),
            entry("ornamentHookAfterNote", new Symbol(0xe576, 2, 1.34, 0)),
            entry("ornamentShortObliqueLineBeforeNote", new Symbol(0xe579, .8, 1.2, .01)),
            entry("ornamentShortObliqueLineAfterNote", new Symbol(0xe57a, .8, 1.21, .01)),
            entry("ornamentObliqueLineBeforeNote", new Symbol(0xe57b, 1.26, 1.91, .01)),
            entry("ornamentObliqueLineAfterNote", new Symbol(0xe57c, 1.26, 1.91, .01)),
            entry("ornamentDoubleObliqueLinesBeforeNote", new Symbol(0xe57d, 2.08, 1.9, .01)),
            entry("ornamentDoubleObliqueLinesAfterNote", new Symbol(0xe57e, 2.08, 1.9, 0)),
            entry("ornamentObliqueLineHorizBeforeNote", new Symbol(0xe57f, 1.95, .5, 0)),
            entry("ornamentObliqueLineHorizAfterNote", new Symbol(0xe580, 1.95, .5, 0)),
            entry("ornamentUpCurve", new Symbol(0xe577, 1.57, .5, 0)),
            entry("ornamentDownCurve", new Symbol(0xe578, 1.57, .5, 0)),
            entry("ornamentComma", new Symbol(0xe581, .57, .94, 0)),
            entry("ornamentShake3", new Symbol(0xe582, 1.13, 1.13, .01)),
            entry("ornamentVerticalLine", new Symbol(0xe583, .1, 1.56, 0)),
            entry("ornamentShakeMuffat1", new Symbol(0xe584, .88, 1.9, 0)),
            entry("ornamentSchleifer", new Symbol(0xe587, 4.58, 2.64, 0)),
            entry("ornamentPinceCouperin", new Symbol(0xe588, 2.35, 1.89, 0)),
            entry("ornamentPrecompDescendingSlide", new Symbol(0xe5b1, 4.52, .98, .74)),
            entry("ornamentPrecompAppoggTrill", new Symbol(0xe5b2, 4.48, 1.93, 0)),
            entry("ornamentPrecompAppoggTrillSuffix", new Symbol(0xe5b3, 3.51, 2.48, 0)),
            entry("ornamentPrecompTurnTrillDAnglebert", new Symbol(0xe5b4, 5.98, 2.04, 0)),
            entry("ornamentPrecompTurnTrillBach", new Symbol(0xe5b7, 5.9, 1.38, .25)),
            entry("ornamentPrecompSlideTrillBach", new Symbol(0xe5b8, 4.2, 1.33, 1.47)),
            entry("ornamentPrecompSlideTrillMuffat", new Symbol(0xe5b9, 5.65, 2.02, .79)),
            entry("ornamentPrecompSlideTrillSuffixMuffat", new Symbol(0xe5ba, 4.33, 1.53, .79)),
            entry("ornamentPrecompTrillSuffixDandrieu", new Symbol(0xe5bb, 3.8, 1.53, 0)),
            entry("ornamentPrecompPortDeVoixMordent", new Symbol(0xe5bc, 5.22, 1.32, .25)),
            entry("ornamentPrecompCadence", new Symbol(0xe5be, 4.43, 1.17, 0)),
            entry("ornamentPrecompCadenceWithTurn", new Symbol(0xe5bf, 4.43, 1.34, .25)),
            entry("ornamentPrecompDoubleCadenceLowerPrefix", new Symbol(0xe5c0, 5.48, 1.17, 0)),
            entry("ornamentPrecompCadenceUpperPrefix", new Symbol(0xe5c1, 4.06, .99, 0)),
            entry("ornamentPrecompCadenceUpperPrefixTurn", new Symbol(0xe5c2, 4.06, 1.34, .25)),
            entry("ornamentPrecompDoubleCadenceUpperPrefix", new Symbol(0xe5c3, 5.12, .99, 0)),
            entry("ornamentPrecompDoubleCadenceUpperPrefixTurn", new Symbol(0xe5c4, 5.11, 1.34, .25)),
            entry("ornamentTrill", new Symbol(0xe566, 2.084, 1.56, .04)),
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
            case "strong-accent" -> {
                boolean down = "down".equals(mark.getAttribute("type"));
                String placement = mark.getAttribute("placement");
                if (placement.isBlank()) yield placed(tag, down ? "below" : "above");
                yield down == placement.equals("below") ? tag : "inverted-strong-accent";
            }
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
            default -> tag;
        };
    }

    // A note symbol names a specific orientation. Ordinary chord articulations
    // use automatic placement unless the score explicitly sets a direction.
    static String explicit(String id, String side) {
        String mark = id.equals("ornamentTrill") ? id : nativeMark(id);
        if (mark == null) return null;
        if (side.isBlank()) {
            if (id.endsWith("Above")) side = "above";
            else if (id.endsWith("Below")) side = "below";
        }
        return placed(mark, side);
    }

    static String nativeMark(String id) {
        if (id.endsWith("Above") || id.endsWith("Below")) id = id.substring(0, id.length() - 5);
        if (StemAttachment.recognized(id)) return StemAttachment.mark(id);
        return switch (id) {
            case "ornamentTrill" -> null; // Native Ornament is rendered by its extension direction.
            case "articAccent" -> "accent";
            case "articMarcato" -> "strong-accent";
            case "articTenuto" -> "tenuto";
            case "articStaccato" -> "staccato";
            case "articStaccatissimo" -> "staccatissimo";
            case "prall", "ornamentShortTrill" -> "inverted-mordent";
            case "ornamentMordent", "mordent" -> "mordent";
            case "ornamentTurn", "turn" -> "turn";
            case "ornamentTurnInverted", "reverseturn" -> "inverted-turn";
            case "ornamentTurnSlash" -> "slashed-turn";
            case "ornamentTurnUp" -> "vertical-turn";
            case "ornamentTurnUpS", "ornamentTurnUpInverted" -> "inverted-vertical-turn";
            case "ornamentTremblement" -> "long-inverted-mordent";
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
            default -> SYMBOLS.containsKey(id) ? id : null;
        };
    }

    static Symbol nativeGlyph(String name) {
        String id = nativeMark(name);
        Symbol mark = id == null ? null : SYMBOLS.get(id);
        if (mark == null || mark.ornament() || mark.lift() || mark.arpeggio() || !name.endsWith("Below")) return mark;
        return symbol(mark.code() + 1);
    }

    // A lower articulation uses a separate, reflected glyph. Ornaments keep
    // the same glyph and its original bearing on either side of the staff.
    private static final Symbol[] ARTICULATIONS = new Symbol[0x20];
    private static final Symbol[] SOFT = new Symbol[8];
    private static final Symbol[] ORNAMENTS = new Symbol[0xe5c9 - 0xe566];
    private static final Symbol[] LIFTS = new Symbol[3];
    private static final Symbol[] ARPEGGIATO = new Symbol[0xe63d - 0xe634];
    static {
        ORNAMENTS[0xe59f - 0xe566] = new Symbol(0xe59f, .13, 1.33, .25);
        for (Symbol s : SYMBOLS.values()) {
            if (s.ornament()) ORNAMENTS[s.code - 0xe566] = s;
            else if (s.lift()) LIFTS[s.code - 0xe5ec] = s;
            else if (s.arpeggio()) ARPEGGIATO[s.code - 0xe634] = s;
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
        if (code >= 0xe5ec && code <= 0xe5ee) return LIFTS[code - 0xe5ec];
        if (code >= 0xe634 && code <= 0xe63c) return ARPEGGIATO[code - 0xe634];
        return code >= 0xe566 && code <= 0xe5c8 ? ORNAMENTS[code - 0xe566] : null;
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
    private static double clearMarks(List<Ink> ink, int first, Symbol symbol, double left, int side, double edge,
                                     double clearance) {
        double height = symbol.ascent + symbol.descent;
        for (int i = first; i < ink.size(); i++) {
            if (!(ink.get(i) instanceof Glyph g)) continue;
            Symbol other = symbol(g.code());
            if (other == null && !g.noteAccidental()) continue;
            double width = other == null ? Accidental.advance(g.code()) * g.scale() : other.width * g.scale();
            if (g.x() >= left + symbol.width || g.x() + width <= left) continue;
            double near = side * g.y() - g.reach(-side);
            double far = side * g.y() + g.reach(side);
            if (edge + height + clearance > near && edge < far + clearance) {
                edge = far + clearance;
                i = first - 1; // The new row may meet a previously cleared mark.
            }
        }
        return edge;
    }

    private static boolean overlaps(Notation.Stem stem, double left, double right) {
        return stem.axis() + stem.width() / 2 + .08 >= left && stem.axis() - stem.width() / 2 - .08 <= right;
    }

    private static boolean crosses(List<Notation.Stem> bridges, double left, double right, int side) {
        return bridges.stream().anyMatch(stem -> stem.direction() == -side && overlaps(stem, left, right));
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

    private static int rank(String mark) {
        int separator = mark.indexOf('|');
        mark = MarkAppearance.read(separator < 0 ? mark : mark.substring(0, separator)).name();
        if (mark.equals("staccato") || mark.endsWith(":staccato")) return 0;
        if (mark.equals("tenuto") || mark.endsWith(":tenuto")) return 1;
        return 2;
    }

    // Source order is arbitrary. The dot is nearest the note, then the
    // tenuto stroke, with larger marks and ornaments outside this pair.
    private Iterable<String> ordered() {
        if (marks.size() < 2) return marks;
        int previous = 0;
        for (var mark : marks) {
            int rank = rank(mark);
            if (rank < previous) {
                var sorted = new java.util.ArrayList<>(marks);
                sorted.sort(java.util.Comparator.comparingInt(Articulations::rank));
                return sorted;
            }
            previous = rank;
        }
        return marks;
    }

    void draw(List<Ink> ink, int first, List<Chord> chords, double top, double height,
              ToDoubleFunction<Score.Event> position, double measureEnd, List<Notation.Stem> bridges,
              CrossMarks.Recorder recorder) {
        int automatic = tablature ? -1 : polyphonic(chords) ? -chord.direction() : chord.direction();
        double above = high, below = low;
        for (String mark : ordered()) {
            var inflection = ChordLine.read(mark);
            if (inflection != null) {
                inflection.place(ink, chord, x, high, low, top);
                continue;
            }
            int split = mark.indexOf(':');
            String name = mark.substring(split + 1);
            int separator = name.indexOf('|');
            var signs = OrnamentSigns.parse(name, separator);
            if (separator >= 0) name = name.substring(0, separator);
            var appearance = MarkAppearance.read(name);
            name = appearance.name();
            boolean inverted = name.equals("inverted-strong-accent");
            if (inverted) name = "strong-accent";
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
            int side = split < 0 ? (s.arpeggio() || s.lift() || s.ornament() || s.code == 0 ? -1 : automatic) : mark.startsWith("above:") ? -1 : 1;
            double halfWidth = s.width * chord.size() * appearance.scale() / 2;
            if (split < 0 && appearance.position().automatic() && !s.beside()
                    && crosses(bridges, center - halfWidth, center + halfWidth, side))
                side = -side;
            // A second representation of the same mark on the same side is
            // redundant. Keep explicit pairs printed on opposite sides.
            if (split < 0 && marks.size() > 1 && marks.contains((side < 0 ? "above:" : "below:") + mark)) continue;
            if (s.beside()) {
                double size = chord.size() * appearance.scale();
                double near = s.flank(chord) + .87 * chord.size();
                double left = s.incoming() ? x - near - s.width * size : x + near;
                double y = s.arpeggio() ? (high + low + (s.ascent - s.descent) * size) / 2
                        : side < 0 ? high - .12 * size : low + (.12 + s.ascent) * size;
                var placed = appearance.position();
                double width = s.width * size;
                left = placed.left(left, x, x + chord.left() - Chord.STANDARD_RADIUS * chord.size(), width, Align.LEFT);
                y = placed.baseline(y, top, side > 0, s.ascent * size, s.descent * size);
                ink.add(new Glyph(s.code, left, y, size, false, size, appearance.argb()));
                signs.draw(ink, left + s.width * size / 2, y - s.ascent * size, y + s.descent * size);
                continue;
            }
            double scale = chord.size() * appearance.scale();
            s = s.scaled(scale);
            cross *= scale;
            double ascent = s.ascent, descent = s.descent;
            var placed = appearance.position();
            double glyphLeft = center - s.width / 2;
            if (!placed.equals(LabelPlacement.AUTO)) {
                double requested = placed.left(glyphLeft, center, x + chord.left() - Chord.STANDARD_RADIUS * chord.size(),
                        s.width, Align.LEFT);
                center += requested - glyphLeft;
                glyphLeft = requested;
            }
            if (!signs.signs().isEmpty()) s = new Symbol(s.code, Math.max(s.width, signs.width()),
                    ascent + signs.depth(false), descent + signs.depth(true));
            double left = center - s.width / 2;
            double staffEdge = side < 0 ? -top : top + height;
            double noteEdge = side < 0 ? -high : low;
            boolean shortMark = (s.code == 0xe4a4 || !tablature && s.code == 0xe4a2) && signs.signs().isEmpty();
            boolean articulation = !s.ornament() && s.code != 0;
            double distanceDelta = shortMark ? 0 : appearance.distanceDelta();
            double clearance = Math.max(0, (tablature ? (shortMark ? .15 : .30)
                    : articulation && side == chord.direction() ? .38 : .42) + distanceDelta);
            double headGap = shortMark && noteEdge <= staffEdge - 1 + 1e-6 ? .27 : clearance;
            double edge = Math.max(side < 0 ? -above : below, shortMark
                    ? noteEdge + .5 + headGap : articulation ? Math.max(staffEdge + .46, noteEdge + .92) + distanceDelta
                    : Math.max(staffEdge, noteEdge) + (tablature ? .46 : 1) + distanceDelta);
            for (Notation.Stem bridge : bridges) {
                if (bridge.direction() == -side && overlaps(bridge, left, left + s.width))
                    edge = Math.max(edge, side * CrossBeams.previewTip(bridge, top, height) + clearance);
            }
            for (int i = first; i < ink.size(); i++) {
                Ink op = ink.get(i);
                double obstacle;
                if (op instanceof Line l && l.x() == l.endX()) {
                    // Even a narrow dot must clear its own stem on the stem side.
                    double extra = l.stem() ? Math.max(0, (l.thickness() - Chord.STEM_WIDTH) / 2) : 0;
                    if (Math.abs(l.x() - center) > Math.max(.65, s.width / 2 + .15) + extra) continue;
                    obstacle = Math.max(side * l.y(), side * l.endY());
                } else if (op instanceof Line l && l.role() == LineRole.LEDGER) {
                    if (Math.min(l.x(), l.endX()) > left + s.width || Math.max(l.x(), l.endX()) < left) continue;
                    obstacle = Math.max(side * l.y(), side * l.endY()) + l.thickness() / 2;
                } else if (op instanceof Beam b) {
                    double start = Math.max(left, Math.min(b.x(), b.endX()));
                    double end = Math.min(left + s.width, Math.max(b.x(), b.endX()));
                    if (start > end) continue;
                    obstacle = Math.max(side * b.yAt(start), side * b.yAt(end)) + Math.max(0, side * b.thickness());
                } else if (op instanceof TabNumber tab && tablature) {
                    if (tab.x() - tab.halfWidth() > left + s.width || tab.x() + tab.halfWidth() < left) continue;
                    obstacle = side * tab.centerY() + tab.halfHeight();
                } else if (op instanceof Glyph g) {
                    var attached = StemAttachment.glyph(g.code());
                    if (attached != null) {
                        if (g.x() + attached.right() * g.scale() < left
                                || g.x() + attached.left() * g.scale() > left + s.width) continue;
                        obstacle = side * g.y() + g.reach(side);
                        edge = Math.max(edge, obstacle + clearance);
                        continue;
                    }
                    double radius = Notehead.radius(g.code());
                    boolean rest = g.rest(), duration = tablature && TabDurations.sign(g.code());
                    if (radius == 0 && !rest && !g.flag() && !duration) continue;
                    var contour = HeadContour.glyph(g.code());
                    if (contour != null) {
                        double inkRadius = Notehead.protrusionRadius(g.code()) * g.scale();
                        double headCenter = g.x() + radius * g.scale();
                        if (headCenter - inkRadius > left + s.width || headCenter + inkRadius < left) continue;
                        double from = (left - headCenter) / inkRadius, to = (left + s.width - headCenter) / inkRadius;
                        obstacle = side * g.y() + contour.reach(side, from, to) * g.verticalScale();
                    } else {
                        double width = duration ? TabDurations.width(g.code()) : Math.max(1.4, 2 * radius);
                        double inkLeft = g.x(), inkRight = g.x() + width * g.scale();
                        if (radius > 0) {
                            double headCenter = g.x() + radius * g.scale();
                            double extent = Notehead.protrusionRadius(g.code()) * g.scale();
                            inkLeft = Math.min(inkLeft, headCenter - extent);
                            inkRight = Math.max(inkRight, headCenter + extent);
                        }
                        if (inkLeft > left + s.width || inkRight < left) continue;
                        double reach = radius > 0 ? Math.max(.5 * (g.headLabel() == null ? g.scale() : g.verticalScale()),
                                Notehead.verticalReach(g.code(), side) * g.verticalScale()) : g.reach(side);
                        obstacle = side * g.y() + reach;
                    }
                } else continue;
                edge = Math.max(edge, obstacle + (obstacle < staffEdge - .2 ? headGap : clearance));
            }
            // Centre dots and tenutos in the nearest clear space. Recheck
            // neighbours after each outward step so a stack stays on its side.
            while (true) {
                if (shortMark && height > 0) {
                    double half = (s.ascent + s.descent) / 2;
                    double offset = edge + half - staffEdge;
                    if (offset < spacing / 2)
                        edge = staffEdge + Math.ceil((offset - spacing / 2) / spacing - 1e-6)
                                * spacing + spacing / 2 - half;
                }
                double next = clearMarks(ink, first, s, left, side, edge, Math.max(0, .32 + distanceDelta));
                if (next <= edge + 1e-6) break;
                edge = next;
            }
            // A strong accent's point may face the note instead of away from it.
            boolean reflected = articulation && (side > 0) != inverted;
            double originOffset = (side > 0) != reflected ? s.ascent : s.descent;
            double y = side * (edge + originOffset);
            if (!placed.equals(LabelPlacement.AUTO)) {
                double requested = placed.baseline(y, top, side > 0, s.ascent, s.descent);
                edge = Math.max(edge, side * requested - originOffset);
                edge = clearMarks(ink, first, s, left, side, edge, Math.max(0, .32 + distanceDelta));
                y = side * (edge + originOffset);
            }
            int markStart = ink.size();
            if (s.code != 0) ink.add(new Glyph(s.code + (reflected ? 1 : 0), glyphLeft, y, scale, false, scale, appearance.argb()));
            if (cross != 0) ink.add(new Glyph(0xe59f, glyphLeft + cross, y, scale, false, scale, appearance.argb()));
            signs.draw(ink, center, y - ascent, y + descent);
            if (recorder != null && placed.automatic()) recorder.add(ink, markStart, ink.size(), side, placed);
            double next = edge + (shortMark ? s.ascent + s.descent + .36
                    : Math.max(1, s.ascent + s.descent + Math.max(0, .36 + distanceDelta)));
            if (side < 0) above = -next;
            else below = next;
        }
    }
}

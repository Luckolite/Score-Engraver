package org.scoreengraver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Expressions.*;

/** Technical symbols shared by native articulations and MusicXML technical indications. */
final class StringTechnique {
    private StringTechnique() {}

    // Ink boxes in staff spaces. Several bridge signs are centred on the
    // glyph origin, and vibrato extends below its baseline.
    record Sign(int code, double left, double width, double ascent, double descent) {
        Sign(int code, double width, double ascent) { this(code, 0, width, ascent, 0); }

        void place(List<Ink> ink, MarkRows rows, Direction direction, double center, double measureStart) {
            double scale = MarkAppearance.symbolScale(direction);
            LabelPlacement position = direction.placement();
            double x = position.left(center - width * scale / 2, center, measureStart, width * scale, Align.CENTER);
            // Leave clearance from stems just outside a narrow sign's box.
            double baseline = rows.reserve(x, x + width * scale, .25, direction.below(), ascent * scale, descent * scale, position);
            ink.add(new Glyph(code, x - left * scale, baseline, scale, false, scale, direction.style().argb()));
        }
    }

    static final Map<String, Sign> SIGNS = signs();

    private static Map<String, Sign> signs() {
        Map<String, Sign> signs = new HashMap<>();
        signs.put("stringsDownBow", new Sign(0xe610, 1.25, 1.28));
        signs.put("stringsDownBowTurned", new Sign(0xe611, 1.25, 1.28));
        signs.put("stringsUpBow", new Sign(0xe612, 1, 1.98));
        signs.put("stringsUpBowTurned", new Sign(0xe613, 1, 1.98));
        signs.put("stringsHarmonic", new Sign(0xe614, .8, .8));
        signs.put("stringsHalfHarmonic", new Sign(0xe615, .8, .8));
        signs.put("stringsMuteOn", new Sign(0xe616, 1.56, .79));
        signs.put("stringsMuteOff", new Sign(0xe617, 1.56, .79));
        signs.put("stringsBowBehindBridge", new Sign(0xe618, -.856, 1.712, .86, 0));
        signs.put("stringsBowOnBridge", new Sign(0xe619, -.79, 1.58, .18, .18));
        signs.put("stringsBowOnTailpiece", new Sign(0xe61a, -.79, 1.58, .18, .19));
        signs.put("stringsOverpressureDownBow", new Sign(0xe61b, 1.26, 1.28));
        signs.put("stringsOverpressureUpBow", new Sign(0xe61c, 1, 1.97));
        signs.put("stringsOverpressurePossibileDownBow", new Sign(0xe61d, 1.26, 1.28));
        signs.put("stringsOverpressurePossibileUpBow", new Sign(0xe61e, 1.09, 1.98));
        signs.put("stringsOverpressureNoDirection", new Sign(0xe61f, 1.26, .91));
        signs.put("stringsJeteAbove", new Sign(0xe620, 2.85, .96));
        signs.put("stringsJeteBelow", new Sign(0xe621, 2.85, .96));
        signs.put("stringsFouette", new Sign(0xe622, .64, 1.65));
        signs.put("stringsVibratoPulse", new Sign(0xe623, -1.068, 2.136, 1.25, 1.28));
        signs.put("stringsThumbPosition", new Sign(0xe624, .69, 1.19));
        signs.put("stringsThumbPositionTurned", new Sign(0xe625, .69, 1.19));
        signs.put("stringsChangeBowDirection", new Sign(0xe626, 0, 3.79, 1.71, .3));
        String[] counts = {"OneString", "TwoStrings", "ThreeStrings", "FourStrings"};
        for (int i = 0; i < counts.length; i++)
            signs.put("stringsBowBehindBridge" + counts[i], new Sign(0xe627 + i, -.856, 1.712, 2.01, 0));
        signs.put("pluckedSnapPizzicatoBelow", new Sign(0xe630, .8, 1.2));
        signs.put("pluckedSnapPizzicatoAbove", new Sign(0xe631, .8, 1.2));
        signs.put("pluckedBuzzPizzicato", new Sign(0xe632, 1.2, .8));
        signs.put("pluckedLeftHandPizzicato", new Sign(0xe633, 1.09, 1.09));
        signs.put("brassMuteClosed", new Sign(0xe5e5, 1.09, 1.09));
        signs.put("brassMuteHalfClosed", new Sign(0xe5e6, 1.22, 1.22));
        signs.put("brassMuteOpen", new Sign(0xe5e7, 1.22, 1.22));
        TechniqueSigns.register(signs);
        ExtendedTechniques.register(signs);
        return Map.copyOf(signs);
    }

    private static final boolean[] CODES = new boolean[0xee8c - 0xe5e1];
    static {
        for (Sign s : SIGNS.values()) CODES[s.code - 0xe5e1] = true;
    }

    static boolean isSign(int code) {
        return code >= 0xe5e1 && code - 0xe5e1 < CODES.length && CODES[code - 0xe5e1];
    }

    static void musicXml(Element item, Time time, List<Direction> out, int start) {
        String placement = item.getAttribute("placement");
        boolean lower = placement.equals("below");
        String tag = item.getTagName();
        if (tag.equals("up-bow") || tag.equals("down-bow")) {
            out.add(MarkAppearance.symbolDirection(time, Mark.BOW, tag, lower, item, 1, false));
            return;
        }
        if (tag.equals("tap") && !item.getTextContent().isBlank()) {
            Fingering.musicXml(item, time, out, start);
            return;
        }
        if ((tag.equals("heel") || tag.equals("toe")) && item.getAttribute("substitution").equals("yes")
                && out.size() > start) {
            Direction prior = out.get(out.size() - 1);
            boolean heel = tag.equals("heel");
            if (prior.mark() == Mark.STRING_TECHNIQUE
                    && prior.value().equals(heel ? "keyboardPedalToe2" : "keyboardPedalHeel1")
                    && (placement.isBlank() || lower == prior.below())) {
                String pair = heel ? "keyboardPedalToeToHeel" : "keyboardPedalHeelToToe";
                out.set(out.size() - 1, new Direction(time, Mark.STRING_TECHNIQUE, pair, prior.below(), prior.style()).positioned(prior.placement()));
                return;
            }
        }
        String name = item.getAttribute("smufl");
        if (!SIGNS.containsKey(name)) {
            name = switch (tag) {
                case "open-string" -> "stringsHarmonic";
                // Artificial harmonics use the separately authored diamond head.
                // The open circle identifies a natural harmonic.
                case "harmonic" -> Xml.has(item, "artificial") ? "" : "stringsHarmonic";
                case "stopped" -> "brassMuteClosed";
                case "open" -> "brassMuteOpen";
                case "thumb-position" -> lower ? "stringsThumbPositionTurned" : "stringsThumbPosition";
                case "snap-pizzicato" -> lower ? "pluckedSnapPizzicatoBelow" : "pluckedSnapPizzicatoAbove";
                default -> TechniqueSigns.musicXml(item, lower);
            };
        }
        // One circle can describe both a harmonic and an open string.
        // Check only this note, never a neighbouring grace note or chord tone.
        if (name.equals("stringsHarmonic")) {
            for (int i = start; i < out.size(); i++) {
                Direction d = out.get(i);
                if (d.below() == lower && (d.mark() == Mark.OPEN_STRING
                        || d.mark() == Mark.STRING_TECHNIQUE && d.value().equals(name))) return;
            }
            if (tag.equals("open-string")) {
                out.add(MarkAppearance.symbolDirection(time, Mark.OPEN_STRING, "open", lower, item, 1, false));
                return;
            }
        }
        if (name.isEmpty() && tag.equals("other-technical") && !item.getTextContent().isBlank()) {
            out.add(new Direction(time, Mark.WORDS, item.getTextContent().strip(), lower));
            return;
        }
        add(name, placement, time, out, item, false);
    }

    static void nativeItem(Element item, Time time, List<Direction> out) {
        String side = Xml.text(item, "placement");
        if (side.isBlank()) side = Xml.text(item, "direction");
        add(Xml.text(item, "subtype"), side, time, out, item, true);
    }

    private static void add(String name, String side, Time time, List<Direction> out, Element item, boolean nativeFormat) {
        if (!SIGNS.containsKey(name)) return;
        out.add(MarkAppearance.symbolDirection(time, Mark.STRING_TECHNIQUE, name, below(name, side), item, 1, nativeFormat));
    }

    private static boolean below(String name, String side) {
        return switch (side) {
            case "above", "up" -> false;
            case "below", "down" -> true;
            default -> name.endsWith("Below") || name.endsWith("Turned");
        };
    }

    static void noteSymbol(String name, String side, Time time, List<Direction> out, int first,
                           Element item, boolean nativeFormat) {
        if ((nativeFormat ? InstrumentDirection.find(name) : InstrumentDirection.literal(name)) == null) return;
        boolean lower = below(name, side);
        for (int i = first; i < out.size(); i++) {
            var existing = out.get(i);
            if (existing.below() != lower) continue;
            String prior = switch (existing.mark()) {
                case OPEN_STRING -> "stringsHarmonic";
                case BOW -> existing.value().equals("up-bow") ? "stringsUpBow" : "stringsDownBow";
                case STRING_TECHNIQUE, INSTRUMENT_SYMBOL, LITERAL_ORNAMENT -> existing.value();
                default -> "";
            };
            if (prior.equals(name)) return;
        }
        Mark mark = SIGNS.containsKey(name) ? Mark.STRING_TECHNIQUE : Mark.INSTRUMENT_SYMBOL;
        if (!nativeFormat && InstrumentDirection.find(name) == null && item.getTagName().equals("other-ornament"))
            mark = Mark.LITERAL_ORNAMENT;
        double normal = mark == Mark.INSTRUMENT_SYMBOL && name.startsWith("pict") ? .78 : 1;
        out.add(MarkAppearance.symbolDirection(time, mark, name, lower, item, normal, nativeFormat));
    }

    static void draw(List<Ink> ink, MarkRows rows, Direction d, double x, double measureStart) {
        Sign sign = switch (d.mark()) {
            case OPEN_STRING -> SIGNS.get("stringsHarmonic");
            case BOW -> SIGNS.get(d.value().equals("up-bow") ? "stringsUpBow" : "stringsDownBow");
            case STRING_TECHNIQUE -> SIGNS.get(d.value());
            default -> null;
        };
        if (sign != null) sign.place(ink, rows, d, x, measureStart);
    }
}

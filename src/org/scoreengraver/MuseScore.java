package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Measure/voice representation used in MSCX 3 and 4. */
final class MuseScore {
    private MuseScore() {}

    static Score read(Element root) throws SAXException {
        List<Element> scores = children(root, "Score");
        if (scores.isEmpty()) throw new SAXException("Missing Score");
        List<List<Bar>> staves = new ArrayList<>();
        Element score = scores.get(0);
        var definitions = children(score, "Part").stream().flatMap(p -> children(p, "Staff").stream()).toList();
        for (Element staff : children(score, "Staff")) {
            var state = new Staff();
            state.division = number(score, "Division", 480);
            if (staves.size() < definitions.size())
                for (var type : children(definitions.get(staves.size()), "StaffType"))
                    if ("tablature".equals(type.getAttribute("group"))) {
                        state.strings = number(type, "lines", 6);
                        state.clef("TAB");
                    }
            List<Bar> bars = new ArrayList<>();
            for (Element measure : children(staff, "Measure")) bars.add(state.bar(measure));
            staves.add(bars);
        }
        return new Score(staves);
    }

    private static final class Staff {
        int bottom = 30, glyph = 0xe050, line = 2, fifths, beats = 4, unit = 4;
        int strings = 6, division;
        Time measureStart = Time.ZERO;
        final List<Direction> directions = new ArrayList<>();
        boolean newSystem;

        Bar bar(Element measure) throws SAXException {
            List<Event> events = new ArrayList<>();
            int voice = 0;
            for (Element layer : children(measure, "voice"))
                voice(layer, Integer.toString(++voice), measure.getAttribute("len"), events);
            if (voice == 0) voice(measure, "1", measure.getAttribute("len"), events);
            String length = measure.getAttribute("len");
            measureStart = measureStart.plus(length.isEmpty() ? new Time(4L * beats, unit) : fraction(length));
            Bar bar = new Bar(bottom, glyph, line, fifths, beats, unit, newSystem, glyph == 0xe06d ? strings : 0, events, directions);
            directions.clear();
            newSystem = children(measure, "LayoutBreak").stream()
                    .anyMatch(b -> !text(b, "subtype").equals("nobreak"));
            return bar;
        }

        void voice(Element layer, String id, String length, List<Event> events) throws SAXException {
            Time cursor = Time.ZERO;
            int graceIndex = 0;
            var ratios = new ArrayDeque<Time>();
            for (Element item : children(layer, null)) {
                switch (item.getTagName()) {
                    case "Tempo", "StaffText", "Expression", "RehearsalMark", "Dynamic", "Spanner" ->
                            Directions.nativeItem(item, cursor, directions);
                    case "tick" -> {
                        Time absolute = new Time(Long.parseLong(item.getTextContent().trim()), division);
                        cursor = absolute.plus(new Time(-measureStart.numerator(), measureStart.denominator()));
                    }
                    case "Clef" -> clef(text(item, "concertClefType"));
                    case "KeySig" -> fifths = number(item, "concertKey", number(item, "accidental", 0));
                    case "TimeSig" -> {
                        beats = number(item, "sigN", beats);
                        unit = number(item, "sigD", unit);
                    }
                    case "location" -> {
                        if (has(item, "fractions")) cursor = cursor.plus(fraction(text(item, "fractions")));
                    }
                    case "Tuplet" -> ratios.push(new Time(number(item, "normalNotes", 2),
                            number(item, "actualNotes", 3)));
                    case "endTuplet" -> {
                        if (ratios.isEmpty()) throw new SAXException("Unmatched tuplet end");
                        ratios.pop();
                    }
                    case "Chord", "Rest" -> {
                        String voice = has(item, "track")
                                ? Integer.toString(number(item, "track", 0) % 4 + 1) : id;
                        boolean grace = children(item, null).stream().map(Element::getTagName)
                                .anyMatch(n -> n.startsWith("grace") || n.equals("acciaccatura")
                                        || n.equals("appoggiatura"));
                        graceIndex = grace ? graceIndex + 1 : 0;
                        String type = text(item, "durationType");
                        int value = Durations.value(type);
                        int dots = number(item, "dots", 0);
                        if (dots < 0 || dots > 4) throw new SAXException("Invalid dots");
                        Time duration = new Time(4 * ((2L << dots) - 1), (long) value << dots);
                        if (type.equals("measure"))
                            duration = length.isEmpty() ? new Time(4L * beats, unit) : fraction(length);
                        for (Element encoded : children(item, "duration")) {
                            if (encoded.hasAttribute("z") && encoded.hasAttribute("n"))
                                duration = fraction(encoded.getAttribute("z") + "/" + encoded.getAttribute("n"));
                            else duration = fraction(encoded.getTextContent().trim());
                        }
                        if (grace) duration = Time.ZERO;
                        for (Time ratio : ratios)
                            duration = new Time(Math.multiplyExact(duration.numerator(), ratio.numerator()),
                                    Math.multiplyExact(duration.denominator(), ratio.denominator()));
                        int direction = switch (text(item, "StemDirection")) {
                            case "up" -> 1;
                            case "down" -> -1;
                            default -> 0;
                        };
                        if (item.getTagName().equals("Rest")) {
                            events.add(new Event(cursor, duration, voice, null, 0, "", value, dots,
                                    direction, false, 0, visible(item), List.of(), List.of(), Style.DEFAULT));
                        } else {
                            boolean first = true;
                            var marks = marks(item);
                            for (Element note : children(item, "Note")) {
                                Pitch p = pitch(note);
                                events.add(new Event(cursor, duration, voice, p.step, p.alter,
                                        accidental(note), value, dots, direction, grace, graceIndex,
                                        visible(item) && visible(note), List.of(), marks, style(item, note, first)));
                                first = false;
                            }
                        }
                        cursor = cursor.plus(duration);
                    }
                }
            }
            if (!ratios.isEmpty()) throw new SAXException("Unclosed tuplet");
        }

        void clef(String type) throws SAXException {
            switch (type) {
                case "TAB", "TAB4" -> { glyph = 0xe06d; line = 5; bottom = -8; }
                case "G8va" -> { glyph = 0xe053; line = 2; bottom = 37; }
                case "G8vb" -> { glyph = 0xe052; line = 2; bottom = 23; }
                case "G" -> { glyph = 0xe050; line = 2; bottom = 30; }
                case "F" -> { glyph = 0xe062; line = 4; bottom = 18; }
                case "C1", "C2", "C3", "C4", "C5" -> {
                    glyph = 0xe05c;
                    line = type.charAt(1) - '0';
                    bottom = 28 - 2 * (line - 1);
                }
                default -> throw new SAXException("Unsupported clef " + type);
            }
        }
    }

    private static Time fraction(String value) throws SAXException {
        String[] parts = value.split("/");
        if (parts.length != 2) throw new SAXException("Invalid fraction");
        return new Time(Math.multiplyExact(4L, Long.parseLong(parts[0])), Long.parseLong(parts[1]));
    }

    private record Pitch(int step, int alter) {}
    private static final int[] NATURAL = {0, 2, 4, 5, 7, 9, 11};
    private static final int[] DEFAULT_TPC = {14, 21, 16, 11, 18, 13, 20, 15, 10, 17, 12, 19};

    private static Pitch pitch(Element note) throws SAXException {
        int midi = number(note, "pitch", -1);
        if (midi < 0 || midi > 127) throw new SAXException("Invalid MIDI pitch");
        // Tonal pitch classes ascend by fifths. F natural starts the naturals at 13.
        int tpc = number(note, "tpc", DEFAULT_TPC[midi % 12]);
        int degree = Math.floorMod((tpc - 14) * 4, 7);
        int alter = Math.floorDiv(tpc - 13, 7);
        int c = midi - alter - NATURAL[degree];
        if (c % 12 != 0) throw new SAXException("Inconsistent tonal pitch class");
        return new Pitch(7 * (c / 12 - 1) + degree, alter);
    }

    private static Style style(Element chord, Element note, boolean first) {
        BeamMode mode = switch (text(chord, "BeamMode")) {
            case "begin" -> BeamMode.START;
            case "mid" -> BeamMode.JOIN;
            case "no" -> BeamMode.SINGLE;
            case "begin16" -> BeamMode.BREAK_SECONDARY;
            case "begin32" -> BeamMode.BREAK_TERTIARY;
            default -> BeamMode.AUTO;
        };
        List<Endpoint> endpoints = new ArrayList<>();
        if (first) endpoints(chord, CurveKind.SLUR, endpoints);
        endpoints(note, CurveKind.TIE, endpoints);
        int string = number(note, "string", -1), fret = number(note, "fret", -1);
        return new Style(mode, has(chord, "acciaccatura"), endpoints,
                string >= 0 && fret >= 0 ? new Fret(string + 1, fret) : null);
    }

    private static void endpoints(Element parent, CurveKind kind, List<Endpoint> result) {
        String name = kind == CurveKind.SLUR ? "Slur" : "Tie";
        for (Element span : children(parent, "Spanner")) {
            if (!name.equals(span.getAttribute("type"))) continue;
            int direction = 0;
            for (Element detail : children(span, name))
                direction = switch (text(detail, "up")) {
                    case "up" -> 1;
                    case "down" -> -1;
                    default -> 0;
                };
            if (has(span, "prev")) result.add(new Endpoint(kind, false, 1, 0));
            if (has(span, "next")) result.add(new Endpoint(kind, true, 1, direction));
        }
    }

    private static boolean visible(Element item) {
        return !"0".equals(text(item, "visible"));
    }

    private static List<String> marks(Element chord) {
        List<String> result = new ArrayList<>();
        for (Element item : children(chord, null)) {
            if (!item.getTagName().equals("Articulation") && !item.getTagName().equals("Ornament")) continue;
            String type = text(item, "subtype").replace("Above", "").replace("Below", "");
            switch (type) {
                case "articAccent" -> result.add("accent");
                case "articMarcato" -> result.add("strong-accent");
                case "articTenuto" -> result.add("tenuto");
                case "articStaccato" -> result.add("staccato");
                case "ornamentShortTrill" -> result.add("inverted-mordent");
            }
        }
        return result;
    }

    private static String accidental(Element note) {
        for (var accidental : children(note, "Accidental")) {
            return switch (text(accidental, "subtype")) {
                case "accidentalSharp", "sharp" -> "sharp";
                case "accidentalFlat", "flat" -> "flat";
                case "accidentalNatural", "natural" -> "natural";
                case "accidentalDoubleSharp", "double sharp" -> "double-sharp";
                case "accidentalDoubleFlat", "double flat" -> "flat-flat";
                default -> "";
            };
        }
        return "";
    }
}

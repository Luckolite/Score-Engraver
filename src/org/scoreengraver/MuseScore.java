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

    static Score read(Element root, Element style) throws SAXException {
        List<Element> scores = children(root, "Score");
        if (scores.isEmpty()) throw new SAXException("Missing Score");
        List<List<Bar>> staves = new ArrayList<>();
        Element score = scores.get(0);
        FormReader form = new FormReader();
        StaffMoves moves = new StaffMoves();
        Element styles = style == null ? score : style;
        var diagramDefaults = DiagramReader.Defaults.read(styles);
        boolean concert = children(styles, "Style").stream().anyMatch(s -> number(s, "concertPitch", 0) != 0);
        var definitions = children(score, "Part").stream().flatMap(p -> children(p, "Staff").stream()).toList();
        for (Element staff : children(score, "Staff")) {
            var state = new Staff(moves, staves.size(), diagramDefaults);
            state.division = number(score, "Division", 480);
            if (staves.size() < definitions.size()) {
                Element definition = definitions.get(staves.size());
                String initial = text(definition, "defaultClef");
                if (!initial.isEmpty()) state.track.clef(Time.ZERO, clef(initial));
                boolean percussion = initial.startsWith("PERC");
                for (var type : children(definition, "StaffType")) {
                    if ("tablature".equals(type.getAttribute("group"))) {
                        state.staffLines = number(type, "lines", 6);
                        state.track.clef(Time.ZERO, clef("TAB"));
                    } else if ("percussion".equals(type.getAttribute("group"))) {
                        percussion = true;
                        state.staffLines = number(type, "lines", 5);
                    }
                }
                var part = (Element) definition.getParentNode();
                var instruments = children(part, "Instrument");
                Element instrument = instruments.isEmpty() ? part : instruments.get(0);
                if (percussion || number(instrument, "useDrumset", 0) != 0) {
                    state.drums = new DrumMap(instrument, state.staffLines == 0 ? 5 : state.staffLines);
                    state.track.clef(Time.ZERO, clef("PERC"));
                } else if (!concert) {
                    state.written = new Transposition(number(instrument, "transposeChromatic", 0),
                            number(instrument, "transposeDiatonic", 0));
                }
            }
            List<Bar> bars = new ArrayList<>();
            for (Element measure : children(staff, "Measure")) {
                // MuseScore inserts a display measure after the first real bar of a rest run.
                if (has(measure, "multiMeasureRest")) {
                    form.rest(bars.size() - 1, number(measure, "multiMeasureRest", 0));
                    continue;
                }
                form.nativeMeasure(measure, bars.size());
                bars.add(state.bar(measure));
            }
            staves.add(bars);
        }
        moves.apply(staves);
        return new Score(staves, StaffGroups.nativeGroups(definitions, staves.size()),
                StaffGroups.nativeBarlines(definitions, staves.size()), Paper.nativeStyle(style == null ? score : style),
                form.finish(staves.isEmpty() ? 0 : staves.get(0).size()), Credits.nativeScore(score),
                Numbering.nativeScore(score, style == null ? score : style),
                PartNames.nativeScore(score, style == null ? score : style, staves.size()));
    }

    private static final class Staff {
        private final StaffMoves moves;
        private final int staff;
        private final java.util.Set<String> ottavas = new java.util.HashSet<>();
        private int barIndex;

        private final DiagramReader.Defaults diagramDefaults;

        Staff(StaffMoves moves, int staff, DiagramReader.Defaults diagramDefaults) {
            this.diagramDefaults = diagramDefaults;
            this.moves = moves;
            this.staff = staff;
        }

        Transposition written = new Transposition(0, 0);
        final SignatureTrack track = new SignatureTrack();
        int staffLines, division;
        DrumMap drums;
        Time measureStart = Time.ZERO;
        final List<Tuplet> tuplets = new ArrayList<>();
        final List<Direction> directions = new ArrayList<>();
        Break before = Break.AUTO;

        Bar bar(Element measure) throws SAXException {
            List<Event> events = new ArrayList<>();
            int voice = 0;
            for (Element layer : children(measure, "voice"))
                voice(layer, Integer.toString(++voice), measure.getAttribute("len"), events);
            if (voice == 0) voice(measure, "1", measure.getAttribute("len"), events);
            String length = measure.getAttribute("len");
            measureStart = measureStart.plus(length.isEmpty() ? track.openingMeter().duration() : fraction(length));
            Bar bar = track.finish(before, staffLines, events, directions, tuplets);
            tuplets.clear();
            directions.clear();
            before = Break.AUTO;
            for (Element b : children(measure, "LayoutBreak")) {
                String type = text(b, "subtype");
                if (type.equals("page")) before = Break.PAGE;
                else if (before == Break.AUTO && !type.equals("nobreak")) before = Break.SYSTEM;
            }
            barIndex++;
            return bar;
        }

        void voice(Element layer, String id, String length, List<Event> events) throws SAXException {
            Time cursor = Time.ZERO;
            int graceIndex = 0;
            var ratios = new ArrayDeque<Time>();
            var beams = LegacyBeams.read(layer);
            var starts = new ArrayDeque<Tuplets.Start>();
            for (Element item : children(layer, null)) {
                switch (item.getTagName()) {
                    case "Harmony", "FretDiagram" -> Harmony.nativeItem(item, cursor, directions, diagramDefaults);
                    case "Fermata", "Tempo", "StaffText", "Expression", "RehearsalMark", "Dynamic", "Spanner" ->
                            Directions.nativeItem(item, cursor, directions);
                    case "Ottava" -> {
                        ottavas.add(item.getAttribute("id"));
                        Directions.nativeItem(item, cursor, directions);
                    }
                    case "endSpanner" -> {
                        if (ottavas.remove(item.getAttribute("id")))
                            directions.add(new Direction(cursor, Mark.OCTAVE_END, "stop", false));
                    }
                    case "tick" -> {
                        Time absolute = new Time(Long.parseLong(item.getTextContent().trim()), division);
                        cursor = absolute.plus(new Time(-measureStart.numerator(), measureStart.denominator()));
                    }
                    case "Clef" -> {
                        String sign = written.chromatic != 0 ? text(item, "transposingClefType") : "";
                        track.clef(cursor, clef(sign.isEmpty() ? text(item, "concertClefType") : sign));
                    }
                    case "KeySig" -> {
                        int key = number(item, "concertKey", number(item, "accidental", 0));
                        track.key(cursor, written.chromatic == 0 ? key : number(item, "actualKey", written.key(key)));
                    }
                    case "TimeSig" -> track.meter(cursor, new Meter(number(item, "sigN", track.openingMeter().beats()),
                            number(item, "sigD", track.openingMeter().unit())));
                    case "location" -> {
                        if (has(item, "fractions")) cursor = cursor.plus(fraction(text(item, "fractions")));
                    }
                    case "Tuplet" -> {
                        int normal = number(item, "normalNotes", 2), actual = number(item, "actualNotes", 3);
                        ratios.push(new Time(normal, actual));
                        starts.push(new Tuplets.Start(cursor, id, actual, normal, "1".equals(text(item, "bracketType"))));
                    }
                    case "endTuplet" -> {
                        if (ratios.isEmpty()) throw new SAXException("Unmatched tuplet end");
                        ratios.pop();
                        tuplets.add(starts.pop().end(cursor));
                    }
                    case "Chord", "Rest" -> {
                        int firstEvent = events.size();
                        if (visible(item)) {
                            int start = directions.size();
                            for (Element mark : children(item, "Articulation"))
                                Directions.nativeItem(mark, cursor, directions);
                            Directions.attach(directions, start, events.size());
                        }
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
                            duration = length.isEmpty() ? track.openingMeter().duration() : fraction(length);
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
                                if (visible(item) && visible(note)) {
                                    int start = directions.size();
                                    for (Element finger : children(note, "Fingering"))
                                        Directions.nativeItem(finger, cursor, directions);
                                    Directions.attach(directions, start, events.size());
                                }
                                DrumMap.Hit hit = drums == null ? null : drums.lookup(number(note, "pitch", -1));
                                Pitch p = hit == null ? pitch(note, written) : new Pitch(hit.step(), 0);
                                if (first && hit != null && direction == 0) direction = hit.stem();
                                events.add(new Event(cursor, duration, voice, p.step, p.alter,
                                        hit == null ? accidental(note) : "", value, dots, direction, grace, graceIndex,
                                        visible(item) && visible(note), beams.getOrDefault(item, List.of()), marks, style(item, note, first, hit)));
                                first = false;
                            }
                        }
                        int move = number(item, "move", 0);
                        if (move != 0) moves.add(barIndex, staff, move, firstEvent, events.size());
                        cursor = cursor.plus(duration);
                    }
                }
            }
            if (!ratios.isEmpty()) throw new SAXException("Unclosed tuplet");
        }

    }

    private static Clef clef(String type) throws SAXException {
        return switch (type) {
            case "PERC", "PERC2" -> Clef.of("percussion", 3, 0);
            case "TAB", "TAB4" -> Clef.of("TAB", 5, 0);
            case "G", "G8va", "G8vb", "F", "F8va", "F8vb" ->
                    Clef.of(type.substring(0, 1), type.startsWith("G") ? 2 : 4,
                            type.endsWith("va") ? 1 : type.endsWith("vb") ? -1 : 0);
            case "C1", "C2", "C3", "C4", "C5" -> Clef.of("C", type.charAt(1) - '0', 0);
            default -> throw new SAXException("Unsupported clef " + type);
        };
    }

    static Time fraction(String value) throws SAXException {
        String[] parts = value.split("/");
        if (parts.length != 2) throw new SAXException("Invalid fraction");
        return new Time(Math.multiplyExact(4L, Long.parseLong(parts[0])), Long.parseLong(parts[1]));
    }

    private record Pitch(int step, int alter) {}
    private static final int[] NATURAL = {0, 2, 4, 5, 7, 9, 11};
    private static final int[] DEFAULT_TPC = {14, 21, 16, 11, 18, 13, 20, 15, 10, 17, 12, 19};

    /** Native pitches are sounding MIDI. Written spelling uses the inverse instrument interval. */
    private record Transposition(int chromatic, int diatonic) {
        int fifths() { return 12 * diatonic - 7 * chromatic; }

        int key(int concert) {
            int result = concert + fifths();
            if (result > 7 || result < -7) result = Math.floorMod(result + 6, 12) - 6;
            return result;
        }
    }

    private static Pitch pitch(Element note, Transposition written) throws SAXException {
        int midi = number(note, "pitch", -1);
        if (midi < 0 || midi > 127) throw new SAXException("Invalid MIDI pitch");
        int tpc = number(note, "tpc", DEFAULT_TPC[midi % 12]);
        if (written.chromatic != 0) {
            midi -= written.chromatic;
            tpc = number(note, "tpc2", tpc + written.fifths());
        }
        int degree = Harmony.degree(tpc);
        int alter = Harmony.alteration(tpc);
        int c = midi - alter - NATURAL[degree];
        if (c % 12 != 0) throw new SAXException("Inconsistent tonal pitch class");
        return new Pitch(7 * (c / 12 - 1) + degree, alter);
    }

    private static Style style(Element chord, Element note, boolean first, DrumMap.Hit hit) throws SAXException {
        BeamMode mode = switch (text(chord, "BeamMode")) {
            case "begin" -> BeamMode.START;
            case "mid" -> BeamMode.JOIN;
            case "no" -> BeamMode.SINGLE;
            case "begin16" -> BeamMode.BREAK_SECONDARY;
            case "begin32" -> BeamMode.BREAK_TERTIARY;
            default -> BeamMode.AUTO;
        };
        List<Endpoint> endpoints = new ArrayList<>();
        if (first) endpoints(chord, endpoints);
        endpoints(note, endpoints);
        Roll roll = null;
        for (Element arpeggio : children(chord, "Arpeggio")) {
            if (visible(arpeggio)) {
                // Native spans count voice tracks inclusively, four tracks per staff.
                int tracks = Math.max(1, number(arpeggio, "span", 1));
                RollStyle shape = switch (text(arpeggio, "subtype")) {
                    case "1" -> RollStyle.UP;
                    case "2" -> RollStyle.DOWN;
                    case "3" -> RollStyle.BRACKET;
                    case "4" -> RollStyle.STRAIGHT_UP;
                    case "5" -> RollStyle.STRAIGHT_DOWN;
                    default -> RollStyle.NORMAL;
                };
                roll = new Roll(-1, 1, 1 + (tracks - 1) / 4, shape);
            }
        }
        int string = number(note, "string", -1), fret = number(note, "fret", -1);
        String name = text(note, "head");
        Notehead head = hit != null && (name.isEmpty() || name.equals("auto")) ? hit.head() : Notehead.parse(name);
        return new Style(mode, has(chord, "acciaccatura"), endpoints,
                string >= 0 && fret >= 0 ? new Fret(string + 1, fret) : null, first ? Lyric.nativeScore(chord) : List.of(),
                roll, null, head, hit != null);
    }

    private static void endpoints(Element parent, List<Endpoint> result) {
        if (parent.getTagName().equals("Note")) {
            for (Element tie : children(parent, "Tie"))
                result.add(new Endpoint(CurveKind.TIE, true, legacyId(tie), 0));
            for (Element stop : children(parent, "endSpanner"))
                result.add(new Endpoint(CurveKind.TIE, false, legacyId(stop), 0));
        }
        for (Element span : children(parent, "Spanner")) {
            String name = span.getAttribute("type");
            CurveKind type = switch (name) {
                case "Slur" -> CurveKind.SLUR;
                case "Tie" -> CurveKind.TIE;
                case "Glissando" -> CurveKind.SLIDE;
                default -> null;
            };
            if (type == null) continue;
            int direction = 0;
            SlideStyle slide = SlideStyle.PLAIN;
            for (Element detail : children(span, name)) {
                if (type == CurveKind.SLIDE) {
                    String label = has(detail, "text") ? text(detail, "text") : "gliss.";
                    SlideLine line = text(detail, "subtype").equals("1") ? SlideLine.WAVY : SlideLine.SOLID;
                    slide = new SlideStyle(line, label);
                }
                direction = switch (text(detail, "up")) {
                    case "up" -> 1;
                    case "down" -> -1;
                    default -> 0;
                };
            }
            if (has(span, "prev")) result.add(new Endpoint(type, false, 1, 0));
            if (has(span, "next")) result.add(new Endpoint(type, true, 1, direction, slide));
        }
    }

    private static int legacyId(Element item) {
        String id = item.getAttribute("id");
        return id.isEmpty() ? 1 : Integer.parseInt(id);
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
                case "prall", "ornamentShortTrill" -> result.add("inverted-mordent");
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

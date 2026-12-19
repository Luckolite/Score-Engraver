package org.scoreengraver;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Xml.*;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;

/** Partwise MusicXML. Each part shares one time cursor across voices and staves. */
public final class MusicXml {
    private MusicXml() {}

    public static Score read(InputStream input) throws Exception {
        return read(Xml.parse(input));
    }

    static Score read(Element root) throws SAXException {
        if (!root.getTagName().equals("score-partwise")) throw new SAXException("Expected score-partwise");
        boolean explicitBeams = children(root, "identification").stream()
                .flatMap(i -> children(i, "encoding").stream())
                .flatMap(e -> children(e, "supports").stream())
                .anyMatch(s -> "beam".equals(s.getAttribute("element")) && "yes".equals(s.getAttribute("type")));
        List<List<Bar>> result = new ArrayList<>();
        for (Element part : children(root, "part")) {
            List<Staff> group = new ArrayList<>();
            group.add(new Staff());
            int divisions = 1;
            for (Element measure : children(part, "measure")) {
                Time cursor = Time.ZERO, onset = cursor;
                int graceIndex = 0;
                boolean newSystem = false;
                for (Element e : children(measure, null)) {
                    switch (e.getTagName()) {
                        case "print" -> newSystem |= "yes".equals(e.getAttribute("new-system"))
                                || "yes".equals(e.getAttribute("new-page"));
                        case "attributes" -> {
                            divisions = number(e, "divisions", divisions);
                            int count = number(e, "staves", group.size());
                            if (count < 1 || count > 128) throw new SAXException("Invalid staff count");
                            while (group.size() < count) group.add(new Staff());
                            for (int i = 0; i < group.size(); i++) group.get(i).attributes(e, i + 1);
                        }
                        case "backup", "forward" -> {
                            int sign = e.getTagName().equals("backup") ? -1 : 1;
                            cursor = cursor.plus(new Time(sign * (long) number(e, "duration", 0), divisions));
                            if (cursor.numerator() < 0) throw new SAXException("Backup before measure");
                            graceIndex = 0;
                        }
                        case "direction" -> Directions.musicXml(e, cursor, divisions,
                                group.get(number(e, "staff", 1) - 1).directions);
                        case "note" -> {
                            boolean grace = has(e, "grace"), chord = has(e, "chord");
                            Time duration = new Time(grace ? 0 : number(e, "duration", 0), divisions);
                            if (!chord) {
                                onset = cursor;
                                cursor = cursor.plus(duration);
                                graceIndex = grace ? graceIndex + 1 : 0;
                            }
                            group.get(number(e, "staff", 1) - 1).events.add(note(e, onset, duration, graceIndex, explicitBeams));
                        }
                    }
                }
                for (Staff staff : group) staff.finish(newSystem);
            }
            for (Staff staff : group) result.add(staff.bars);
        }
        return new Score(result);
    }

    private static final class Staff {
        int strings = 6;
        int bottom = 30, glyph = 0xe050, line = 2, fifths, beats = 4, unit = 4;
        final List<Bar> bars = new ArrayList<>();
        final List<Direction> directions = new ArrayList<>();
        final List<Event> events = new ArrayList<>();

        void attributes(Element attributes, int index) {
            for (Element item : children(attributes, null)) {
                String staff = item.getAttribute("number");
                if (!staff.isEmpty() && Integer.parseInt(staff) != index) continue;
                switch (item.getTagName()) {
                    case "staff-details" -> strings = number(item, "staff-lines", strings);
                    case "key" -> fifths = number(item, "fifths", 0);
                    case "time" -> {
                        beats = number(item, "beats", beats);
                        unit = number(item, "beat-type", unit);
                    }
                    case "clef" -> {
                        line = number(item, "line", 2);
                        int reference = switch (text(item, "sign")) {
                            case "TAB" -> { glyph = 0xe06d; yield 0; }
                            case "F" -> { glyph = 0xe062; yield 24; }
                            case "C" -> { glyph = 0xe05c; yield 28; }
                            case "G" -> { glyph = 0xe050; yield 32; }
                            default -> throw new IllegalArgumentException("Unsupported clef");
                        };
                        bottom = reference - 2 * (line - 1) + 7 * number(item, "clef-octave-change", 0);
                    }
                }
            }
        }

        void finish(boolean newSystem) {
            bars.add(new Bar(bottom, glyph, line, fifths, beats, unit, newSystem, glyph == 0xe06d ? strings : 0, events, directions));
            directions.clear();
            events.clear();
        }
    }

    private static Event note(Element e, Time onset, Time duration, int graceIndex, boolean explicitBeams) {
        Integer step = null;
        int alter = 0;
        if (!has(e, "rest")) {
            Element pitch = children(e, "pitch").get(0);
            int degree = "CDEFGAB".indexOf(text(pitch, "step"));
            step = 7 * number(pitch, "octave", 4) + degree;
            alter = number(pitch, "alter", 0);
        }
        int value = Durations.value(text(e, "type"));
        int stem = switch (text(e, "stem")) { case "up" -> 1; case "down" -> -1; default -> 0; };
        List<String> marks = new ArrayList<>();
        Fret fret = null;
        List<Endpoint> endpoints = new ArrayList<>();
        boolean slash = children(e, "grace").stream().anyMatch(g -> "yes".equals(g.getAttribute("slash")));
        for (Element notation : children(e, "notations"))
            for (Element group : children(notation, null)) {
                if (group.getTagName().equals("slur") || group.getTagName().equals("tied")) {
                    String type = group.getAttribute("type");
                    if (!type.equals("start") && !type.equals("stop")) continue;
                    String number = group.getAttribute("number");
                    int direction = switch (group.getAttribute("placement")) {
                        case "above" -> 1;
                        case "below" -> -1;
                        default -> 0;
                    };
                    endpoints.add(new Endpoint(group.getTagName().equals("slur") ? CurveKind.SLUR : CurveKind.TIE,
                            type.equals("start"), number.isEmpty() ? 1 : Integer.parseInt(number), direction));
                } else {
                    if (group.getTagName().equals("technical") && has(group, "string") && has(group, "fret"))
                        fret = new Fret(number(group, "string", 1), number(group, "fret", 0));
                    for (Element mark : children(group, null)) marks.add(mark.getTagName());
                }
            }
        List<String> beams = children(e, "beam").stream().map(Node::getTextContent).toList();
        BeamMode mode = explicitBeams && beams.isEmpty() ? BeamMode.SINGLE : BeamMode.AUTO;
        return new Event(onset, duration, text(e, "voice"), step, alter, text(e, "accidental"),
                value, children(e, "dot").size(), stem, has(e, "grace"), graceIndex,
                !"no".equals(e.getAttribute("print-object")), beams, marks,
                new Style(mode, slash, endpoints, fret));
    }
}

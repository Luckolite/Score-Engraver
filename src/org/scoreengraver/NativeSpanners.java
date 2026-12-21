package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Resolve native chord and note spanners while the staff cursor is available. */
final class NativeSpanners {
    private final DirectionLine.Defaults glissando;
    private final String glissandoType;
    private final String glissandoText;
    private final boolean glissandoShowText;
    private final TextStyle glissandoFont;
    private final Map<String, NativeInstructionLine.Style> instructionLines;
    private final NativeVibrato.Style vibrato;
    private final NativeTrill.Style trill;
    private final NativePedal.Style pedal;
    private final GuitarBend.NativeStyle bend;
    static final int CROSS_TRACK_TIE_SCOPE = Integer.MIN_VALUE;
    private final Links crossTies = new Links();

    NativeSpanners(Element styles) {
        instructionLines = NativeInstructionLine.read(styles);
        vibrato = NativeVibrato.Style.read(styles);
        trill = NativeTrill.Style.read(styles);
        pedal = NativePedal.Style.read(styles);
        bend = GuitarBend.NativeStyle.read(styles);
        glissando = new DirectionLine.Defaults("solid", 0, .15, 5, 5).read(styles, "glissando");
        var style = children(styles, "Style").stream().findFirst().orElse(null);
        glissandoType = style == null ? "0" : text(style, "glissandoType", "0");
        glissandoShowText = style == null || number(style, "glissandoShowText", 1) != 0;
        glissandoText = style == null ? "gliss." : text(style, "glissandoText", "gliss.");
        TextStyle font = TextStyle.standard(Mark.WORDS).withSize(1.6).withFlags(false, true).withFamilies(List.of("Edwin"));
        glissandoFont = style == null ? font : NativeText.font(style, "glissandoFont", font, false);
    }

    private SlideStyle slide(Element detail) {
        String label = number(detail, "glissandoShowText", glissandoShowText ? 1 : 0) == 0 ? "" : text(detail, "text", glissandoText);
        TextStyle caption = NativeText.font(detail, "", glissandoFont, false);
        if (text(detail, "subtype", glissandoType).equals("1"))
            return new SlideStyle(SlideLine.WAVY, label).withCaption(caption).positioned(SlidePlacement.nativeScore(detail));
        var line = glissando.line(detail, false);
        var pattern = line.stroke();
        SlideLine kind = pattern.solid() ? SlideLine.SOLID : pattern.ink() == 0 ? SlideLine.DOTTED : SlideLine.DASHED;
        return new SlideStyle(kind, label, SlideStyle.Shape.GLISSANDO, pattern, line.width(), caption, SlidePlacement.nativeScore(detail));
    }

    private record Point(int track, int bar, Time time, int grace, int note) {
        Point relative(Element link) throws SAXException {
            for (var location : children(link, "location")) {
                String fraction = text(location, "fractions");
                Time at = fraction.isEmpty() ? time : time.plus(MuseScore.fraction(fraction));
                // MuseScore numbers grace notes from zero. A missing index means the principal note.
                return new Point(track + 4 * number(location, "staves", 0) + number(location, "voices", 0),
                        bar + number(location, "measures", 0),
                        at, number(location, "grace", -1) + 1, note < 0 ? -1 : note + number(location, "notes", 0));
            }
            return null;
        }
    }

    private record Open(int id, Point start, Point end) {}
    private record Link(Point start, Point end) {}
    private final Links slurs = new Links();
    private final Links slides = new Links();
    private final Set<Integer> textHairpins = new HashSet<>();
    private final Map<String, Links> lines = new HashMap<>();
    Map<Element, List<Endpoint>> legacySlurs = Map.of();

    private static final class Links {
        private final Map<Link, Integer> crossTrack = new HashMap<>();
        private final Set<Link> completedDirections = new HashSet<>();
        private final Map<Integer, List<Open>> tracks = new HashMap<>();
        private int sequence;

        // Each voice is stored separately. Either end of a cross-track span
        // can arrive first, so use its directed pair of musical locations.
        private int link(Point start, Point end) {
            return crossTrack.computeIfAbsent(new Link(start, end), key -> ++sequence);
        }

        private int begin(Point start, Point end) {
            if (end != null && start.track != end.track) return link(start, end);
            var span = new Open(++sequence, start, end);
            tracks.computeIfAbsent(start.track, key -> new ArrayList<>()).add(span);
            return span.id;
        }

        private Integer finishDirection(Point end, Point start) {
            if (start == null) return finish(end, null);
            var pair = new Link(start, end);
            boolean unmatchedDuplicate = completedDirections.contains(pair)
                    && tracks.getOrDefault(end.track, List.of()).stream()
                            .noneMatch(open -> open.start.equals(start) && (open.end == null || end.equals(open.end)));
            if (unmatchedDuplicate) return null;
            completedDirections.add(pair);
            return finish(end, start);
        }

        private int finish(Point end, Point start) {
            if (start != null && start.track != end.track) return link(start, end);
            var open = tracks.get(end.track);
            if (open == null || open.isEmpty()) return ++sequence;
            // Prefer reciprocal links, then a single matching location. Older
            // exports without locations retain the usual innermost-first order.
            int best = -1, matches = -1;
            for (int i = open.size() - 1; i >= 0; i--) {
                var candidate = open.get(i);
                // A new start may precede an incoming stop on the same chord.
                if (candidate.start.equals(end)) continue;
                int score = (candidate.start.equals(start) ? 1 : 0) + (end.equals(candidate.end) ? 1 : 0);
                if (score > matches) {
                    best = i;
                    matches = score;
                    if (matches == 2) break;
                }
            }
            return best < 0 ? ++sequence : open.remove(best).id;
        }
    }

    boolean directionLine(Element item, int track, int bar, Time time, List<Direction> out,
                          Directions.NativeStyle defaults, TabStyle.Visibility visibility, boolean tablature) throws SAXException {
        String type = item.getAttribute("type");
        boolean hairpin = type.equalsIgnoreCase("HairPin");
        boolean ottava = type.equals("Ottava");
        if (hairpin) type = "HairPin";
        NativeInstructionLine.Style technique = instructionLines.get(type);
        Extension.Kind family = switch (type) {
            case "HairPin" -> Extension.Kind.DASHES;
            case "Pedal" -> Extension.Kind.PEDAL;
            case "Trill" -> Extension.Kind.NATIVE_TRILL;
            case "Vibrato" -> Extension.Kind.VIBRATO;
            default -> technique == null ? null : Extension.Kind.NATIVE_TEXT;
        };
        if (family == null && !ottava) return false;
        Links links = lines.computeIfAbsent(type, ignored -> new Links());
        var here = new Point(track, bar, time, 0, -1);
        for (var prev : children(item, "prev")) {
            Point start = here.relative(prev);
            Integer id = links.finishDirection(here, start);
            if (id == null) continue;
            if (hairpin) {
                boolean words = textHairpins.remove(id);
                if (!words) out.add(new Direction(time, Mark.STOP, Integer.toString(id), true));
                // When the incoming end is read before its source voice, either
                // form is possible. Only the matching opening will consume it.
                if (words || start != null && start.track > track)
                    ExtensionReader.closeNative(family, time, out, "hairpin:" + id);
            } else if (ottava) out.add(new Direction(time, Mark.OCTAVE_END, "stop", false)
                    .withOctaveSpan(new OctaveSpan(Integer.toString(id), "", 0, true)));
            else ExtensionReader.closeNative(family, time, out, technique == null ? Integer.toString(id) : type + ":" + id);
        }
        for (var line : children(item, type)) {
            var next = children(item, "next");
            int id = links.begin(here, next.isEmpty() ? null : here.relative(next.get(0)));
            boolean printed = number(item, "visible", 1) != 0 && number(line, "visible", 1) != 0;
            if (ottava) {
                Directions.nativeOctave(line, time, out, defaults, Integer.toString(id), printed);
                continue;
            }
            boolean nativeSpan = technique != null || family == Extension.Kind.VIBRATO || family == Extension.Kind.NATIVE_TRILL || family == Extension.Kind.PEDAL;
            if (!printed || hairpin && !visibility.shows(TabStyle.MarkFamily.HAIRPIN)
                    || technique != null && !technique.shows(visibility, tablature)) {
                if (nativeSpan) ExtensionReader.hideNative(family, time, out,
                        technique == null ? Integer.toString(id) : type + ":" + id);
                continue;
            }
            if (hairpin) {
                if (Directions.nativeHairpin(line, time, out, id, defaults.hairpins())) textHairpins.add(id);
            } else if (technique != null) technique.open(line, time, out, type + ":" + id);
            else if (family == Extension.Kind.VIBRATO) vibrato.open(line, time, out, Integer.toString(id));
            else if (family == Extension.Kind.NATIVE_TRILL) trill.open(line, time, out, Integer.toString(id));
            else if (family == Extension.Kind.PEDAL) pedal.open(line, time, out, Integer.toString(id));
        }
        return true;
    }

    List<Endpoint> read(Element chord, Element note, int noteIndex, int track, int bar, Time time, int grace, TabStyle.Visibility visibility)
            throws SAXException {
        var result = new ArrayList<Endpoint>();
        if (chord != null) {
            endpoints(chord, result, track, bar, time, grace, -1);
            if (!legacySlurs.isEmpty()) result.addAll(legacySlurs.getOrDefault(chord, List.of()));
        }
        endpoints(note, result, track, bar, time, grace, noteIndex);
        if (!visibility.shows(TabStyle.MarkFamily.SLUR))
            result.replaceAll(mark -> mark.start() && mark.kind() == CurveKind.SLUR && mark.appearance().visible()
                    ? new Endpoint(mark.kind(), true, mark.number(), mark.direction(), mark.slide(), mark.technique(),
                            mark.bend(), mark.stroke(), mark.slurScope(), mark.slurPlacement(),
                            new CurveAppearance(false, mark.appearance().argb()))
                    : mark);
        return result;
    }

    private void endpoints(Element parent, List<Endpoint> result, int track, int bar, Time time, int grace,
                           int noteIndex)
            throws SAXException {
        if (parent.getTagName().equals("Note")) {
            for (Element ring : children(parent, "LaissezVib"))
                if (!text(ring, "visible").equals("0"))
                    result.add(new Endpoint(CurveKind.LET_RING, true, 1, MuseScore.direction(text(ring, "up")),
                            SlideStyle.PLAIN, "", null, StrokePattern.nativeLine(ring), 0, SlurPlacement.NONE, CurveAppearance.nativeItem(ring)));
            for (Element tie : children(parent, "Tie"))
                result.add(new Endpoint(CurveKind.TIE, true, legacyId(tie), MuseScore.direction(text(tie, "up")), SlideStyle.PLAIN,
                        "", null, StrokePattern.nativeLine(tie), 0, SlurPlacement.nativeScore(tie, true), CurveAppearance.nativeItem(tie)));
            for (Element stop : children(parent, "endSpanner"))
                result.add(new Endpoint(CurveKind.TIE, false, legacyId(stop), 0));
        }
        for (Element span : children(parent, "Spanner")) {
            String name = span.getAttribute("type");
            if (name.equals("GuitarBend")) {
                GuitarBend.read(parent, span, result, bend);
                continue;
            }
            CurveKind type = switch (name) {
                case "Slur" -> CurveKind.SLUR;
                case "Tie" -> CurveKind.TIE;
                case "Glissando" -> CurveKind.SLIDE;
                default -> null;
            };
            if (type == null) continue;
            int direction = 0;
            SlideStyle slide = SlideStyle.PLAIN;
            StrokePattern stroke = StrokePattern.SOLID;
            SlurPlacement placement = SlurPlacement.NONE;
            CurveAppearance appearance = type == CurveKind.SLUR || type == CurveKind.TIE || type.connectsHeads()
                    ? CurveAppearance.nativeItem(span) : CurveAppearance.DEFAULT;
            for (Element detail : children(span, name)) {
                if (type == CurveKind.SLIDE) slide = slide(detail);
                else stroke = StrokePattern.nativeLine(detail);
                if (type == CurveKind.SLUR || type == CurveKind.TIE) placement = SlurPlacement.nativeScore(detail, false);
                if (type == CurveKind.SLUR || type == CurveKind.TIE || type.connectsHeads())
                    appearance = CurveAppearance.nativeItem(detail, appearance);
                direction = MuseScore.direction(text(detail, "up"));
            }
            if (type == CurveKind.TIE) {
                Point here = new Point(track, bar, time, grace, noteIndex);
                for (var prev : children(span, "prev")) {
                    Point start = here.relative(prev);
                    boolean cross = start != null && start.track != here.track;
                    int id = cross ? crossTies.finish(here, start) : 1;
                    result.add(new Endpoint(type, false, id, 0, slide, "", null, stroke,
                            cross ? CROSS_TRACK_TIE_SCOPE : -track - 1, SlurPlacement.NONE, appearance));
                }
                for (var next : children(span, "next")) {
                    Point end = here.relative(next);
                    boolean cross = end != null && end.track != here.track;
                    int id = cross ? crossTies.begin(here, end) : 1;
                    result.add(new Endpoint(type, true, id, direction, slide, "", null, stroke,
                            cross ? CROSS_TRACK_TIE_SCOPE : -track - 1, placement, appearance));
                }
                continue;
            }
            // A native slide can connect individual heads of two chords. Its
            // location carries a signed note-index offset within the target chord.
            Links links = type == CurveKind.SLUR ? slurs : type == CurveKind.SLIDE ? slides : null;
            Point here = links == null ? null : new Point(track, bar, time, grace, links == slides ? noteIndex : -1);
            for (var prev : children(span, "prev")) {
                int id = links != null ? links.finish(here, here.relative(prev)) : 1;
                result.add(new Endpoint(type, false, id, 0));
            }
            for (var next : children(span, "next")) {
                int id = links != null ? links.begin(here, here.relative(next)) : 1;
                result.add(new Endpoint(type, true, id, direction, slide, "", null, stroke, 0, placement, appearance));
            }
        }
    }

    private static int legacyId(Element item) {
        String id = item.getAttribute("id");
        return id.isEmpty() ? 1 : Integer.parseInt(id);
    }
}

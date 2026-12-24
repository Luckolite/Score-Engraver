package org.scoreengraver;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.scoreengraver.Xml.*;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;

/** Partwise and timewise MusicXML. Each part shares one time cursor across voices and staves. */
public final class MusicXml {
    private MusicXml() {}

    public static Score read(InputStream input) throws Exception {
        return read(Xml.parse(input));
    }

    static Score read(Element root) throws SAXException { return read(root, RasterSources.NONE); }

    static Score read(Element root, RasterSources.Resolver images) throws SAXException {
        if (root.getTagName().equals("score-timewise")) root = Timewise.partwise(root);
        else if (!root.getTagName().equals("score-partwise")) throw new SAXException("Expected MusicXML score");
        var beamSupport = children(root, "identification").stream()
                .flatMap(i -> children(i, "encoding").stream())
                .flatMap(e -> children(e, "supports").stream())
                .filter(s -> "beam".equals(s.getAttribute("element")))
                .map(s -> "yes".equals(s.getAttribute("type"))).findFirst();
        var layout = new SystemLayout.Reader(root);
        var keySpacing = KeySignature.Spacing.musicXml(layout.lines());
        var lyricFonts = new LyricFonts.MusicXml(root);
        var appearance = NoteSize.Appearance.read(root);
        var drumKits = DrumMap.musicXmlKits(root);
        StaffGroups groups = new StaffGroups();
        FormReader form = new FormReader(EndingStyle.Defaults.musicXml(root));
        List<List<Bar>> result = new ArrayList<>();
        var forwardExtents = new HashMap<Integer, Time>();
        List<Integer> partCounts = new ArrayList<>();
        for (Element part : children(root, "part")) {
            var drumKit = drumKits.getOrDefault(part.getAttribute("id"), Set.of());
            Set<String> written = beamSupport.isPresent() ? Set.of() : writtenBeams(part);
            List<Staff> group = new ArrayList<>();
            group.add(new Staff());
            var placement = new PartPlacement();
            var octaves = new OctavePlacement();
            var slurs = new MusicXmlSlurs(part);
            var wedges = MusicXmlSpanNumbers.disambiguate(part, "wedge", Set.of("crescendo", "diminuendo"));
            var partTuplets = new Tuplets.Part();
            Divisions divisions = Divisions.DEFAULT;
            var measures = children(part, "measure");
            for (Element measure : measures) {
                var links = new BeamLinks();
                FiguredBass figures = null;
                Time cursor = Time.ZERO, onset = cursor, forwardEnd = cursor;
                int graceIndex = 0;
                Break before = Break.AUTO;
                for (Element e : children(measure, null)) {
                    switch (e.getTagName()) {
                        case "print" -> {
                            layout.read(e, group.get(0).bars.size(), result.size(), placement);
                            if ("yes".equals(e.getAttribute("new-page"))) before = Break.PAGE;
                            else if ("yes".equals(e.getAttribute("new-system"))) before = before.combine(Break.SYSTEM);
                            else if ("no".equals(e.getAttribute("new-system"))) before = before.combine(Break.KEEP);
                        }
                        case "attributes" -> {
                            divisions = divisions.update(e);
                            int count = number(e, "staves", group.size());
                            if (count < 1 || count > 128) throw new SAXException("Invalid staff count");
                            while (group.size() < count) group.add(new Staff());
                            layout.staffDetails(e, group.get(0).bars.size(), result.size(), group.size(), cursor);
                            for (int i = 0; i < group.size(); i++) group.get(i).attributes(e, i + 1, cursor, appearance, keySpacing);
                        }
                        case "backup", "forward" -> {
                            int sign = e.getTagName().equals("backup") ? -1 : 1;
                            cursor = cursor.plus(divisions.duration(e, sign));
                            if (cursor.numerator() < 0) throw new SAXException("Backup before measure");
                            if (sign > 0 && cursor.compareTo(forwardEnd) > 0) forwardEnd = cursor;
                            graceIndex = 0;
                        }
                        case "barline" -> {
                            if ("middle".equals(e.getAttribute("location"))) {
                                var rule = FormReader.rule(text(e, "bar-style"));
                                boolean forward = children(e, "repeat").stream().anyMatch(r -> "forward".equals(r.getAttribute("direction")));
                                boolean backward = children(e, "repeat").stream().anyMatch(r -> "backward".equals(r.getAttribute("direction")));
                                if (rule != null || forward || backward)
                                    for (int staff = 0; staff < group.size(); staff++)
                                        form.inline(group.get(0).bars.size(), new Form.InlineRule(result.size() + staff, cursor,
                                                rule == null ? Form.Rule.NONE : rule, forward, backward));
                            }
                            Mark mark = switch (e.getAttribute("location")) {
                                case "left" -> Mark.LEFT_FERMATA;
                                case "middle" -> Mark.FERMATA;
                                default -> Mark.RIGHT_FERMATA;
                            };
                            for (Element item : children(e, null)) {
                                if ("no".equals(item.getAttribute("print-object"))) continue;
                                switch (item.getTagName()) {
                                    case "segno", "coda" -> group.get(0).directions.add(
                                            Navigation.musicXml(item, cursor, false, mark == Mark.RIGHT_FERMATA));
                                    case "fermata" -> {
                                        Direction hold = Fermata.musicXml(item, cursor, mark);
                                        group.get(hold.below() ? group.size() - 1 : 0).directions.add(hold);
                                    }
                                }
                            }
                        }
                        case "figured-bass" -> {
                            if (figures == null) figures = new FiguredBass();
                            figures.add(e, divisions);
                        }
                        case "harmony", "direction" -> {
                            var directions = group.get(number(e, "staff", 1) - 1).directions;
                            int firstDirection = directions.size();
                            if (e.getTagName().equals("harmony")) Harmony.musicXml(e, cursor, divisions, directions);
                            else Directions.musicXml(e, cursor, divisions, directions, images, wedges);
                            SystemDirections.read(e, directions, firstDirection);
                        }
                        case "note" -> {
                            boolean grace = has(e, "grace"), chord = has(e, "chord");
                            Time duration = grace ? Time.ZERO : divisions.duration(e, 1);
                            if (!chord) {
                                onset = cursor;
                                cursor = cursor.plus(duration);
                                graceIndex = grace ? graceIndex + 1 : 0;
                            }
                            String voice = text(e, "voice");
                            boolean explicit = beamSupport.orElse(false) || !grace && written.contains(voice);
                            Event event = note(e, onset, duration, graceIndex, voice, explicit, result.size(), slurs, divisions.value(),
                                    measure == measures.get(measures.size() - 1), lyricFonts, appearance, drumKit);
                            int target = placement.staff(e, event, group.size());
                            Staff staff = group.get(target);
                            if (figures != null && !chord && !grace) {
                                figures.place(onset, duration, staff.directions);
                                figures = null;
                            }
                            // Attributes in later voice blocks can precede this event in musical time.
                            // Resolve line-dependent display coordinates after the whole measure is read.
                            if (event.style().unpitched() && has(children(e, "unpitched").get(0), "display-step"))
                                staff.explicitUnpitched.set(staff.events.size());
                            if (staff.slashes && event.step() != null) {
                                staff.slashNotes.set(staff.events.size());
                                int lines = staff.lineProfileAt(onset).lines();
                                event = event.asSlash(staff.slashStems, lines == 0 ? 4 : lines - 1, chord);
                            }
                            staff.events.add(event);
                            if (group.size() > 1) links.accept(result.size() + target, staff.events, chord);
                            if (event.visible()) Directions.note(e, event, staff.directions, staff.events.size() - 1);
                            partTuplets.accept(staff.tuplets, result.size() + target, e, event);
                        }
                    }
                }
                if (!forwardEnd.equals(Time.ZERO))
                    forwardExtents.merge(group.get(0).bars.size(), forwardEnd, (a, b) -> a.compareTo(b) >= 0 ? a : b);
                boolean shifted = false;
                for (Staff staff : group) shifted |= staff.prepareOctaves();
                for (Staff staff : group) {
                    if (shifted) staff.applyOctaves(group, placement, octaves);
                    staff.finish(before);
                }
            }
            if (group.size() > 1) octaves.apply(group.stream().map(s -> s.bars).collect(JavaCompat.immutableList()));
            layout.finishPart(result.size(), group.size());
            form.musicXml(part, result.size(), group.size());
            groups.part(part, result.size(), group.size());
            partCounts.add(group.size());
            for (int index = 0; index < group.size(); index++) {
                Staff staff = group.get(index);
                staff.tuplets.finishPart(staff.bars);
                MeasureRepeats.musicXml(measures, staff.bars, index + 1);
                result.add(staff.bars);
            }
        }
        var grouping = groups.finish(root);
        var paper = Paper.musicXml(root);
        var numbering = Numbering.musicXml(root, images, partCounts);
        var visibility = layout.musicXmlVisibility(result);
        return new Score(result, grouping.symbols(), grouping.joins(), paper,
                form.finish(result.isEmpty() ? 0 : result.get(0).size(), layout.strokes()), Credits.musicXml(root, paper, numbering.pageNumbers().blankBefore(0) > 0), numbering,
                groups.names(root), visibility, DEFAULT_SPACING_RATIO, DEFAULT_LAST_SYSTEM_FILL,
                layout.finish(), grouping.mensurstriche(), HorizontalStyle.musicXml(root), forwardExtents);
    }

    private static final class Staff {
        private StaffLineProfile inheritedLines = new StaffLineProfile(0, StaffRules.DEFAULT);
        private final java.util.TreeMap<Time, StaffLineProfile> lineProfiles = new java.util.TreeMap<>();
        private boolean inheritedProfileOverride, openingLineDetailOnly;
        private final java.util.BitSet explicitUnpitched = new java.util.BitSet(), slashNotes = new java.util.BitSet();

        StaffLineProfile lineProfileAt(Time time) {
            var entry = lineProfiles.floorEntry(time);
            return entry == null ? inheritedLines : entry.getValue();
        }
        boolean slashes, slashStems;
        final Tuplets tuplets = new Tuplets();
        final SignatureTrack track = new SignatureTrack();
        final List<Bar> bars = new ArrayList<>();
        final List<Direction> directions = new ArrayList<>();
        final SystemDirections.SpanScopes spanScopes = new SystemDirections.SpanScopes();
        final List<Event> events = new ArrayList<>();

        void attributes(Element attributes, int index, Time time, NoteSize.Appearance appearance, KeySignature.Spacing keySpacing) {
            for (Element item : children(attributes, null)) {
                String staff = item.getAttribute("number");
                if (!staff.isEmpty() && Integer.parseInt(staff) != index) continue;
                switch (item.getTagName()) {
                    case "measure-style" -> {
                        for (Element mark : children(item, "slash")) {
                            slashes = "start".equals(mark.getAttribute("type"));
                            slashStems = "yes".equals(mark.getAttribute("use-stems"));
                        }
                    }
                    case "staff-details" -> {
                        boolean count = has(item, "staff-lines"), details = has(item, "line-detail");
                        if (!count && !details) continue;
                        StaffLineProfile current = lineProfileAt(time);
                        int lines = number(item, "staff-lines", current.lines());
                        int ruleCount = !count && !current.rules().invisible() ? current.resolved(track.tablatureAt(time)).lines() : lines;
                        StaffRules rules = StaffRules.musicXml(item, ruleCount);
                        lineProfiles.put(time, new StaffLineProfile(lines, rules));
                        if (time.equals(Time.ZERO)) openingLineDetailOnly = details && !count;
                    }
                    case "key" -> track.key(time, KeySignature.musicXml(item, keySpacing));
                    case "time" -> track.meter(time, MeterReader.musicXml(item, track.openingMeter()));
                    case "clef" -> {
                        // Unlike a key or time signature, an unnumbered clef belongs to staff one.
                        if (staff.isEmpty() && index != 1) continue;
                        String sign = text(item, "sign");
                        int defaultLine = switch (sign) {
                            case "F" -> 4;
                            case "C" -> 3;
                            case "TAB" -> 5;
                            default -> 2;
                        };
                        if ("yes".equals(item.getAttribute("additional"))) {
                            if (!"no".equals(item.getAttribute("print-object")) && !"none".equals(sign)) {
                                Clef cue = Clef.of(sign, defaultLine, number(item, "clef-octave-change", 0));
                                track.additional(time, AdditionalClef.musicXml(item, cue, appearance));
                            }
                            continue;
                        }
                        Clef clef = Clef.of(sign, number(item, "line", defaultLine),
                                number(item, "clef-octave-change", 0));
                        String print = item.getAttribute("print-object");
                        if ("no".equals(print)) clef = clef.hide();
                        else if (sign.equals("TAB") && print.isEmpty()) clef = clef.firstOnly();
                        track.clef(time, clef);
                        track.afterBarline(time, "yes".equals(item.getAttribute("after-barline")));
                    }
                }
            }
        }

        final OctaveTrack shifts = new OctaveTrack();

        boolean prepareOctaves() {
            return shifts.prepare(directions);
        }

        void applyOctaves(List<Staff> group, PartPlacement placement, OctavePlacement octaves) {
            // Use an explicit local shift first, then the voice's source staff.
            events.replaceAll(e -> {
                if (e.step() == null || e.style().unpitched()) return e;
                Integer shift = shifts.shift(e.onset(), e.voice());
                int origin = placement.origin(e.voice());
                if (shift == null && origin >= 0) {
                    shift = group.get(origin).shifts.shift(e.onset(), e.voice());
                    if (shift != null && shift != 0) octaves.moved(bars.size(), e.voice(), origin);
                }
                return shift == null || shift == 0 ? e : e.spelled(e.step() + 7 * shift, e.accidental());
            });
        }

        void finish(Break before) {
            for (int i = explicitUnpitched.nextSetBit(0); i >= 0; i = explicitUnpitched.nextSetBit(i + 1)) {
                Event event = events.get(i);
                int count = lineProfileAt(event.onset()).lines();
                if (count != 0 && count != 5) events.set(i, event.spelled(event.step() + 5 - count, ""));
            }
            for (int i = slashNotes.nextSetBit(0); i >= 0; i = slashNotes.nextSetBit(i + 1)) {
                Event event = events.get(i);
                int count = lineProfileAt(event.onset()).lines();
                events.set(i, event.withFixedLine(count == 0 ? 4 : count - 1));
            }
            explicitUnpitched.clear();
            slashNotes.clear();
            spanScopes.inherit(directions);
            StaffLineProfile initial = lineProfileAt(Time.ZERO);
            boolean timed = lineProfiles.higherKey(Time.ZERO) != null;
            boolean inherited = inheritedProfileOverride && !lineProfiles.containsKey(Time.ZERO);
            boolean override = timed || inherited || openingLineDetailOnly;
            var profiles = new java.util.TreeMap<Time, StaffLineProfile>();
            if (override) {
                profiles.put(Time.ZERO, initial);
                profiles.putAll(lineProfiles);
            }
            bars.add(track.finish(before, initial.lines(), events, directions, tuplets.finish(events), 1, profiles));
            if (!lineProfiles.isEmpty()) inheritedLines = lineProfiles.lastEntry().getValue();
            inheritedProfileOverride = override;
            openingLineDetailOnly = false;
            lineProfiles.clear();
            directions.clear();
            events.clear();
        }
    }

    // Some exports omit encoding/supports but still spell out beams. A complete
    // primary group distinguishes a written voice from an isolated beam hook.
    private static Set<String> writtenBeams(Element part) {
        var voices = new HashSet<String>();
        var open = new HashSet<String>();
        var beams = part.getElementsByTagName("beam");
        for (int i = 0; i < beams.getLength(); i++) {
            Element beam = (Element) beams.item(i);
            String level = beam.getAttribute("number");
            if (!level.isEmpty() && !level.equals("1")) continue;
            if (!(beam.getParentNode() instanceof Element note) || !note.getTagName().equals("note")
                    || has(note, "grace")) continue;
            String voice = text(note, "voice");
            if (voices.contains(voice)) continue;
            switch (beam.getTextContent().strip()) {
                case "begin" -> open.add(voice);
                case "end" -> { if (open.remove(voice)) voices.add(voice); }
            }
        }
        return voices;
    }

    private static boolean endpoint(Element item, List<Endpoint> endpoints, int part, String voice, MusicXmlSlurs slurs,
                                    double divisions, boolean release) {
        if (item.getTagName().equals("slur")) {
            slurs.read(item, voice, part, divisions, endpoints);
            return true;
        }
        CurveKind kind = switch (item.getTagName()) {
            case "tied" -> release || item.getAttribute("type").equals("let-ring") ? CurveKind.LET_RING : CurveKind.TIE;
            case "slide" -> CurveKind.SLIDE;
            case "glissando" -> CurveKind.GLISSANDO;
            case "hammer-on" -> CurveKind.HAMMER_ON;
            case "pull-off" -> CurveKind.PULL_OFF;
            default -> null;
        };
        if (kind == null) return false;
        boolean start = kind == CurveKind.LET_RING || item.getAttribute("type").equals("start");
        if (!start && !item.getAttribute("type").equals("stop")) return true;
        if ("no".equals(item.getAttribute("print-object")) && kind != CurveKind.TIE && kind != CurveKind.LET_RING) return true;
        String number = item.getAttribute("number");
        int direction = MusicXmlSlurs.direction(item);
        SlideStyle slide = SlideStyle.PLAIN;
        String technique = "";
        if (start && kind.connectsHeads()) {
            SlideLine line = switch (item.getAttribute("line-type")) {
                case "wavy" -> SlideLine.WAVY;
                case "dashed" -> SlideLine.DASHED;
                case "dotted" -> SlideLine.DOTTED;
                case "solid" -> SlideLine.SOLID;
                default -> kind == CurveKind.GLISSANDO ? SlideLine.WAVY : SlideLine.SOLID;
            };
            String label = item.getTextContent().strip();
            TextStyle font = TextMetrics.musicXmlStyle(item, 1.6);
            if (!item.hasAttribute("font-style")) font = font.withFlags(font.bold(), true);
            if (font.families().isEmpty()) font = font.withFamilies(List.of("Edwin"));
            slide = (line == SlideLine.DASHED
                    ? new SlideStyle(line, label, SlideStyle.Shape.GLISSANDO, StrokePattern.textLine(item))
                    : new SlideStyle(line, label)).withCaption(font);
        } else if (start && kind.legato()) {
            technique = item.getTextContent().strip();
            if (technique.isEmpty()) technique = kind == CurveKind.HAMMER_ON ? "H" : "P";
        }
        endpoints.add(new Endpoint(kind, start, number.isBlank() ? 1 : Integer.parseInt(number),
                direction, slide, technique, null, start && (kind == CurveKind.TIE || kind == CurveKind.LET_RING)
                        ? StrokePattern.musicXml(item) : StrokePattern.SOLID, kind == CurveKind.TIE ? part + 1 : kind.connectsHeads() ? part : 0,
                kind == CurveKind.TIE ? SlurPlacement.musicXml(item, divisions) : SlurPlacement.NONE,
                kind == CurveKind.TIE || kind == CurveKind.LET_RING || kind.connectsHeads() ? CurveAppearance.musicXml(item, CurveAppearance.DEFAULT)
                        : CurveAppearance.DEFAULT));
        return true;
    }

    private static Integer displayStep(Element display) {
        String name = text(display, "display-step");
        int degree = name.length() == 1 ? "CDEFGAB".indexOf(name) : -1;
        return degree < 0 ? null : 7 * number(display, "display-octave", 4) + degree;
    }

    // Some exports leave a written tie open at the end of an excerpt.
    // Only the last attack can release this way. Preserve repeat ties
    // and do not turn a playback-only <tie> into printed notation.
    private static boolean finalRelease(Element note, String voice) {
        for (Node n = note.getNextSibling(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element e)) continue;
            if (e.getTagName().equals("backup")) return false;
            if (e.getTagName().equals("note")) {
                if (!has(e, "chord") && text(e, "voice").equals(voice)) return false;
                if (sameWrittenPitch(note, e))
                    for (Element notation : printedNotations(e))
                        for (Element tied : children(notation, "tied"))
                            if (tied.getAttribute("type").equals("stop")) return false;
            }
            if (e.getTagName().equals("barline") && (has(e, "repeat") || has(e, "ending"))) return false;
            if (e.getTagName().equals("direction") && has(e, "sound")) return false;
        }
        for (Element tie : children(note, "tie"))
            if (tie.hasAttribute("time-only")) return false;
        return true;
    }

    private static boolean sameWrittenPitch(Element first, Element second) {
        var a = children(first, "pitch");
        var b = children(second, "pitch");
        if (a.isEmpty() || b.isEmpty()) return false;
        Element from = a.get(0), to = b.get(0);
        return text(from, "step").equals(text(to, "step"))
                && number(from, "octave", 4) == number(to, "octave", 4)
                && decimal(from, "alter", 0) == decimal(to, "alter", 0);
    }
    private static Event note(Element e, Time onset, Time duration, int graceIndex, String voice,
                              boolean explicitBeams, int part, MusicXmlSlurs slurs, double divisions, boolean finalBar,
                              LyricFonts.MusicXml lyricFonts, NoteSize.Appearance appearance, Set<String> drumKit) {
        Integer step = null, drumDisplay = null;
        double alter = 0;
        boolean unpitched = has(e, "unpitched");
        if (unpitched) {
            drumDisplay = displayStep(children(e, "unpitched").get(0));
            step = drumDisplay == null ? DrumMap.CENTER : drumDisplay;
        } else if (!has(e, "rest")) {
            Element pitch = children(e, "pitch").get(0);
            int degree = "CDEFGAB".indexOf(text(pitch, "step"));
            step = 7 * number(pitch, "octave", 4) + degree;
            alter = decimal(pitch, "alter", 0);
        }
        String typeName = text(e, "type");
        int value = Durations.value(typeName);
        HeadType writtenType = HeadType.duration(typeName);
        var dotElements = children(e, "dot");
        int dots = dotElements.size();
        DotSide dotSide = dots == 0 ? DotSide.AUTO : switch (dotElements.get(0).getAttribute("placement")) {
            case "above" -> DotSide.ABOVE;
            case "below" -> DotSide.BELOW;
            default -> DotSide.AUTO;
        };
        Placement placement = NoteOffsets.musicXml(e, dotSide, appearance.placement());
        if (step == null) {
            Integer position = displayStep(children(e, "rest").get(0));
            if (position != null) placement = placement.withRestStep(position);
        }
        if (typeName.isEmpty() && !has(e, "grace")
                && children(e, "rest").stream().noneMatch(r -> "yes".equals(r.getAttribute("measure")))) {
            Time written = duration;
            for (Element ratio : children(e, "time-modification")) {
                int actual = number(ratio, "actual-notes", 1);
                int normal = number(ratio, "normal-notes", 1);
                if (actual > 0 && normal > 0)
                    written = duration.scaled(actual, normal);
            }
            Durations.Written inferred = Durations.infer(written);
            if (inferred != null) {
                value = inferred.value();
                writtenType = inferred.headType();
                if (dots == 0) dots = inferred.dots();
            }
        }
        String stemType = text(e, "stem");
        if ("none".equals(stemType)) placement = placement.withRhythm(true, null);
        if ("double".equals(stemType)) placement = placement.withDoubleStem(true);
        placement = placement.withPrint(NotePrint.of(e.getAttribute("print-dot")), NotePrint.of(e.getAttribute("print-leger")))
                .withHiddenSpacing(!"no".equals(e.getAttribute("print-spacing")));
        int stem = switch (stemType) { case "up" -> 1; case "down" -> -1; default -> 0; };
        Roll roll = null;
        Tremolo tremolo = null;
        List<String> marks = new ArrayList<>();
        Fret fret = null;
        Bend bend = null;
        List<Endpoint> endpoints = new ArrayList<>();
        boolean slash = children(e, "grace").stream().anyMatch(g -> "yes".equals(g.getAttribute("slash")));
        for (Element notation : printedNotations(e))
            for (Element group : children(notation, null)) {
                if (group.getTagName().equals("arpeggiate") || group.getTagName().equals("non-arpeggiate")) {
                    if ("no".equals(group.getAttribute("print-object"))) continue;
                    String number = group.getAttribute("number");
                    RollStyle shape = group.getTagName().equals("non-arpeggiate") ? RollStyle.BRACKET
                            : switch (group.getAttribute("direction")) {
                                case "up" -> RollStyle.UP;
                                case "down" -> RollStyle.DOWN;
                                default -> RollStyle.NORMAL;
                            };
                    roll = new Roll(part, number.isEmpty() ? 1 : Integer.parseInt(number), 0, shape, 0, 0,
                            NoteColors.color(group, NoteColors.BLACK), LabelPlacement.musicXml(group));
                    continue;
                }
                boolean release = finalBar && group.getTagName().equals("tied")
                        && group.getAttribute("type").equals("start") && graceIndex == 0 && finalRelease(e, voice);
                if (endpoint(group, endpoints, part, voice, slurs, divisions, release)) continue;
                if (group.getTagName().equals("technical")) {
                    if (has(group, "string") && has(group, "fret"))
                        fret = new Fret(number(group, "string", 1), number(group, "fret", 0));
                    if (has(group, "bend")) bend = Bend.musicXml(group);
                    for (var technique : children(group, null)) {
                        endpoint(technique, endpoints, part, voice, slurs, divisions, false);
                        String symbol = technique.getAttribute("smufl");
                        if ("no".equals(technique.getAttribute("print-object"))) continue;
                        if (StemAttachment.recognized(symbol)) marks.add(MarkAppearance.musicXml(StemAttachment.mark(symbol), technique));
                        else if (Articulations.beside(symbol) != null)
                            marks.add(MarkAppearance.musicXml(Articulations.placed(symbol, technique.getAttribute("placement")), technique));
                    }
                    continue;
                }
                if (group.getTagName().equals("other-notation")) {
                    if (group.getAttribute("type").equals("single") && !"no".equals(group.getAttribute("print-object"))) {
                        String name = Articulations.explicit(group.getAttribute("smufl"), group.getAttribute("placement"));
                        if (name != null) marks.add(MarkAppearance.musicXml(name, group));
                    }
                    continue;
                }
                if (group.getTagName().equals("accidental-mark")) {
                    if (!"no".equals(group.getAttribute("print-object")))
                        marks.add(OrnamentSigns.standalone(group));
                    continue;
                }
                for (Element mark : children(group, null)) {
                    if ("no".equals(mark.getAttribute("print-object"))) continue;
                    if (mark.getTagName().equals("tremolo")) {
                        tremolo = Tremolo.musicXml(mark);
                        continue;
                    }
                    String side = mark.getAttribute("placement");
                    String name = mark.getTagName();
                    if (name.equals("breath-mark") || name.equals("caesura") || name.equals("accidental-mark")
                            || name.equals("trill-mark") || name.equals("wavy-line")) continue;
                    if (name.equals("detached-legato")) {
                        marks.add(MarkAppearance.musicXml(Articulations.placed("staccato", side), mark));
                        name = "tenuto";
                    } else if (name.equals("other-ornament") || name.equals("other-articulation")) {
                        name = Articulations.explicit(mark.getAttribute("smufl"), side);
                        if (name == null) continue;
                        side = "";
                    } else name = Articulations.musicXml(mark);
                    if (!name.startsWith("jazz/")) name = MarkAppearance.musicXml(name, mark);
                    else name = MarkAppearance.write(name, NoteColors.color(mark, NoteColors.BLACK), 1, LabelPlacement.musicXml(mark));
                    if (group.getTagName().equals("ornaments")) name = OrnamentSigns.following(mark).attach(name);
                    marks.add(Articulations.placed(name, side));
                }
            }
        var beamTags = children(e, "beam");
        List<String> beams = beamTags.stream().map(Node::getTextContent).collect(JavaCompat.immutableList());
        BeamMode mode = explicitBeams && beams.isEmpty() ? BeamMode.SINGLE : BeamMode.AUTO;
        Notehead head = Notehead.fromNote(e);
        HeadType headType = HeadType.musicXml(e, value, writtenType);
        NoteColors colors = NoteColors.musicXml(e);
        HeadLabel headLabel = HeadLabel.musicXml(e, head, headType.value(value), colors.head());
        return new Event(onset, duration, voice, step, alter, Accidental.musicXml(e, appearance),
                value, dots, stem, has(e, "grace"), graceIndex,
                !"no".equals(e.getAttribute("print-object")), beams, marks,
                new Style(mode, slash, endpoints, fret, Lyric.musicXml(e, lyricFonts), roll, null,
                        head, unpitched, placement, tremolo, bend, appearance.size(e), HeadParentheses.musicXml(e),
                        BeamShape.musicXml(beamTags, appearance.beam()).withDrumStem(unpitched
                                ? DrumMap.musicXmlBeamStem(drumKit, e, drumDisplay) : 0), colors, headType, writtenType, headLabel, GraceOrder.musicXmlAfter(e)));
    }
}

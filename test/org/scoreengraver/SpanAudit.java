package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** Compare imported spans with printed fragments, allowing for different system breaks. */
public final class SpanAudit {
    private enum Kind { BEND, SLUR, TIE, LET_RING, SLIDE, HAIRPIN, OCTAVE, PEDAL, TEXT, TRILL, FIGURE, VIBRATO }
    private record Key(Kind kind, String voice, String number, Integer pitch) {}
    private record Inflection(String voice, Time onset, int grace, String mark) {}
    private record Start(int system, int bar, int event, boolean visible) {}

    private final Map<Kind, Integer> totals = new EnumMap<>(Kind.class);
    private int dangling, timedOmissions;

    public static void main(String[] args) throws Exception {
        var reflow = List.of(args).contains("--reflow") ? Reflow.ALL : Reflow.SOURCE;
        var audit = new SpanAudit();
        int inputs = 0;
        for (String path : Files.readAllLines(Path.of(args[0]))) {
            if (path.isBlank()) continue;
            audit.check(reflow.apply(ScoreFiles.read(Path.of(path)), false), ++inputs);
        }
        System.out.printf("%d scores, fragments %s, %d unclosed final-bar ties%n",
                inputs, audit.totals, audit.dangling);
        if (audit.timedOmissions > 0) System.out.printf("%d authored fragments omitted by timed staff visibility%n", audit.timedOmissions);
    }

    static int timedOmissions(Score score) {
        var audit = new SpanAudit();
        audit.check(score, 1);
        return audit.timedOmissions;
    }

    private void check(Score score, int input) {
        var layout = Layout.prepare(score, score.paper());
        var nativePedalBreakEnds = NativePedal.linkedDownbeatEnds(score);
        var systems = layout.boxes();
        var expected = systems.stream().map(s -> new EnumMap<Kind, Integer>(Kind.class)).toList();
        var bridges = new CrossSlurs(score);
        for (int row = 0; row < systems.size(); row++) {
            var system = systems.get(row);
            int count = bridges.fragments(system.first(), system.end());
            if (count > 0) expected.get(row).put(Kind.SLUR, count);
            int slides = bridges.fragments(system.first(), system.end(), true);
            if (slides > 0) expected.get(row).put(Kind.SLIDE, slides);
            int ties = bridges.tieFragments(system.first(), system.end());
            if (ties > 0) expected.get(row).put(Kind.TIE, ties);
        }
        for (var staff : score.staves()) {
            var open = new HashMap<Key, ArrayDeque<Start>>();
            var octaveKeys = new HashMap<OctaveSpan.Key, Key>();
            var signs = new java.util.HashSet<String>();
            for (int row = 0; row < systems.size(); row++) {
                var system = systems.get(row);
                for (int i = system.first(); i < system.end(); i++) {
                    Bar bar = staff.get(i);
                    var inflections = new java.util.HashSet<Inflection>();
                    // A jazz line is a one-note slide, sometimes repeated on every chord tone.
                    for (Event event : bar.events()) {
                        if (!event.visible()) continue;
                        for (String mark : event.marks())
                            if (ChordLine.read(mark) != null)
                                inflections.add(new Inflection(event.voice(), event.onset(), event.graceIndex(), mark));
                    }
                    if (!inflections.isEmpty()) expected.get(row).merge(Kind.SLIDE, inflections.size(), Integer::sum);
                    for (int index : Curves.endpointOrder(bar.events())) {
                        Event event = bar.events().get(index);
                        // One printed arc can carry both an explicit slur and a technical label.
                        Map<Start, Boolean> arrivals = new HashMap<>();
                        for (Endpoint end : event.style().endpoints()) {
                            if (bridges.contains(end)) continue;
                            Kind kind = switch (end.kind()) {
                                case SLUR, HAMMER_ON, PULL_OFF -> Kind.SLUR;
                                case TIE -> Kind.TIE;
                                case LET_RING -> Kind.LET_RING;
                                case BEND -> Kind.BEND;
                                case GLISSANDO, SLIDE -> Kind.SLIDE;
                            };
                            if (kind == Kind.LET_RING) {
                                if (event.visible() && event.step() != null && end.appearance().visible())
                                    expected.get(row).merge(kind, 1, Integer::sum);
                                continue;
                            }
                            String voice = (end.kind() == CurveKind.SLUR || end.kind().connectsHeads()) ? "" : event.voice();
                            var key = new Key(kind, voice, end.kind() + "/" + end.number(),
                                    kind == Kind.TIE ? event.step() : null);
                            var start = record(open, expected, key, end.start(), row, i, index, input, end.appearance().visible());
                            if (kind == Kind.SLUR && start != null) {
                                if (start.system < row && i == system.first() && event.onset().equals(Time.ZERO)
                                        && end.slurPlacement().musicXml().waypoint())
                                    expected.get(row).merge(Kind.SLUR, -1, Integer::sum);
                                Boolean previous = arrivals.put(start, end.kind().legato());
                                if (previous != null && previous != end.kind().legato())
                                    for (int j = start.system; j <= row; j++)
                                        expected.get(j).merge(Kind.SLUR, -1, Integer::sum);
                            }
                        }
                    }
                    for (Direction d : bar.directions()) {
                        if (d.mark() == Mark.OCTAVE_CONTINUE) {
                            var span = d.octaveSpan();
                            var update = span.continuation();
                            if (update == null || update.printed() == null || i != system.first()) continue;
                            var match = OctaveSpan.matching(octaveKeys, span.key());
                            var active = match == null ? null : open.get(octaveKeys.get(match));
                            if (active == null || active.isEmpty()) continue;
                            Start first = active.peek();
                            if (first.system >= row || first.visible == update.printed()) continue;
                            active.pop();
                            if (first.visible) for (int j = first.system; j < row; j++)
                                expected.get(j).merge(Kind.OCTAVE, 1, Integer::sum);
                            active.push(new Start(row, i, -1, update.printed()));
                            continue;
                        }
                        if (d.extension() != null) {
                            Extension e = d.extension();
                            if (e.action() == Extension.Action.SINGLE || e.action() == Extension.Action.CHANGE) continue;
                            if (e.kind() == Extension.Kind.PEDAL_SIGNS) {
                                signs.add(e.number());
                                continue;
                            }
                            boolean start = !e.action().closes();
                            Kind kind = extensionKind(e.kind());
                            if (kind == Kind.PEDAL && !start && signs.remove(e.number())) continue;
                            boolean previous = !start && d.eventIndex() < 0 && i == system.first()
                                    && d.time().equals(Time.ZERO) && !NativePedal.linkedClose(d, nativePedalBreakEnds);
                            Key key = new Key(kind, kind == Kind.FIGURE && d.below() ? "below" : "", e.number(), null);
                            if (kind == Kind.FIGURE && e.action() == Extension.Action.RESUME
                                    && open.containsKey(key) && !open.get(key).isEmpty()) continue;
                            boolean visible = e.text().visible() || e.kind().family() != Extension.Kind.DASHES
                                    && e.kind().family() != Extension.Kind.VIBRATO && e.kind().family() != Extension.Kind.PEDAL
                                    && !NativeTrill.nativeKind(e.kind());
                            record(open, expected, key, start, previous ? row - 1 : row, i, -1, input, visible);
                            continue;
                        }
                        if (d.mark() == Mark.WEDGE_CONTINUE) {
                            var key = new Key(Kind.HAIRPIN, "", d.value(), null);
                            if ((i != system.first() || !d.time().equals(Time.ZERO)) && open.containsKey(key))
                                expected.get(row).merge(Kind.HAIRPIN, 1, Integer::sum);
                            continue;
                        }
                        Kind kind = switch (d.mark()) {
                            case CRESCENDO, DIMINUENDO, STOP -> Kind.HAIRPIN;
                            case OCTAVE, OCTAVE_END -> Kind.OCTAVE;
                            default -> null;
                        };
                        if (kind == null) continue;
                        boolean start = d.mark() != Mark.STOP && d.mark() != Mark.OCTAVE_END;
                        // A stop at the next downbeat closes on the preceding system.
                        boolean atBreak = !start && i == system.first() && d.time().equals(Time.ZERO);
                        Key key;
                        boolean visible = true;
                        if (kind == Kind.OCTAVE) {
                            var span = d.octaveSpan();
                            key = new Key(kind, span.voice(), span.number(), null);
                            if (start) {
                                octaveKeys.put(span.key(), key);
                                visible = span.printed();
                            } else {
                                var match = OctaveSpan.matching(octaveKeys, span.key());
                                if (match != null) key = octaveKeys.remove(match);
                            }
                        } else key = new Key(kind, "", d.value(), null);
                        record(open, expected, key, start, atBreak ? row - 1 : row, i, -1, input, visible);
                    }
                }
            }
            for (var entry : open.entrySet()) {
                for (Start start : entry.getValue()) {
                    if (!start.visible) continue;
                    if (entry.getKey().kind != Kind.TIE || start.bar != staff.size() - 1)
                        throw new AssertionError("Input " + input + " unclosed " + entry.getKey());
                    dangling++;
                }
            }
        }
        for (int i = 0; i < systems.size(); i++) {
            var box = systems.get(i);
            var actual = new EnumMap<Kind, Integer>(Kind.class);
            for (Ink ink : Scene.leaves(layout.scene().ink().subList(box.firstInk(), box.endInk()), false).toList()) {
                Kind kind;
                int count = 1;
                if (ink instanceof Curve c) kind = switch (c.kind()) {
                    case TIE -> Kind.TIE;
                    case LET_RING -> Kind.LET_RING;
                    default -> Kind.SLUR;
                };
                else if (ink instanceof BendStroke b && b.shape() != BendStroke.Shape.LOCAL) kind = Kind.BEND;
                else if (ink instanceof Slide) kind = Kind.SLIDE;
                else if (ink instanceof Hairpin) kind = Kind.HAIRPIN;
                else if (ink instanceof Ottava) kind = Kind.OCTAVE;
                else if (ink instanceof ExtensionFragment fragment && fragment.lineVisible()) {
                    kind = extensionKind(fragment.kind());
                    if (kind == Kind.PEDAL)
                        for (Ink part : fragment.parts()) if (part instanceof ExtensionLine line) count += line.changes().size();
                }
                else if (ink instanceof ExtensionLine line) kind = extensionKind(line.kind());
                else continue;
                actual.merge(kind, count, Integer::sum);
            }
            boolean timed = StaffSections.hasTimedGap(score, box.first(), box.end());
            var source = expected.get(i);
            boolean mismatch = timed ? actual.entrySet().stream().anyMatch(entry -> entry.getValue() > source.getOrDefault(entry.getKey(), 0))
                    : !actual.equals(source);
            if (mismatch)
                throw new AssertionError("Input " + input + " system " + (i + 1) + " expected "
                        + expected.get(i) + " drew " + actual);
            if (timed) for (var entry : source.entrySet())
                timedOmissions += Math.max(0, entry.getValue() - actual.getOrDefault(entry.getKey(), 0));
            actual.forEach((kind, n) -> totals.merge(kind, n, Integer::sum));
        }
    }

    private static Kind extensionKind(Extension.Kind kind) {
        return switch (kind) {
            case PEDAL, PEDAL_HOOK, PEDAL_SIGNS, RELEASE -> Kind.PEDAL;
            case TRILL, WAVE, NATIVE_TRILL, NATIVE_PRALL, NATIVE_UPPRALL, NATIVE_DOWNPRALL -> Kind.TRILL;
            case VIBRATO, VIBRATO_WIDE, VIBRATO_SAWTOOTH, VIBRATO_SAWTOOTH_WIDE -> Kind.VIBRATO;
            case FIGURE -> Kind.FIGURE;
            case DASHES, SOLID, BRACKET, NATIVE_TEXT -> Kind.TEXT;
        };
    }

    private static void record(Map<Key, ArrayDeque<Start>> open, List<EnumMap<Kind, Integer>> expected,
                               Key key, boolean start, int row, int bar, int input) {
        record(open, expected, key, start, row, bar, -1, input);
    }

    private static Start record(Map<Key, ArrayDeque<Start>> open, List<EnumMap<Kind, Integer>> expected,
                                Key key, boolean start, int row, int bar, int event, int input) {
        return record(open, expected, key, start, row, bar, event, input, true);
    }

    private static Start record(Map<Key, ArrayDeque<Start>> open, List<EnumMap<Kind, Integer>> expected,
                                Key key, boolean start, int row, int bar, int event, int input, boolean visible) {
        var stack = open.computeIfAbsent(key, k -> new ArrayDeque<>());
        if (start) {
            stack.push(new Start(row, bar, event, visible));
            return null;
        }
        if (stack.isEmpty() || stack.peek().system > row)
            throw new AssertionError("Input " + input + " unmatched " + key + " at measure " + (bar + 1));
        Start first = stack.pop();
        if (!first.visible) return null;
        for (int i = first.system; i <= row; i++)
            expected.get(i).merge(key.kind, 1, Integer::sum);
        return first;
    }
}

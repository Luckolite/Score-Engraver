package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.Mark.HARMONY;

/** System-scoped MusicXML marks and continuing spans across changing top staves. */
final class SystemDirectionTest {
    private SystemDirectionTest() {}

    static void verify() throws Exception {
        systemRelations();
        repeatedSystemMarks();
        systemWedges();
        documentDisjointWedges();
        systemSpans();
        systemEndings();
        nativeSystemObjects();
    }

    private static final String ATTRIBUTES = "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
    private static final String NOTE = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
    private static final String REST = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note>";
    private static final String HIDE = "<attributes><staff-details print-object='no' print-spacing='no'/></attributes>";
    private static final String SHOW = HIDE.replace("'no'", "'yes'");
    private static final String BROKEN = "<measure><print new-system='yes'/>";

    private static void documentDisjointWedges() throws Exception {
        String direction = "<direction placement='below'><direction-type><wedge type='%s' number='1'/>"
                + "</direction-type><offset>%d</offset></direction>";
        var score = TestScores.parse("<measure>" + ATTRIBUTES
                + direction.formatted("crescendo", 0) + direction.formatted("stop", 3)
                + direction.formatted("diminuendo", 1) + direction.formatted("stop", 2) + NOTE + "</measure>");
        var pins = Scene.leaves(Layout.engrave(score, 90).ink()).filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).toList();
        TestScores.check(pins.size() == 2, "overlapping hairpins serialized as separate pairs must both survive");
        var growing = pins.stream().filter(pin -> pin.leftGap() < pin.rightGap()).findFirst().orElseThrow();
        var shrinking = pins.stream().filter(pin -> pin.leftGap() > pin.rightGap()).findFirst().orElseThrow();
        TestScores.check(growing.x() < shrinking.x() && growing.endX() > shrinking.endX(),
                "nested music-time hairpins retain their own start and stop coordinates");
    }

    private static String upperStaff() {
        return "<measure>" + ATTRIBUTES + NOTE + "</measure>" + BROKEN + HIDE + REST + "</measure>"
                + BROKEN + SHOW + NOTE + "</measure>";
    }

    private static Score score(String upper, String lower) throws Exception {
        String source = "<score-partwise><part id='P1'>" + upper + "</part><part id='P2'>" + lower + "</part></score-partwise>";
        return read(source);
    }

    private static Score read(String source) throws Exception {
        return MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }

    private static void systemWedges() throws Exception {
        String stop = "<direction placement='above'><direction-type><wedge type='stop' number='1'/></direction-type></direction>";
        for (boolean duplicate : new boolean[]{false, true}) for (boolean downbeat : new boolean[]{false, true}) {
            String relation = duplicate ? "also-top" : "only-top";
            String start = "<direction system='" + relation + "' placement='above'><direction-type>"
                    + "<wedge type='crescendo' number='1'/></direction-type></direction>";
            String upper = upperStaff();
            String lower = "<measure>" + ATTRIBUTES + start + NOTE + "</measure>" + BROKEN + NOTE + "</measure>"
                    + BROKEN + (downbeat ? stop + NOTE : NOTE + stop) + "</measure>";
            var score = score(upper, lower);
            var expectedScope = duplicate ? Score.SystemRelation.ALSO_TOP : Score.SystemRelation.ONLY_TOP;
            if (score.staves().get(1).get(2).directions().get(0).systemRelation() != expectedScope)
                throw new AssertionError("System wedge stop must retain its opening scope");
            var layout = Layout.prepare(score, score.paper());
            if (layout.boxes().size() != 3) throw new AssertionError("System wedge fixture must have three systems");
            for (int i = 0; i < 3; i++) {
                int bar = i;
                var system = layout.boxes().get(i);
                var pins = Scene.leaves(layout.scene().ink().subList(system.firstInk(), system.endInk()))
                        .filter(Scene.Hairpin.class::isInstance).map(Scene.Hairpin.class::cast).toList();
                int count = i == 2 && downbeat ? 0 : duplicate && i != 1 ? 2 : 1;
                if (pins.size() != count) throw new AssertionError("System wedge fragment count: " + relation + " bar " + i + ": " + pins);
                double top = layout.scene().anchors().stream().filter(a1 -> a1.staff() == (bar == 1 ? 1 : 0) && a1.bar() == bar)
                        .findFirst().orElseThrow().top();
                long above = pins.stream().filter(pin -> pin.y() < top).count();
                if (above != (count == 0 ? 0 : 1)) throw new AssertionError("System wedge did not follow leading staff");
                if (pins.stream().anyMatch(pin -> pin.endX() <= pin.x()))
                    throw new AssertionError("A routed wedge must keep advancing in time");
                if (i == 1 && pins.get(0).leftGap() <= 0)
                    throw new AssertionError("Changing top staff must continue the hairpin instead of reopening it");
            }
        }
        String local = "<direction placement='above'><direction-type><wedge type='crescendo' number='1' color='#F00000'/>"
                + "</direction-type></direction>";
        String system = "<direction system='only-top' placement='above'><direction-type>"
                + "<wedge type='diminuendo' number='1' color='#0000F0'/></direction-type></direction>";
        var independent = "<score-partwise><part id='P1'><measure>" + ATTRIBUTES + local + NOTE + stop + "</measure></part>"
                + "<part id='P2'><measure>" + ATTRIBUTES + system + NOTE + stop + "</measure></part></score-partwise>";
        var score = read(independent);
        var scene = Layout.engrave(score, 100);
        var pins = Scene.leaves(scene.ink()).filter(Scene.Hairpin.class::isInstance).map(Scene.Hairpin.class::cast).toList();
        if (pins.size() != 2 || pins.stream().noneMatch(h -> h.argb() == 0xfff00000 && h.rightGap() > h.leftGap())
                || pins.stream().noneMatch(h -> h.argb() == 0xff0000f0 && h.leftGap() > h.rightGap()))
            throw new AssertionError("Independent same-number source hairpins must not replace each other");
    }

    private static void systemRelations() throws Exception {
        String attributes = "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>";
        for (var relation : List.of(Score.SystemRelation.NONE, Score.SystemRelation.ONLY_TOP, Score.SystemRelation.ALSO_TOP)) {
            String scope = relation.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
            String mark = "<harmony system='" + scope + "'><root><root-step>C</root-step></root><kind>minor-seventh</kind>"
                    + "</harmony><direction system='" + scope + "' placement='above'><direction-type>"
                    + "<words>System cue</words></direction-type></direction>";
            String xml = "<score-partwise version='4.0'><part-list>"
                    + "<score-part id='P1'><part-name>Upper</part-name></score-part>"
                    + "<score-part id='P2'><part-name>Lower</part-name></score-part></part-list>"
                    + "<part id='P1'><measure>" + attributes + NOTE + "</measure></part>"
                    + "<part id='P2'><measure>" + attributes + mark + NOTE + "</measure></part></score-partwise>";
            var score = read(xml);
            if (score.staves().get(1).get(0).directions().stream().anyMatch(d -> d.systemRelation() != relation))
                throw new AssertionError("System relation lost on import: " + relation);
            var scene = Layout.engrave(score, 100);
            double upper = scene.anchors().stream().filter(a1 -> a1.staff() == 0).findFirst().orElseThrow().top();
            double lower = scene.anchors().stream().filter(a1 -> a1.staff() == 1).findFirst().orElseThrow().top();
            for (String value : List.of("Cm7", "System cue")) {
                var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                        .filter(l -> l.value().equals(value)).toList();
                boolean onTop = labels.stream().anyMatch(l -> l.y() < upper);
                boolean onSource = labels.stream().anyMatch(l -> l.y() > upper && l.y() < lower);
                if (labels.size() != (relation == Score.SystemRelation.ALSO_TOP ? 2 : 1)
                        || onTop != (relation != Score.SystemRelation.NONE)
                        || onSource != (relation != Score.SystemRelation.ONLY_TOP))
                    throw new AssertionError("System relation placement for " + value + ": " + relation + " -> " + labels);
            }
            // A source that is already the leading staff is never duplicated.
            String topSource = xml.replace(attributes + NOTE + "</measure></part>", attributes + mark + NOTE + "</measure></part>")
                    .replace(attributes + mark + NOTE + "</measure></part></score-partwise>", attributes + NOTE + "</measure></part></score-partwise>");
            var topScore = read(topSource);
            var topScene = Layout.engrave(topScore, 100);
            long topLabels = Scene.leaves(topScene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == HARMONY).count();
            if (topLabels != 1) throw new AssertionError("Duplicate system harmony on source top staff");
        }
        String hidden = "<attributes><staff-details print-object='no' print-spacing='no'/></attributes>";
        String systemChord = "<harmony system='only-top'><root><root-step>F</root-step></root><kind>major</kind></harmony>";
        String source = "<score-partwise><part id='P1'><measure>" + attributes + NOTE + "</measure>"
                + "<measure><print new-system='yes'/>" + hidden + systemChord + REST + "</measure></part>"
                + "<part id='P2'><measure>" + attributes + NOTE + "</measure>"
                + "<measure><print new-system='yes'/>" + NOTE + "</measure></part></score-partwise>";
        var hiddenScore = read(source);
        var layout = Layout.prepare(hiddenScore, hiddenScore.paper());
        if (layout.boxes().size() != 2 || layout.boxes().get(1).visibleStaves() != 1)
            throw new AssertionError("Authored hidden-source system control did not collapse the upper staff");
        var finalSystem = layout.boxes().get(1);
        var labels = Scene.leaves(layout.scene().ink().subList(finalSystem.firstInk(), finalSystem.endInk()))
                .filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).filter(l -> l.mark() == HARMONY).toList();
        double printedTop = layout.scene().anchors().stream().filter(a -> a.staff() == 1 && a.bar() == 1).findFirst().orElseThrow().top();
        if (labels.size() != 1 || !labels.get(0).value().equals("F") || labels.get(0).y() >= printedTop)
            throw new AssertionError("The hidden source must not hide a system-scoped chord");
    }

    private static void repeatedSystemMarks() throws Exception {
        for (String scope : List.of("only-top", "also-top")) {
            String mark = "<harmony system='" + scope + "'><root><root-step>C</root-step></root><kind>major</kind></harmony>"
                    + "<direction system='" + scope + "' placement='above'><direction-type><words>Shared cue</words>"
                    + "</direction-type></direction>";
            String other = "<direction system='only-top' placement='above'><direction-type><words>Other cue</words>"
                    + "</direction-type></direction>";
            String upper = "<measure>" + ATTRIBUTES + mark + NOTE + "</measure>";
            String lower = "<measure>" + ATTRIBUTES + mark + other + NOTE + "</measure>";
            var scene = Layout.engrave(score(upper, lower), 100);
            var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
            int expected = scope.equals("also-top") ? 2 : 1;
            if (labels.stream().filter(l -> l.mark() == HARMONY).count() != expected
                    || labels.stream().filter(l -> l.value().equals("Shared cue")).count() != expected
                    || labels.stream().filter(l -> l.value().equals("Other cue")).count() != 1)
                throw new AssertionError("Equal system marks should print once on the leader without losing local or distinct marks");
        }
    }

    private static void systemEndings() throws Exception {
        String opening = "<barline location='left'><ending number='1' type='start'%s>1</ending></barline>";
        String closing = "<barline location='right'><ending number='1' type='stop'/></barline>";
        String upper = "<measure>" + ATTRIBUTES + NOTE + "</measure>";
        for (String relation : List.of("", "none", "only-top", "also-top")) {
            String mark = opening.formatted(relation.isEmpty() ? "" : " system='" + relation + "'");
            String lower = "<measure>" + ATTRIBUTES + mark + NOTE + closing + "</measure>";
            var score = score(upper, lower);
            var scene = Layout.engrave(score, 100);
            var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == Score.Mark.ENDING).toList();
            double upperTop = scene.anchors().stream().filter(a1 -> a1.staff() == 0).findFirst().orElseThrow().top();
            double lowerTop = scene.anchors().stream().filter(a1 -> a1.staff() == 1).findFirst().orElseThrow().top();
            boolean onTop = labels.stream().anyMatch(l -> l.y() < upperTop);
            boolean onSource = labels.stream().anyMatch(l -> l.y() > upperTop && l.y() < lowerTop);
            if (labels.size() != (relation.equals("also-top") ? 2 : 1) || onTop == relation.equals("none")
                    || onSource != (relation.equals("none") || relation.equals("also-top")))
                throw new AssertionError("Ending scope " + relation + " was not routed to the authored staves");
        }
        String repeated = "<measure>" + ATTRIBUTES + opening.formatted(" system='only-top'") + NOTE + closing + "</measure>";
        var repeatedScore = score(repeated, repeated);
        var repeatedScene = Layout.engrave(repeatedScore, 100);
        if (Scene.leaves(repeatedScene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.ENDING).count() != 1)
            throw new AssertionError("Repeated system ending declarations must print one bracket");
        String hidden = "<measure>" + ATTRIBUTES + HIDE + opening.formatted(" system='only-top'") + REST + closing + "</measure>";
        var hiddenScene = Layout.engrave(score(hidden, upper), 100);
        double printed = hiddenScene.anchors().stream().filter(a1 -> a1.staff() == 1).findFirst().orElseThrow().top();
        var labels = Scene.leaves(hiddenScene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.ENDING).toList();
        if (labels.size() != 1 || labels.get(0).y() >= printed)
            throw new AssertionError("System ending must follow the first printed staff when its source is hidden");
        String local = "<measure>" + ATTRIBUTES + opening.formatted(" system='none'") + REST + closing + "</measure>";
        var localScore = score(upper, local).withStaffVisibility(StaffVisibility.HIDE_EMPTY);
        if (Layout.prepare(localScore, localScore.paper()).boxes().get(0).visibleStaves() != 2)
            throw new AssertionError("A staff-local authored ending must keep its silent staff visible");
    }

    private static void systemSpans() throws Exception {
        String start = "<direction system='%s' placement='above'><direction-type>%s</direction-type></direction>";
        String stop = "<direction placement='above'><direction-type>%s</direction-type></direction>";
        String endings = stop.formatted("<octave-shift type='stop' number='1'/>")
                + stop.formatted("<dashes type='stop' number='1'/>")
                + stop.formatted("<pedal type='stop' number='1' line='yes' sign='no'/>");
        for (boolean duplicate : new boolean[]{false, true}) {
            String relation = duplicate ? "also-top" : "only-top";
            String openings = start.formatted(relation, "<octave-shift type='down' size='8' number='1'/>")
                    + start.formatted(relation, "<words>rit.</words><dashes type='start' number='1'/>")
                    + start.formatted(relation, "<pedal type='start' number='1' line='yes' sign='no'/>");
            String lower = "<measure>" + ATTRIBUTES + openings + NOTE + "</measure>" + BROKEN + NOTE + "</measure>"
                    + BROKEN + NOTE + endings + "</measure>";
            var score = score(upperStaff(), lower);
            var expectedScope = duplicate ? Score.SystemRelation.ALSO_TOP : Score.SystemRelation.ONLY_TOP;
            if (score.staves().get(1).get(2).directions().stream().anyMatch(d -> d.systemRelation() != expectedScope))
                throw new AssertionError("Span closings must retain their source scope");
            int unshifted = score.staves().get(0).get(0).events().get(0).step();
            if (score.staves().get(1).stream().anyMatch(b -> b.events().get(0).step() != unshifted - 7))
                throw new AssertionError("System-scoped octave printing must leave the pitch shift on the source voice");
            var layout = Layout.prepare(score, score.paper());
            if (layout.boxes().size() != 3) throw new AssertionError("System span fixture must have three systems");
            for (int i = 0; i < 3; i++) {
                int bar = i;
                var system = layout.boxes().get(i);
                var ink = layout.scene().ink().subList(system.firstInk(), system.endInk());
                var octaves = Scene.leaves(ink).filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
                var lines = Scene.leaves(ink).filter(Scene.ExtensionLine.class::isInstance).map(Scene.ExtensionLine.class::cast).toList();
                int count = duplicate && i != 1 ? 2 : 1;
                if (octaves.size() != count || lines.size() != count * 2)
                    throw new AssertionError("System span fragments: " + relation + " bar " + i + " octave " + octaves + " extensions " + lines);
                double top = layout.scene().anchors().stream().filter(a1 -> a1.staff() == (bar == 1 ? 1 : 0) && a1.bar() == bar)
                        .findFirst().orElseThrow().top();
                if (octaves.stream().filter(o -> o.y() < top).count() != 1 || lines.stream().filter(l -> l.y() < top).count() != 2)
                    throw new AssertionError("System octave, pedal and text lines must follow the leading staff");
                if (octaves.stream().anyMatch(o -> o.end() != (bar == 2))
                        || lines.stream().anyMatch(l -> l.start() != (bar == 0) || l.end() != (bar == 2)))
                    throw new AssertionError("Moving a span to the new top must preserve open/close geometry");
            }
        }
    }



    private static void nativeSystemObjects() throws Exception {
        int[][] active = {{2, 4}, {1, 4}, {3, 4}, {1, 3, 4}, {2}, {2, 4}, {2, 4}};
        int[][] expected = {{1, 2}, {1, 2}, {1}, {1, 2}, {1}, {1}, {1, 2}};
        for (int test = 0; test < active.length; test++) {
            boolean duplicate = test != 5;
            boolean metadata = test != 6;
            String source = nativeEnsemble(active[test], duplicate, metadata, "Tempo");
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
            var first = score.staves().get(0).get(0).directions().get(0);
            if (first.systemRelation() != Score.SystemRelation.NATIVE_SYSTEM_OBJECT || SystemDirections.local(first))
                throw new AssertionError("Native system directions must not keep an otherwise empty staff visible");
            if (duplicate) {
                var linked = score.staves().get(2).get(0).directions().get(0);
                if (first.systemSource() != linked.systemSource()) throw new AssertionError("Linked native system object lost its identity");
            }
            var scene = Layout.engrave(score, 100);
            var tops = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> l.role() == Scene.LineRole.STAFF).map(Scene.Line::y).distinct().sorted().toList();
            var rows = new java.util.ArrayList<Double>();
            for (int i = 0; i < tops.size(); i += 5) rows.add(tops.get(i));
            if (rows.size() != active[test].length) throw new AssertionError("Native system objects blocked empty staff hiding: " + test);
            var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == Score.Mark.TEMPO).toList();
            int[] locations = labels.stream().mapToInt(l -> {
                for (int i = 0; i < rows.size(); i++) if (l.y() < rows.get(i)) return i + 1;
                return 0;
            }).sorted().toArray();
            if (!java.util.Arrays.equals(locations, expected[test]))
                throw new AssertionError("Linked system object placement " + test + ": " + java.util.Arrays.toString(locations));
        }
        // System text and rehearsal/return marks follow the visible destination; local staff text retains its own row.
        for (String tag : List.of("SystemText", "RehearsalMark", "Marker", "Jump", "StaffText")) {
            String source = nativeEnsemble(new int[]{2, 4}, false, false, tag);
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
            var first = score.staves().get(0).get(0).directions().get(0);
            if (SystemDirections.local(first) != tag.equals("StaffText"))
                throw new AssertionError("Native system object category: " + tag);
            var scene = Layout.engrave(score, 100);
            var tops = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> l.role() == Scene.LineRole.STAFF).map(Scene.Line::y).distinct().sorted().toList();
            int staffCount = tag.equals("StaffText") ? 3 : 2;
            if (tops.size() != 5 * staffCount) throw new AssertionError("Native system category visibility: " + tag);
            long labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == first.mark() && l.y() < tops.get(0)).count();
            if (labels != 1) throw new AssertionError("Native system category did not move above first visible staff: " + tag);
        }
    }

    private static String nativeEnsemble(int[] active, boolean duplicate, boolean metadata, String tag) {
        StringBuilder source = new StringBuilder("<museScore version='4.70'><programVersion>4.7.0</programVersion><Score><Style>"
                + "<hideEmptyStaves>1</hideEmptyStaves><dontHideStavesInFirstSystem>0</dontHideStavesInFirstSystem></Style>");
        for (int staff = 1; staff <= 4; staff++) source.append("<Part><Staff id='").append(staff)
                .append("'><StaffType group='pitched'/></Staff><Instrument/></Part>");
        String mark = switch (tag) {
            case "Tempo" -> "<Tempo><tempo>2</tempo><eid>primary</eid><text><sym>metNoteQuarterUp</sym> = 120</text></Tempo>";
            case "SystemText", "RehearsalMark", "StaffText" -> "<" + tag + "><text>Text</text></" + tag + ">";
            case "Marker" -> "<Marker><markerType>segno</markerType><text><sym>segno</sym></text></Marker>";
            case "Jump" -> "<Jump><text>D.C. al Fine</text></Jump>";
            default -> throw new IllegalArgumentException(tag);
        };
        for (int staff = 1; staff <= 4; staff++) {
            source.append("<Staff id='").append(staff).append("'><Measure>");
            if (staff == 1 && (tag.equals("Marker") || tag.equals("Jump"))) source.append(mark);
            source.append("<voice>");
            if (staff == 1 && !tag.equals("Marker") && !tag.equals("Jump")) source.append(mark);
            else if (staff == 3 && duplicate) source.append(mark.replace("<eid>primary</eid>", "<eid>copy</eid><linkedTo>primary</linkedTo>"));
            int current = staff;
            boolean playing = java.util.Arrays.stream(active).anyMatch(a -> a == current);
            source.append(playing ? "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                    : "<Rest><durationType>whole</durationType></Rest>");
            source.append("</voice></Measure></Staff>");
        }
        if (metadata) source.append("<SystemObjects><Instance staffId='3'/></SystemObjects>");
        return source.append("</Score></museScore>").toString();
    }
}

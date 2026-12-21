package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

final class GuitarTest {
    private static Scene render(Path file, String input) throws Exception {
        Files.writeString(file, input);
        return Layout.engrave(ScoreFiles.read(file), 100);
    }

    private static <T> List<T> find(Scene scene, Class<T> type) {
        return Scene.leaves(scene.ink()).filter(type::isInstance).map(type::cast).toList();
    }

    private static void nativeTabStyle(Path file) throws Exception {
        String tab = Files.readString(Path.of("examples/lettered-tab.mscx"));
        Scene scene = render(file, tab);
        var letters = find(scene, TabNumber.class);
        if (!letters.stream().map(TabNumber::text).toList().equals(List.of("a", "b", "k"))
                || letters.get(2).fret() != 10 || !letters.get(0).style().linesThrough())
            throw new AssertionError("Lettered frets must preserve fret numbers");
        checkStrings(scene, -1, 1, 9);
        String onLines = tab.replace("<onLines>0</onLines>", "");
        checkStems(render(file, onLines), 1.4, 3.4, 11.4, 3.85);
        checkStems(render(file, onLines.replace("<lineDistance>2", "<lineDistance>1.5")), 1.05, 2.55, 8.55, 4.2);
        var implicit = render(file, tab.replace("<showRests>0</showRests>", ""));
        if (!find(implicit, Glyph.class).equals(find(scene, Glyph.class)))
            throw new AssertionError("Native TAB hides rests unless requested");
        String separate = onLines.replace("</StaffType>", "<stemsThrough>0</stemsThrough></StaffType>");
        checkStems(render(file, separate), 11, 11, 11, 3);
        checkStems(render(file, separate.replace("</StaffType>", "<stemsDown>0</stemsDown></StaffType>")),
                -1, -1, -1, -3);
        var hidden = render(file, onLines.replace("</StaffType>", "<stemless>1</stemless></StaffType>"));
        if (find(hidden, Line.class).stream().anyMatch(Line::stem) || find(hidden, TabNumber.class).size() != 3)
            throw new AssertionError("Stemless tablature must retain frets");
        Scene reverse = render(file, tab.replace("<onLines>0</onLines>", "<upsideDown>1</upsideDown>")
                .replace("<useNumbers>0</useNumbers>", "").replace("<showRests>0", "<showRests>1"));
        checkStrings(reverse, 10, 8, 0);
        if (!find(reverse, TabNumber.class).get(2).text().equals("10")
                || find(reverse, Glyph.class).size() != find(scene, Glyph.class).size() + 1)
            throw new AssertionError("Numeric frets and explicit rest visibility");
    }

    private static void checkStems(Scene scene, double first, double second, double last, double length) {
        var stems = find(scene, Line.class).stream().filter(Line::stem).toList();
        double top = scene.anchors().get(0).top();
        double[] starts = {first, second, last};
        if (stems.size() != starts.length) throw new AssertionError("Missing tablature stems");
        for (int i = 0; i < starts.length; i++)
            if (Math.abs(stems.get(i).y() - top - starts[i]) > 1e-6)
                throw new AssertionError("Wrong tablature stem base " + stems.get(i));
        if (Math.abs(stems.get(0).endY() - stems.get(0).y() - length) > 1e-6)
            throw new AssertionError("Wrong tablature stem length");
    }

    private static void checkStrings(Scene scene, double... expected) {
        var frets = find(scene, TabNumber.class);
        for (int i = 0; i < expected.length; i++)
            if (Math.abs(frets.get(i).y() - scene.anchors().get(i).top() - expected[i]) > 1e-6)
                throw new AssertionError("Wrong string position at fret " + i);
    }

    private static void fretFonts(Path file) throws Exception {
        String tab = Files.readString(Path.of("examples/lettered-tab.mscx"))
                .replace("<useNumbers>0", "<useNumbers>1")
                .replace("<Score>", """
                        <Score><Style><tabFretNumberFontSize>12</tabFretNumberFontSize>
                        <tabFretNumberFontStyle>3</tabFretNumberFontStyle></Style>
                        """);
        String style = "<fretTextStyle>tab_fret_number</fretTextStyle>";
        String local = "<fretFontSize>6</fretFontSize>";
        String size = "<small>1</small>";
        var plain = find(render(file, tab), TabNumber.class).get(0);
        if (plain.size() != 1.8 || plain.style().font().bold())
            throw new AssertionError("Unlinked fret fonts use the native default");
        String custom = tab.replace("</StaffType>", local + style + "<fretFontY>.25</fretFontY></StaffType>")
                .replaceFirst("<Note>", "<Note>" + size).replaceFirst("<Chord>", "<Chord>" + size);
        Scene scene = render(file, custom);
        var tabs = find(scene, TabNumber.class);
        if (tabs.get(1).size() != 2.4 || Math.abs(tabs.get(0).size() - 2.4 * .49) > 1e-8
                || Math.abs(tabs.get(0).centerY() - tabs.get(0).y() - .25 * .49) > 1e-8
                || !Svg.render(scene, new byte[0]).contains("font:italic bold 2.4px sans-serif'>10</text>"))
            throw new AssertionError("Fret style, offset, and nested cue sizes");
        var moved = ScaledObstacles.collect(List.of(new Scaled(0, 1, .5, List.of(tabs.get(1)))));
        if (!(moved.get(0) instanceof TabNumber t) || t.size() != 1.2
                || Math.abs(t.centerY() - 1 - tabs.get(1).centerY() / 2) > 1e-8)
            throw new AssertionError("Scaled fret obstacles must follow the painted label");
        if (find(render(file, tab.replace("</StaffType>", style + local + "</StaffType>")),
                TabNumber.class).get(0).size() != 1.2)
            throw new AssertionError("A later local size overrides a linked fret style");
    }

    private static void fretFamilies(Path file) throws Exception {
        String tab = Files.readString(Path.of("examples/lettered-tab.mscx"))
                .replace("<Score>", "<Score><Style><tabFretNumberFontFace>%s</tabFretNumberFontFace>"
                        + "<tabFretNumberFontSize>12</tabFretNumberFontSize></Style>");
        String linked = "<fretTextStyle>tab_fret_number</fretTextStyle>";
        for (boolean numeric : List.of(false, true)) {
            String input = numeric ? tab.replace("<useNumbers>0", "<useNumbers>1") : tab;
            input = input.replace("</StaffType>", linked + "</StaffType>");
            var serifScene = render(file, input.formatted("Times New Roman"));
            var monoScene = render(file, input.formatted("Courier New"));
            var serif = find(serifScene, TabNumber.class).get(0);
            var mono = find(monoScene, TabNumber.class).get(0);
            if (!serif.style().font().families().equals(List.of("Times New Roman", "serif"))
                    || !mono.style().font().families().equals(List.of("Courier New", "monospace"))
                    || mono.halfWidth() <= serif.halfWidth() || mono.baseline() >= serif.baseline())
                throw new AssertionError("Linked native fret fonts retain the face and metrics for both label types");
            String svg = Svg.render(monoScene, new byte[0]);
            if (!svg.contains("&quot;Courier New&quot;,monospace") || !svg.contains(numeric ? ">0</tspan>" : ">a</tspan>"))
                throw new AssertionError("A native custom family reaches the rendered fret label");
        }
        var unlinked = find(render(file, tab.formatted("Courier New")), TabNumber.class).get(0);
        if (!unlinked.style().font().families().isEmpty())
            throw new AssertionError("A native fret type must link its text style to inherit the face");
    }

    private static void fretGaps(Path file) throws Exception {
        String tab = Files.readString(Path.of("examples/lettered-tab.mscx"))
                .replace("<useNumbers>0", "<useNumbers>1").replace("<onLines>0", "<onLines>1")
                .replace("<Score>", "<Score><Style><tabFretPadding>.3</tabFretPadding></Style>");
        if (!TabRules.gaps(render(file, tab).ink()).isEmpty())
            throw new AssertionError("Explicit lines-through must retain the string rules");
        Scene scene = render(file, tab.replace("<linesThrough>1", "<linesThrough>0"));
        var gaps = TabRules.gaps(scene.ink());
        if (gaps.size() != 3 || Math.abs(gaps.get(0).right() - gaps.get(0).left() - 1.6) > .01
                || Math.abs(gaps.get(2).right() - gaps.get(2).left() - 2.61) > .01)
            throw new AssertionError("Respect authored padding and multi-digit fret advances");

        var rule = new Line(1, 3, 10, 3, .1, LineRole.STAFF, StrokePattern.SOLID);
        var other = new Line(1, 5, 10, 5, .1, LineRole.STAFF, StrokePattern.SOLID);
        var first = new TabNumber(4, 3, 0);
        var last = new TabNumber(4.5, 3, 8);
        var row = new Scaled(0, 0, .8, List.of(rule, last, first, other));
        String svg = Svg.render(new Scene(12, 8, List.of(row), List.of()), new byte[0]);
        if (!svg.contains("M1.0 3.0L" + (4 - first.halfWidth()) + " 3.0M" + (4.5 + last.halfWidth()) + " 3.0L10.0 3.0")
                || !svg.contains("M1.0 5.0L10.0 5.0"))
            throw new AssertionError("Merge overlapping gaps on their own scaled string");
    }

    private static void tabFingering(Path file) throws Exception {
        String tab = Files.readString(Path.of("examples/lettered-tab.mscx"))
                .replace("<fret>0", "<Fingering><text>2</text></Fingering><fret>0")
                .replace("<fret>1</fret>", "<Fingering><style>string_number</style><text>2</text></Fingering><fret>1</fret>")
                .replace("<fret>10", "<Fingering><style>String Number</style><text>6</text></Fingering><fret>10");
        for (String flag : List.of("", "<showTabFingering>0</showTabFingering>", "<showTabFingering>1</showTabFingering>")) {
            Scene scene = render(file, tab.replace("</StaffType>", flag + "</StaffType>"));
            var labels = find(scene, Label.class).stream().filter(l -> l.mark() == Mark.FINGERING).toList();
            if (labels.size() != (flag.contains(">1<") ? 1 : 0)
                    || labels.stream().anyMatch(l -> l.style().enclosure().visible()))
                throw new AssertionError("Tablature only prints requested fingers, never redundant string numbers");
        }
        Scene pitched = render(file, tab.replace("tablature", "pitched").replace(">TAB<", ">G<"));
        var fingers = find(pitched, Label.class).stream().filter(l -> l.mark() == Mark.FINGERING).toList();
        if (fingers.size() != 3 || fingers.stream().filter(l -> l.style().enclosure().visible()).count() != 2)
            throw new AssertionError("Both legacy and modern string numbers print circled on pitched staves");
    }

    private static void tabTies(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="tablature"><lines>6</lines><lineDistance>%s</lineDistance>
                <useNumbers>1</useNumbers><stemless>1</stemless></StaffType>
                <defaultClef>TAB</defaultClef></Staff></Part><Staff id="1">
                """;
        String note = "<Chord><durationType>half</durationType><Note><pitch>%d</pitch><tpc>%d</tpc>"
                + "<string>0</string><fret>%d</fret>%s</Note></Chord>";
        String start = "<Spanner type='Tie'><Tie/><next/></Spanner>";
        String stop = "<Spanner type='Tie'><prev/></Spanner>";
        int[] frets = {0, 10, 17};
        int[] tpc = {18, 16, 17};
        for (double spacing : new double[]{1.5, 2}) for (int f = 0; f < frets.length; f++) {
            int fret = frets[f];
            String a = note.formatted(64 + fret, tpc[f], fret, start);
            String b = note.formatted(64 + fret, tpc[f], fret, stop + start);
            String c = note.formatted(64 + fret, tpc[f], fret, stop);
            Scene score = render(file, header.formatted(spacing) + "<Measure><voice>" + a + b
                    + "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>"
                    + c + "</voice></Measure></Staff></Score></museScore>");
            var tabs = find(score, TabNumber.class);
            var ties = find(score, Curve.class).stream().filter(curve -> curve.kind() == CurveKind.TIE).toList();
            if (tabs.size() != 3 || ties.size() != 3 || score.anchors().size() != 3)
                throw new AssertionError("TAB tie fragments and playback anchors");
            Curve joined = ties.get(0);
            TabNumber source = tabs.get(0), target = tabs.get(1);
            if (Math.abs(joined.x() - source.x() - .1) > .001
                    || Math.abs(joined.endX() - target.x() + .2) > .001
                    || source.centerY() - source.halfHeight() - joined.y() < .08
                    || target.centerY() - target.halfHeight() - joined.endY() < .08)
                throw new AssertionError("TAB tie must clear fret glyphs vertically");
            if (tabs.get(1).centerY() - tabs.get(1).halfHeight() - ties.get(1).y() < .08
                    || tabs.get(2).centerY() - tabs.get(2).halfHeight() - ties.get(2).endY() < .08)
                throw new AssertionError("TAB tie must clear fret glyphs at system breaks");
        }
    }

    private static void tabDottedValues(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="tablature"><lines>6</lines><useNumbers>1</useNumbers>
                <stemsThrough>%d</stemsThrough><stemless>%d</stemless><minimStyle>%d</minimStyle>
                </StaffType><defaultClef>TAB</defaultClef></Staff></Part><Staff id="1">
                """;
        String measure = "<Measure><voice><TimeSig><sigN>%d</sigN><sigD>%d</sigD></TimeSig>"
                + "<Chord><dots>1</dots><durationType>%s</durationType><Note><pitch>64</pitch><tpc>18</tpc>"
                + "<string>0</string><fret>0</fret></Note></Chord></voice></Measure>";
        String music = measure.formatted(3, 8, "quarter") + measure.formatted(3, 4, "half")
                + measure.formatted(6, 4, "whole") + measure.formatted(3, 16, "eighth");
        for (int through = 0; through < 2; through++) for (int stemless = 0; stemless < 2; stemless++) {
            for (int minim = 0; minim < 3; minim++) {
                Scene scene = render(file, header.formatted(through, stemless, minim) + music + "</Staff></Score></museScore>");
                var dots = find(scene, Glyph.class).stream().filter(g -> g.code() == 0xe1e7).toList();
                var frets = find(scene, TabNumber.class);
                int expected = through == 1 ? 4 : stemless == 1 ? 0 : minim == 1 ? 3 : 2;
                if (dots.size() != expected || frets.size() != 4 || scene.anchors().size() != 4)
                    throw new AssertionError("TAB dots for whole, half, quarter and eighth rhythms");
                if (through == 1) for (int i = 0; i < 4; i++) {
                    if (Math.abs(dots.get(i).x() - frets.get(i).x() - 1.03) > .001
                            || Math.abs(dots.get(i).y() - frets.get(i).y() + .75) > .001)
                        throw new AssertionError("TAB through-staff dots remain at the fret");
                }
            }
        }
    }

    private static void tabDotAppearance(Path file) throws Exception {
        String header = "<museScore version='4.70'><Score><Style>%s</Style><Part><Staff id='1'>"
                + "<StaffType group='tablature'><lines>6</lines><lineDistance>1.5</lineDistance>"
                + "<stemsThrough>%d</stemsThrough><stemless>0</stemless><minimStyle>2</minimStyle>"
                + "</StaffType><defaultClef>TAB</defaultClef></Staff></Part><Staff id='1'><Measure><voice>";
        String chord = "<Chord><BeamMode>%s</BeamMode><durationType>%s</durationType><dots>2</dots>"
                + "<Note><pitch>64</pitch><tpc>18</tpc><string>0</string><fret>0</fret></Note></Chord>";
        String end = "</voice></Measure></Staff></Score></museScore>";
        for (int through : new int[]{0, 1}) for (boolean custom : new boolean[]{false, true}) {
            String style = custom ? "<dotNoteDistance>1</dotNoteDistance><dotDotDistance>1.2</dotDotDistance>"
                    + "<dotMag>1.5</dotMag>" : "";
            for (String duration : List.of("quarter", "eighth")) {
                var scene = render(file, header.formatted(style, through) + chord.formatted("no", duration) + end);
                var dots = find(scene, Glyph.class).stream().filter(g -> g.code() == 0xe1e7).toList();
                var fret = find(scene, TabNumber.class).get(0);
                if (dots.size() != 2) throw new AssertionError("Two native TAB augmentation dots");
                double step = through == 1 ? .75 : custom ? 1.2 : .65;
                double scale = through == 1 && custom ? 1.5 : 1;
                if (Math.abs(dots.get(1).x() - dots.get(0).x() - step) > .001
                        || Math.abs(dots.get(0).scale() - scale) > .001)
                    throw new AssertionError("Native TAB dot spacing or magnification");
                if (through == 1 || duration.equals("quarter")) {
                    double x = through == 1 ? 1.03 : .75;
                    if (Math.abs(dots.get(0).x() - fret.x() - x) > .001)
                        throw new AssertionError("TAB first-dot position on fret or quarter stem");
                } else {
                    var flag = find(scene, Glyph.class).stream().filter(Glyph::flag).findFirst().orElseThrow();
                    double width = flag.code() == 0xe240 ? 1.056 : 1.224;
                    if (Math.abs(dots.get(0).x() - flag.x() - width - (custom ? 1 : .5)) > .001)
                        throw new AssertionError("Native TAB flag-to-dot ink gap");
                }
            }
            var beamed = render(file, header.formatted(style, through) + chord.formatted("begin", "eighth")
                    + chord.formatted("mid", "eighth") + end);
            var dots = find(beamed, Glyph.class).stream().filter(g -> g.code() == 0xe1e7)
                    .sorted(java.util.Comparator.comparingDouble(Glyph::x)).toList();
            var frets = find(beamed, TabNumber.class);
            if (dots.size() != 4 || frets.size() != 2 || find(beamed, Beam.class).isEmpty())
                throw new AssertionError("TAB beamed augmentation dots");
            for (int i = 0; i < 2; i++)
                if (Math.abs(dots.get(2 * i).x() - frets.get(i).x() - (through == 1 ? 1.03 : .75)) > .001)
                    throw new AssertionError("Beamed TAB dot position has no flag inset");
        }
    }

    private static void tabArticulations(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="tablature"><lines>6</lines><lineDistance>1.5</lineDistance>
                <stemsThrough>%d</stemsThrough><stemless>%d</stemless></StaffType>
                <defaultClef>TAB</defaultClef></Staff></Part><Staff id="1"><Measure><voice>
                """;
        String chord = "<Chord><durationType>quarter</durationType><Articulation><subtype>%s</subtype>"
                + "<direction>%s</direction></Articulation><Note><pitch>%d</pitch><tpc>%d</tpc>"
                + "<string>%d</string><fret>0</fret></Note></Chord>";
        List<String> marks = List.of("articAccentAbove", "articStaccatoAbove", "articTenutoAbove", "ornamentTurn");
        for (int through = 0; through < 2; through++) for (int stemless = 0; stemless < 2; stemless++) {
            for (int string : new int[]{0, 4}) {
                String music = "";
                for (String mark : marks) music += chord.formatted(mark, "down", string == 0 ? 64 : 45,
                        string == 0 ? 18 : 17, string);
                Scene scene = render(file, header.formatted(through, stemless) + music
                        + "</voice></Measure></Staff></Score></museScore>");
                var glyphs = find(scene, Glyph.class).stream().filter(g -> Articulations.symbol(g.code()) != null).toList();
                double top = scene.anchors().get(0).top();
                if (!glyphs.stream().map(Glyph::code).toList().equals(List.of(0xe4a0, 0xe4a2, 0xe4a4, 0xe567)))
                    throw new AssertionError("TAB articulation and ornament glyphs");
                double edge = string == 0 ? 1.07 : .46;
                for (int i : new int[]{0, 1, 3})
                    if (Math.abs(glyphs.get(i).y() + glyphs.get(i).reach(1) - top + edge) > .12)
                        throw new AssertionError("Native TAB marks above the staff");
                double tenuto = glyphs.get(2).y() + glyphs.get(2).reach(1) - top;
                if (Math.abs(tenuto - (string == 0 ? -.93 : 3.84)) > .12)
                    throw new AssertionError("TAB tenuto in the nearest clear string gap");
            }
        }
        String rhythmHeader = header.formatted(1, 1).replace("</StaffType>",
                "<durations>1</durations><symbolRepeat>3</symbolRepeat><durationFontSize>15</durationFontSize></StaffType>");
        Scene withRhythm = render(file, rhythmHeader + chord.formatted("articAccentAbove", "auto", 64, 18, 0)
                + "</voice></Measure></Staff></Score></museScore>");
        var rhythm = rhythmSigns(withRhythm).get(0);
        var mark = find(withRhythm, Glyph.class).stream().filter(g -> g.code() == 0xe4a0).findFirst().orElseThrow();
        if (mark.y() + mark.reach(1) > rhythm.y() - rhythm.reach(-1) - .15)
            throw new AssertionError("TAB marks must clear duration signs");
        var xml = TestScores.parse("<measure><attributes><clef><sign>TAB</sign></clef>"
                + "<staff-details><staff-lines>6</staff-lines></staff-details></attributes>"
                + "<note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>"
                + "<notations><articulations><accent placement='below'/></articulations>"
                + "<technical><string>1</string><fret>0</fret></technical></notations></note></measure>");
        var placed = Layout.engrave(xml, 100);
        var accent = find(placed, Glyph.class).stream().filter(g -> g.code() == 0xe4a1).findFirst().orElseThrow();
        if (accent.y() < placed.anchors().get(0).top() + 7.5)
            throw new AssertionError("MusicXML explicit TAB articulation placement");
    }

    private static void tabVisibility(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Style>%s</Style><Part><Staff id="1">
                <StaffType group="%s"><name>%s</name><lines>6</lines><lineDistance>1.5</lineDistance>
                <stemless>%d</stemless></StaffType><defaultClef>%s</defaultClef></Staff></Part>
                <Staff id="1"><Measure><voice>
                """;
        String note = "<Chord><durationType>quarter</durationType>%s<Note><pitch>64</pitch><tpc>18</tpc>"
                + "<string>0</string><fret>0</fret></Note></Chord>";
        String span = "<Spanner type='Slur'><Slur/><next><location><fractions>1/4</fractions></location></next></Spanner>";
        String end = "<Spanner type='Slur'><prev><location><fractions>-1/4</fractions></location></prev></Spanner>";
        String wedge = "<Spanner type='HairPin'><HairPin><subtype>0</subtype></HairPin><next/></Spanner>";
        String wedgeEnd = "<Spanner type='HairPin'><prev/></Spanner>";
        String[] subtypes = {"articAccentAbove", "articStaccatoAbove", "articMarcatoAbove", "articTenutoAbove",
                "ornamentMordent", "ornamentTurn", "stringsHarmonic", "guitarGolpe"};
        String music = wedge + "<Dynamic><subtype>f</subtype></Dynamic>";
        for (int i = 0; i < subtypes.length; i++) {
            if (i == 1) music += wedgeEnd;
            if (i == 4) music += "</voice></Measure><Measure><voice>"
                    + "<Fermata><subtype>fermataAbove</subtype></Fermata>";
            String category = i == 4 || i == 5 ? "Ornament" : "Articulation";
            String mark = "<" + category + "><subtype>" + subtypes[i] + "</subtype></" + category + ">";
            music += note.formatted((i == 0 ? span : i == 1 ? end : "") + mark);
        }
        music += "</voice></Measure></Staff></Score></museScore>";
        String[] families = {"slur", "dynamics", "hairpin", "accent", "staccato", "mordent", "turn", "golpe", "fermata"};
        for (String profile : List.of("Simple", "Common")) {
            var style = new StringBuilder();
            for (String family : families)
                style.append("<").append(family).append("ShowTab").append(profile).append(">0</")
                        .append(family).append("ShowTab").append(profile).append(">");
            for (String preset : List.of("tab4StrSimple", "tab6StrSimple", "tab8StrSimple", "tab6StrCommon", "tab6StrAdvanced", "customSimple")) {
                for (int stemless = 0; stemless < 2; stemless++) {
                    String xml = header.formatted(style, "tablature", preset, stemless, "TAB") + music;
                    boolean hidden = preset.matches("tab[4-8]StrSimple") == profile.equals("Simple");
                    Scene scene = render(file, xml);
                    var marks = find(scene, Glyph.class).stream().map(Glyph::code).toList();
                    List<Integer> controlled = List.of(0xe4a0, 0xe4a2, 0xe4ac, 0xe56d, 0xe567, 0xe842, 0xe4c0);
                    if (controlled.stream().anyMatch(code -> marks.contains(code) == hidden)
                            || !marks.containsAll(List.of(0xe4a4, 0xe614))
                            || (find(scene, Curve.class).stream().noneMatch(c -> c.kind() == CurveKind.SLUR)) != hidden
                            || find(scene, Hairpin.class).isEmpty() != hidden
                            || (find(scene, Label.class).stream().noneMatch(l -> l.mark() == Mark.DYNAMIC)) != hidden
                            || find(scene, TabNumber.class).size() != 8 || scene.anchors().size() != 8)
                        throw new AssertionError("TAB mark visibility family " + profile + " for " + preset);
                    var score = ScoreFiles.read(file);
                    long endpoints = score.staves().get(0).stream().flatMap(b -> b.events().stream())
                            .flatMap(e -> e.style().endpoints().stream()).filter(e -> e.kind() == CurveKind.SLUR).count();
                    if (endpoints != 2) throw new AssertionError("Hidden slur discarded its endpoints");
                }
            }
            Scene pitched = render(file, header.formatted(style, "pitched", "tab6StrSimple", 0, "G") + music);
            if (find(pitched, Curve.class).stream().noneMatch(c -> c.kind() == CurveKind.SLUR)
                    || find(pitched, Hairpin.class).isEmpty())
                throw new AssertionError("TAB style must not suppress standard notation");
        }
    }

    private static void tabWahVisibility(Path file) throws Exception {
        String header = "<museScore version='4.70'><Score><Style><wahShowTabCommon>0</wahShowTabCommon></Style>"
                + "<Part><Staff id='1'><StaffType group='%s'><name>tab6StrCommon</name><lines>6</lines></StaffType>"
                + "<defaultClef>%s</defaultClef></Staff></Part><Staff id='1'><Measure><voice>";
        String note = "<Chord><durationType>quarter</durationType><Articulation><subtype>%s</subtype></Articulation>"
                + "<Note><pitch>64</pitch><tpc>18</tpc><string>0</string><fret>0</fret></Note></Chord>";
        String body = "";
        for (String name : List.of("brassMuteOpen", "brassMuteClosed", "brassMuteHalfClosed", "guitarOpenPedal"))
            body += note.formatted(name);
        body += "</voice></Measure></Staff></Score></museScore>";
        var tab = find(render(file, header.formatted("tablature", "TAB") + body), Glyph.class).stream().map(Glyph::code).toList();
        if (tab.contains(0xe5e5) || tab.contains(0xe5e7) || !tab.containsAll(List.of(0xe5e6, 0xe83d)))
            throw new AssertionError("Native TAB wah visibility hides the paired mute signs only");
        var pitched = find(render(file, header.formatted("pitched", "G") + body), Glyph.class).stream().map(Glyph::code).toList();
        if (!pitched.containsAll(List.of(0xe5e5, 0xe5e6, 0xe5e7, 0xe83d)))
            throw new AssertionError("TAB wah settings must not hide standard notation");
    }

    private static void nativeTechniqueLines(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Style>%s</Style><Part><Staff id="1">
                <StaffType group="tablature"><name>tab6StrCommon</name><lines>6</lines></StaffType>
                <defaultClef>TAB</defaultClef></Staff></Part><Staff id="1"><Measure><voice>
                """;
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc>"
                + "<string>0</string><fret>0</fret></Note></Chord>";
        String opening = "<Spanner type='%s'><%s>%s</%s><next/></Spanner>";
        String closing = "<Spanner type='%s'><prev/></Spanner>";
        String footer = "</voice></Measure></Staff></Score></museScore>";
        String[] kinds = {"LetRing", "PalmMute", "Rasgueado", "HarmonicMark"};
        String[] labels = {"let ring", "P.M.", "rasg", ""};
        double[] offsets = {9.21, 9.005, -2.079, -1.426};
        for (int i = 0; i < kinds.length; i++) {
            String kind = kinds[i], label = labels[i];
            String start = opening.formatted(kind, kind, "", kind);
            String end = closing.formatted(kind);
            String music = start + note.repeat(3) + end + note + footer;
            Scene scene = render(file, header.formatted("") + music);
            var line = find(scene, ExtensionLine.class).get(0);
            var text = find(scene, Label.class).stream().filter(l -> l.mark() == Mark.EXTENSION).toList();
            var first = scene.anchors().get(0);
            var last = scene.anchors().get(3);
            if (line.below() != (i < 2) || Math.abs(line.y() - first.top() - offsets[i]) > .15
                    || Math.abs(line.endX() - last.headX() + 1.4) > .001
                    || line.line().width() != .11 || line.line().end().up() != .6 || line.line().end().down() != .6
                    || !line.start() || !line.end()
                    || !text.stream().map(l -> l.content().value()).toList().equals(label.isEmpty() ? List.of() : List.of(label)))
                throw new AssertionError("Native guitar instruction " + kind);
            String pref = Character.toLowerCase(kind.charAt(0)) + kind.substring(1);
            Scene hidden = render(file, header.formatted("<" + pref + "ShowTabCommon>0</" + pref + "ShowTabCommon>") + music);
            if (!find(hidden, ExtensionLine.class).isEmpty()
                    || find(hidden, Label.class).stream().anyMatch(l -> l.mark() == Mark.EXTENSION)
                    || hidden.anchors().size() != 4)
                throw new AssertionError("Hidden guitar instruction " + kind);
            String local = "<beginText>LOCAL</beginText><placement>above</placement><lineStyle>dotted</lineStyle>"
                    + "<lineWidth>0.25</lineWidth><endHookType>1</endHookType><endHookHeight>0.7</endHookHeight>";
            Scene authored = render(file, header.formatted("") + opening.formatted(kind, kind, local, kind)
                    + note.repeat(3) + end + note + footer);
            var authoredLine = find(authored, ExtensionLine.class).get(0);
            if (authoredLine.below() || authoredLine.line().width() != .25
                    || authoredLine.line().stroke().cap() != StrokePattern.Cap.ROUND
                    || authoredLine.line().end().up() != 0 || authoredLine.line().end().down() != .7
                    || find(authored, Label.class).stream().noneMatch(l -> l.content().value().equals("LOCAL")))
                throw new AssertionError("Authored guitar instruction " + kind);
            Scene shortSpan = render(file, header.formatted("") + start + note + end + note + footer);
            if (!label.isEmpty() && (!find(shortSpan, ExtensionLine.class).isEmpty()
                    || find(shortSpan, Label.class).stream().noneMatch(l -> l.content().value().equals(label))))
                throw new AssertionError("Short guitar instruction must retain its words " + kind);
        }
        String start = opening.formatted("LetRing", "LetRing", "<placement>above</placement>", "LetRing");
        String end = closing.formatted("LetRing");
        String body = note.repeat(3) + end + note + footer;
        Scene normal = render(file, header.formatted("") + start + body);
        Scene styled = render(file, header.formatted("<letRingMinDistance>1.4</letRingMinDistance><letRingText>TEST</letRingText>"
                + "<letRingLineWidth>0.2</letRingLineWidth><letRingFontSize>10</letRingFontSize>") + start + body);
        var changed = find(styled, ExtensionLine.class).get(0);
        if (changed.line().width() != .2 || find(styled, Label.class).stream().noneMatch(l -> l.content().value().equals("TEST")))
            throw new AssertionError("Native let ring score style");
        Scene shifted = render(file, header.formatted("") + start.replace("</LetRing>",
                "<Segment><offset x='.4' y='-3'/></Segment></LetRing>") + body);
        var prior = find(normal, ExtensionLine.class).get(0);
        var moved = find(shifted, ExtensionLine.class).get(0);
        if (Math.abs(moved.x() - prior.x() - .4) > .001 || Math.abs(moved.endX() - prior.endX() - .4) > .001
                || Math.abs(moved.y() - shifted.anchors().get(0).top() + 3) > .001)
            throw new AssertionError("Native guitar instruction segment offset");
        String allStarts = "", allEnds = "";
        for (String kind : kinds) {
            allStarts += opening.formatted(kind, kind, "", kind);
            allEnds += closing.formatted(kind);
        }
        Scene simultaneous = render(file, header.formatted("") + allStarts + note.repeat(3) + allEnds + note + footer);
        if (find(simultaneous, ExtensionLine.class).size() != kinds.length)
            throw new AssertionError("Different guitar instruction families must retain separate span identities");
    }

    private static void nativeVibrato(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Style>%s</Style><Part><Staff id="1">
                <StaffType group="tablature"><lines>6</lines></StaffType><defaultClef>TAB</defaultClef>
                </Staff></Part><Staff id="1"><Measure><voice>
                """;
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc>"
                + "<string>0</string><fret>0</fret></Note></Chord>";
        String opening = "<Spanner type='Vibrato'><Vibrato><subtype>%s</subtype>%s</Vibrato><next/></Spanner>";
        String closing = "<Spanner type='Vibrato'><prev/></Spanner>";
        String footer = "</voice></Measure></Staff></Score></museScore>";
        String[] names = {"guitarVibrato", "guitarVibratoWide", "vibratoSawtooth", "vibratoSawtoothWide"};
        int[] codes = {0xeab0, 0xeab1, 0xeabb, 0xeabc};
        int[] longCounts = {16, 12, 3, 2}, shortCounts = {4, 3, 1, 1};
        double[] advances = {.608, .820, 2.992, 4};
        for (int i = 0; i < names.length; i++) {
            for (int length : new int[]{1, 3}) {
                String xml = header.formatted("") + opening.formatted(names[i], "") + note.repeat(length)
                        + closing + note + footer;
                Scene scene = render(file, xml);
                final int code = codes[i];
                var glyphs = find(scene, Glyph.class).stream().filter(g -> g.code() == code)
                        .sorted(java.util.Comparator.comparingDouble(Glyph::x)).toList();
                if (glyphs.size() != (length == 1 ? shortCounts[i] : longCounts[i]))
                    throw new AssertionError("Native vibrato repeat count " + names[i] + ": " + glyphs.size());
                double top = scene.anchors().get(0).top();
                for (int j = 0; j < glyphs.size(); j++) {
                    var glyph = glyphs.get(j);
                    if (Math.abs(glyph.y() + glyph.reach(1) - top + 1.671) > .15
                            || Math.abs(glyph.x() - glyphs.get(0).x() - j * advances[i]) > .001)
                        throw new AssertionError("Native vibrato geometry " + names[i]);
                }
            }
        }
        String start = opening.formatted(names[0], "");
        String body = note.repeat(3) + closing + note + footer;
        Scene standard = render(file, header.formatted("") + start + body);
        Scene gap = render(file, header.formatted("<vibratoMinDistance>1.7</vibratoMinDistance>") + start + body);
        var original = find(standard, Glyph.class).stream().filter(g -> g.code() == codes[0]).findFirst().orElseThrow();
        var changed = find(gap, Glyph.class).stream().filter(g -> g.code() == codes[0]).findFirst().orElseThrow();
        double originalY = original.y() - standard.anchors().get(0).top();
        double changedY = changed.y() - gap.anchors().get(0).top();
        if (Math.abs(changedY - originalY + .7) > .001)
            throw new AssertionError("Native vibrato minimum distance");
        Scene below = render(file, header.formatted("<vibratoPlacement>1</vibratoPlacement>") + start + body);
        var low = find(below, Glyph.class).stream().filter(g -> g.code() == codes[0]).findFirst().orElseThrow();
        if (Math.abs(low.y() - low.reach(-1) - below.anchors().get(0).top() - 8.554) > .15)
            throw new AssertionError("Native vibrato below the TAB staff");
        for (String style : List.of("<vibratoPosAbove x='.4' y='-3'/>", "")) {
            String segment = style.isEmpty() ? "<Segment><offset x='.4' y='-3'/></Segment>" : "";
            Scene positioned = render(file, header.formatted(style) + opening.formatted(names[0],
                    segment + "<color r='20' g='80' b='160'/>") + body);
            var moved = find(positioned, Glyph.class).stream().filter(g -> g.code() == codes[0]).findFirst().orElseThrow();
            if (Math.abs(moved.x() - original.x() - .4) > .001
                    || Math.abs(moved.y() + moved.reach(1) - positioned.anchors().get(0).top() + 3) > .001
                    || moved.argb() != 0xff1450a0)
                throw new AssertionError("Native vibrato position and color");
        }
        Scene hidden = render(file, header.formatted("") + opening.formatted(names[0], "<visible>0</visible>") + body);
        if (find(hidden, Glyph.class).stream().anyMatch(g -> NativeVibrato.glyph(g.code()) != null))
            throw new AssertionError("Invisible native vibrato");
        String split = "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>";
        Scene continued = render(file, header.formatted("") + start + note.repeat(4) + split
                + note.repeat(3) + closing + note + footer);
        var waves = find(continued, Glyph.class).stream().filter(g -> NativeVibrato.glyph(g.code()) != null).toList();
        if (waves.stream().map(Glyph::y).distinct().count() != 2 || continued.anchors().size() != 8)
            throw new AssertionError("Native vibrato must continue across a system break");
    }

    private static void tabTremolos(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="tablature"><lines>6</lines><lineDistance>1.5</lineDistance>
                <stemsThrough>%d</stemsThrough><stemless>%d</stemless><minimStyle>%d</minimStyle>
                </StaffType><defaultClef>TAB</defaultClef></Staff></Part><Staff id="1">
                """;
        String measure = "<Measure><voice><TimeSig><sigN>%d</sigN><sigD>4</sigD></TimeSig>"
                + "<Chord><durationType>%s</durationType>"
                + "<TremoloSingleChord><subtype>r32</subtype></TremoloSingleChord>"
                + "<Note><pitch>64</pitch><tpc>18</tpc><string>0</string><fret>0</fret></Note></Chord></voice></Measure>";
        String music = measure.formatted(1, "quarter") + measure.formatted(2, "half") + measure.formatted(4, "whole");
        String end = "</Staff></Score></museScore>";
        for (int through = 0; through < 2; through++) for (int stemless = 0; stemless < 2; stemless++) {
            for (int minim = 0; minim < 3; minim++) {
                Scene scene = render(file, header.formatted(through, stemless, minim) + music + end);
                var strokes = find(scene, Beam.class).stream().filter(b -> b.stroke() == Stroke.TREMOLO).toList();
                if (strokes.size() != 9 || scene.anchors().size() != 3)
                    throw new AssertionError("TAB single tremolos retain all strokes and note anchors");
                double top = scene.anchors().get(0).top();
                double regular = through == 1 ? 3.7 : 9.95;
                double[] centers = {stemless == 1 ? 2.3 : regular,
                        stemless == 1 || minim == 0 ? 2.3 : regular, 2.3};
                for (int i = 0; i < centers.length; i++)
                    if (Math.abs(strokes.get(3 * i + 1).y() - top - centers[i]) > .16)
                        throw new AssertionError("TAB tremolo center follows stem or fret");
            }
        }
        Scene up = render(file, header.formatted(1, 0, 1) + music.replace("<Chord>", "<Chord><StemDirection>up</StemDirection>") + end);
        var marks = find(up, Beam.class).stream().filter(b -> b.stroke() == Stroke.TREMOLO).toList();
        if (marks.get(7).y() >= up.anchors().get(2).top())
            throw new AssertionError("TAB whole-note tremolo follows the printed stem side");
        Scene buzz = render(file, header.formatted(0, 1, 0) + music.replace("r32", "buzzroll") + end);
        if (find(buzz, Glyph.class).stream().filter(g -> g.code() == 0xe22a).count() != 3)
            throw new AssertionError("TAB buzzroll on stemless rhythms");
    }

    private static void tabAlternatingTremolos(Path file) throws Exception {
        String header = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="tablature"><lines>6</lines><lineDistance>1.5</lineDistance>
                <stemsThrough>%d</stemsThrough><stemless>%d</stemless><minimStyle>%d</minimStyle>
                </StaffType><defaultClef>TAB</defaultClef></Staff></Part><Staff id="1">
                """;
        String chord = "<Chord><durationType>%s</durationType><duration>%s</duration>%s"
                + "<Note><pitch>%d</pitch><tpc>%d</tpc><string>%d</string><fret>0</fret></Note></Chord>";
        String pair = "<TremoloTwoChord><subtype>c16</subtype></TremoloTwoChord>";
        String measure = "<Measure><voice><TimeSig><sigN>%d</sigN><sigD>4</sigD></TimeSig>%s</voice></Measure>";
        String music = measure.formatted(2, chord.formatted("half", "1/4", pair, 64, 18, 0)
                + chord.formatted("half", "1/4", "", 55, 15, 2))
                + measure.formatted(4, chord.formatted("whole", "1/2", pair, 64, 18, 0)
                + chord.formatted("whole", "1/2", "", 55, 15, 2));
        for (int through = 0; through < 2; through++) for (int stemless = 0; stemless < 2; stemless++) {
            for (int minim = 0; minim < 3; minim++) {
                Scene scene = render(file, header.formatted(through, stemless, minim) + music + "</Staff></Score></museScore>");
                var strokes = find(scene, Beam.class).stream().filter(b -> b.stroke() == Stroke.ALTERNATING).toList();
                long stems = find(scene, Line.class).stream().filter(Line::stem).count();
                long slashes = find(scene, Beam.class).stream().filter(b -> b.stroke() == Stroke.TAB_HALF).count();
                if (strokes.size() != 4 || scene.anchors().size() != 4
                        || stems != (stemless == 1 || minim == 0 ? 0 : 2)
                        || slashes != (stemless == 0 && minim == 2 ? 4 : 0))
                    throw new AssertionError("TAB alternating tremolo rhythm and minim style");
                if (find(scene, Beam.class).stream().anyMatch(b -> b.stroke() == Stroke.BEAM))
                    throw new AssertionError("TAB alternating tremolo must not add a regular beam");
                double baseline = scene.anchors().get(0).top() + (through == 0 && stemless == 0 ? 11.5 : 7.75);
                for (int i : new int[]{0, 2}) {
                    Beam outside = strokes.get(i), inside = strokes.get(i + 1);
                    if (outside.y() < baseline - .1 || outside.y() > baseline + .5
                            || Math.abs(outside.y() - inside.y() - .75) > .001 || Math.abs(outside.endY() - outside.y()) > .001)
                        throw new AssertionError("TAB paired tremolo position near stem tips");
                }
            }
        }
    }

    private static void tabLetRing(Path file) throws Exception {
        String score = """
                <museScore version="4.70"><Score><Part><Staff id="1"><StaffType group="tablature">
                <lines>6</lines><lineDistance>1.5</lineDistance><stemless>1</stemless></StaffType>
                <defaultClef>TAB</defaultClef></Staff></Part><Staff id="1"><Measure><voice>
                <Chord><durationType>whole</durationType><Note><pitch>%d</pitch><tpc>%d</tpc>
                <string>%d</string><fret>%d</fret><LaissezVib><up>%s</up></LaissezVib></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (int string : new int[]{0, 4}) for (int fret : new int[]{0, 10}) {
            int pitch = (string == 0 ? 64 : 45) + fret;
            int tpc = string == 0 ? (fret == 0 ? 18 : 16) : (fret == 0 ? 17 : 15);
            for (String side : List.of("auto", "up", "down")) {
                Scene scene = render(file, score.formatted(pitch, tpc, string, fret, side));
                var number = find(scene, TabNumber.class).get(0);
                var mark = find(scene, Curve.class).stream().filter(c -> c.kind() == CurveKind.LET_RING).findFirst().orElseThrow();
                int sign = side.equals("down") ? -1 : 1;
                if (Math.abs(mark.x() - number.x() - .1) > .001
                        || Math.abs(mark.endX() - mark.x() - 2) > .001
                        || sign * (number.centerY() - mark.y()) < number.halfHeight() + .08
                        || sign * mark.leftLift() >= 0)
                    throw new AssertionError("TAB let-ring must clear its fret and preserve its requested direction");
            }
        }
    }

    private static List<Glyph> rhythmSigns(Scene scene) {
        return find(scene, Glyph.class).stream().filter(g -> TabDurations.sign(g.code())).toList();
    }

    private static void tabRhythm(Path file) throws Exception {
        String score = Files.readString(Path.of("examples/tab-rhythm.mscx"));
        Scene scene = render(file, score);
        var signs = rhythmSigns(scene);
        if (!signs.stream().map(Glyph::code).toList().equals(List.of(0xeca5, 0xeca5, 0xecb7, 0xeca7, 0xeca7, 0xeca5, 0xeca3))
                || find(scene, Glyph.class).stream().anyMatch(Glyph::rest)
                || find(scene, Line.class).stream().anyMatch(Line::stem)
                || scene.anchors().size() != 9 || find(scene, TabNumber.class).size() != 8)
            throw new AssertionError("Independent TAB rhythm signs for chord attacks, changed values, dots and rests");
        double top = scene.anchors().get(0).top();
        if (Math.abs(signs.get(3).y() + signs.get(3).reach(1) - top + .97) > .01
                || Math.abs(signs.get(4).y() - signs.get(3).y() - 2) > .01)
            throw new AssertionError("Rest sign belongs two spaces below the rhythm row");
        String system = score.replace("<symbolRepeat>0", "<symbolRepeat>1");
        if (rhythmSigns(render(file, system)).size() != 7
                || rhythmSigns(render(file, system.replaceFirst("</Measure>",
                        "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>"))).size() != 8
                || rhythmSigns(render(file, score.replace("<symbolRepeat>0", "<symbolRepeat>2"))).size() != 8
                || rhythmSigns(render(file, score.replace("<symbolRepeat>0", "<symbolRepeat>3"))).size() != 9)
            throw new AssertionError("TAB rhythm repeats at the requested system, measure, or attack");
        var smaller = rhythmSigns(render(file, score.replace("<durationFontSize>15", "<durationFontSize>9")
                .replace("<durationFontY>0", "<durationFontY>.5"))).get(0);
        if (Math.abs(smaller.scale() / signs.get(0).scale() - .6) > .001
                || Math.abs(smaller.y() + smaller.reach(1) - top + .47) > .01)
            throw new AssertionError("Duration font size and vertical offset");
        Scene disabled = render(file, score.replace("<durations>1", "<durations>0"));
        if (!rhythmSigns(disabled).isEmpty() || find(disabled, Glyph.class).stream().noneMatch(Glyph::rest))
            throw new AssertionError("Disabled rhythm signs retain the ordinary rest");
    }

    private static void tabLongRhythm(Path file) throws Exception {
        String source = Files.readString(Path.of("examples/tab-rhythm.mscx")).split("<Measure>", 2)[0];
        String measure = """
                <Measure><voice><TimeSig><sigN>%d</sigN><sigD>4</sigD></TimeSig>
                <Chord><durationType>%s</durationType><Note><pitch>64</pitch><tpc>18</tpc>
                <string>0</string><fret>0</fret>%s</Note></Chord></voice></Measure>
                """;
        String whole = measure.formatted(4, "whole", "");
        String breve = measure.formatted(8, "breve", "");
        String longa = measure.formatted(16, "long", "");
        String maxima = measure.formatted(32, "maxima", "");
        String end = "</Staff></Score></museScore>";
        Scene sequence = render(file, source + whole + breve + whole + longa + breve + whole + maxima + end);
        var signs = rhythmSigns(sequence);
        if (!signs.stream().map(Glyph::code).toList().equals(
                List.of(0xeca2, 0xeca1, 0xeca2, 0xeca1, 0xeca1, 0xeca2, 0xeca1))
                || Math.abs(signs.get(6).scale() / signs.get(1).scale() - 2) > .001)
            throw new AssertionError("Longer written values have distinct rhythm signs");
        if (find(sequence, Line.class).stream().filter(l -> l.x() == l.endX()
                && l.y() - l.endY() > 1.6 && l.y() - l.endY() < 2.0).count() != 2)
            throw new AssertionError("Independent longa and maxima signs carry upright extensions");
        String overridden = measure.formatted(4, "whole", "<headType>breve</headType>")
                + measure.formatted(4, "whole", "<headType>quarter</headType>")
                + measure.formatted(8, "breve", "<headType>whole</headType>");
        var forced = rhythmSigns(render(file, source + overridden + end));
        if (!forced.stream().map(Glyph::code).toList().equals(List.of(0xeca2, 0xeca1)))
            throw new AssertionError("Visual head overrides must not alter written TAB rhythm or repetition");
        String xml = """
                <score-partwise><part><measure><note>
                <pitch><step>C</step><octave>4</octave></pitch><duration>8</duration><type>breve</type>
                <notehead filled="yes">normal</notehead></note></measure></part></score-partwise>
                """;
        Files.writeString(file, xml);
        Event event = ScoreFiles.read(file).staves().get(0).get(0).events().get(0);
        if (event.style().headType() != HeadType.FILLED || event.style().writtenType() != HeadType.BREVE
                || event.asSlash(true, 2, false).style().writtenType() != HeadType.BREVE)
            throw new AssertionError("MusicXML and derived events retain independently authored rhythm");
    }

    private static void historicalTabRhythm(Path file) throws Exception {
        String score = Files.readString(Path.of("examples/tab-rhythm.mscx"))
                .replace("<symbolRepeat>0", "<symbolRepeat>3");
        Scene french = render(file, score.replace("MuseScore Tab Modern", "MuseScore Tab French"));
        var heads = find(french, Glyph.class).stream().filter(g -> g.code() == 0xe93d || g.code() == 0xe962).toList();
        if (heads.size() != 8 || heads.stream().filter(g -> g.code() == 0xe962).count() != 1
                || find(french, Glyph.class).stream().filter(g -> g.code() == 0xe941).count() != 3
                || find(french, Glyph.class).stream().noneMatch(g -> g.code() == 0xe938))
            throw new AssertionError("French duration signs use mensural diamonds, flags and diamond dots");
        var rest = heads.get(5);
        var attack = heads.get(4);
        if (Math.abs(rest.y() - attack.y() - 2) > .001)
            throw new AssertionError("Historical rest duration row remains two spaces below the attacks");
        Scene italian = render(file, score.replace("MuseScore Tab Modern", "MuseScore Tab Italian"));
        var marks = find(italian, Line.class).stream()
                .filter(l -> l.role() == LineRole.PLAIN && l.thickness() == .14).toList();
        if (marks.stream().filter(l -> l.x() == l.endX()).count() != 8
                || marks.stream().filter(l -> l.x() != l.endX()).count() != 18
                || find(italian, Glyph.class).stream().noneMatch(g -> g.code() == 0xe938))
            throw new AssertionError("Italian rhythm signs use detached flag strokes and diamond dots");
        Scene fallback = render(file, score.replace("MuseScore Tab Modern", "Unknown duration font"));
        if (rhythmSigns(fallback).size() != 9)
            throw new AssertionError("Unknown duration font continues with the default modern style");
    }

    private static void nativeTabProfileChange(Path file) throws Exception {
        String score = Files.readString(Path.of("examples/tab-rhythm.mscx"));
        String change = """
                <StaffTypeChange><StaffType group="tablature">
                  <lines>4</lines><lineDistance>2</lineDistance><onLines>0</onLines><useNumbers>0</useNumbers>
                  <stemless>1</stemless><durations>1</durations>
                  <durationFontName>MuseScore Tab Italian</durationFontName><durationFontSize>15</durationFontSize>
                </StaffType></StaffTypeChange>
                """;
        int second = score.lastIndexOf("<Measure>") + "<Measure>".length();
        Scene scene = render(file, score.substring(0, second) + change + score.substring(second));
        var bars = ScoreFiles.read(file).staves().get(0);
        if (bars.get(0).lines() != 6 || bars.get(1).lines() != 4 || bars.get(1).ruleSpacing() != 2
                || bars.get(1).tabStyle().numbers() || bars.get(1).tabStyle().onLines()
                || bars.get(1).tabStyle().durations().face() != TabStyle.DurationFace.ITALIAN)
            throw new AssertionError("Measure-level staff profile carries the changed TAB geometry and notation");
        var rules = find(scene, Line.class).stream().filter(l -> l.role() == LineRole.STAFF).toList();
        if (rules.size() != 10 || rules.get(5).endX() != rules.get(6).x()
                || rules.get(0).y() != rules.get(6).y()
                || rules.get(1).y() - rules.get(0).y() != 1.5
                || rules.get(7).y() - rules.get(6).y() != 2)
            throw new AssertionError("String course changes at the barline in the same system");
        if (!find(scene, TabNumber.class).stream().map(TabNumber::text).toList()
                .equals(List.of("0", "0", "1", "3", "0", "b", "a", "d")))
            throw new AssertionError("Changed TAB profile applies to later fret notation");
        var lines = find(scene, Line.class).stream().filter(l -> l.role() == LineRole.PLAIN && l.x() == l.endX()).toList();
        if (lines.stream().noneMatch(l -> l.x() == rules.get(5).endX() && Math.abs(l.y() - l.endY()) == 7.5)
                || lines.stream().noneMatch(l -> l.x() > rules.get(6).x() && Math.abs(l.y() - l.endY()) == 6))
            throw new AssertionError("Each closing barline spans the corresponding staff profile");
    }

    private static void deadNotes(Path file) throws Exception {
        String source = Files.readString(Path.of("examples/lettered-tab.mscx"))
                .replace("<fret>0", "<dead>1</dead><head>normal</head><fret>0")
                .replace("<fret>1</fret>", "<head>cross</head><fret>1</fret>")
                .replace("<fret>10", "<ghost>1</ghost><dead>1</dead><fret>10");
        var labels = find(render(file, source), TabNumber.class);
        if (!labels.stream().map(TabNumber::text).toList().equals(List.of("a", "X", "(X)"))
                || labels.get(2).fret() != 10)
            throw new AssertionError("Preserve the original fret and the last authored head or dead flag");
        var moved = ScaledObstacles.collect(List.of(new Scaled(0, 0, .7, List.of(labels.get(2)))));
        StaffShift.move(moved, new java.util.ArrayList<>(), 2);
        if (!(moved.get(0) instanceof TabNumber tab) || !tab.text().equals("(X)") || tab.fret() != 10)
            throw new AssertionError("Retain dead notes when moving a scaled staff");

        String xml = """
                <score-partwise><part><measure><attributes><clef><sign>TAB</sign></clef></attributes>
                  <note><pitch><step>E</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type>
                    <notehead>x</notehead><notations><technical><string>1</string><fret>12</fret></technical></notations>
                  </note>
                </measure></part></score-partwise>
                """;
        var number = find(render(file, xml), TabNumber.class).get(0);
        if (!number.text().equals("X") || number.fret() != 12
                || !find(render(file, xml.replace(">x<", ">cross<")), TabNumber.class).get(0).text().equals("12"))
            throw new AssertionError("Only X noteheads mute a MusicXML fret");
    }

    private static void halfNotes(Path file) throws Exception {
        String source = """
                <museScore version="4.70"><Score>
                  <Part><Staff id="1"><StaffType group="tablature">
                    <lines>6</lines><lineDistance>1.5</lineDistance><stemsThrough>%d</stemsThrough>
                    <minimStyle>%d</minimStyle>
                  </StaffType><defaultClef>TAB</defaultClef></Staff></Part>
                  <Staff id="1"><Measure><voice>
                    <Chord><durationType>half</durationType><dots>1</dots>
                      <Note><pitch>64</pitch><tpc>18</tpc><string>0</string><fret>0</fret></Note>
                    </Chord>
                    <Rest><durationType>quarter</durationType></Rest>
                  </voice></Measure></Staff>
                </Score></museScore>
                """;
        for (int through : List.of(0, 1)) {
            Scene hidden = render(file, source.formatted(through, 0));
            if (find(hidden, Line.class).stream().anyMatch(Line::stem) || find(hidden, TabNumber.class).size() != 1)
                throw new AssertionError("Omit the half-note stem, not the fret");
            Scene shortStem = render(file, source.formatted(through, 1));
            var stem = find(shortStem, Line.class).stream().filter(Line::stem).findFirst().orElseThrow();
            var dot = find(shortStem, Glyph.class).stream().filter(g -> g.code() == 0xe1e7).findFirst().orElseThrow();
            double top = shortStem.anchors().get(0).top();
            if (Math.abs(stem.y() - top - (through == 0 ? 10 : 1.05)) > .001
                    || Math.abs(stem.endY() - top - (through == 0 ? 11.5 : 5.25)) > .001
                    || Math.abs(dot.y() - top - (through == 0 ? 10.6 : -.75)) > .001)
                throw new AssertionError("TAB half-note stem or dot on wrong row");

            Scene slashed = render(file, source.formatted(through, 2));
            var cuts = find(slashed, Beam.class).stream().filter(b -> b.stroke() == Stroke.TAB_HALF).toList();
            top = slashed.anchors().get(0).top();
            if (cuts.size() != 2 || Math.abs(cuts.get(0).top() - top - (through == 0 ? 9 : 2.75)) > .001
                    || Math.abs(cuts.get(1).top() - cuts.get(0).top() - .8) > .001)
                throw new AssertionError("TAB half-note slashes need two parallel strokes");
        }
    }

    private static void nativeTremoloBar(Path file) throws Exception {
        String source = Files.readString(Path.of("examples/lettered-tab.mscx"));
        String points = "<point time='0' pitch='0'/><point time='30' pitch='-100'/><point time='60' pitch='0'/>";
        String graph = "<TremoloBar>%s" + points + "</TremoloBar>";
        String template = source.replaceFirst("<Chord>", "%s<Chord>");
        Scene scene = render(file, template.formatted(graph.formatted("")));
        var stroke = find(scene, TremoloBarStroke.class).get(0);
        var anchor = scene.anchors().get(0);
        double advance = 30 * 25.4 / (1200 * 1.75);
        if (Math.abs(stroke.x() - anchor.x() + .65) > 1e-8
                || Math.abs(stroke.y() - anchor.top() + 3) > 1e-8
                || Math.abs(stroke.graph().points().get(1).x() - advance) > 1e-8
                || stroke.graph().points().get(1).y() != 2 || stroke.graph().width() != .12)
            throw new AssertionError("Whammy bar contour must retain native timing and pitch coordinates");
        String appearance = "<offset x='.4' y='-.6'/><color r='30' g='90' b='160'/><lineWidth>.3</lineWidth><mag>2</mag>";
        Scene styled = render(file, template.formatted(graph.formatted(appearance)));
        var authored = find(styled, TremoloBarStroke.class).get(0);
        String svg = Svg.render(styled, new byte[0]);
        if (Math.abs(authored.x() - styled.anchors().get(0).x() + .25) > 1e-8
                || Math.abs(authored.y() - styled.anchors().get(0).top() + 3.6) > 1e-8
                || authored.graph().width() != .3 || authored.graph().argb() != 0xff1e5aa0
                || Math.abs(authored.graph().points().get(1).x() - advance * 2) > 1e-8
                || !svg.contains("class='TremoloBar'") || !svg.contains("stroke-linejoin='round' stroke-linecap='round'"))
            throw new AssertionError("Whammy bar appearance and round stroked polyline");
        if (!find(render(file, template.formatted(graph.formatted("<visible>0</visible>"))), TremoloBarStroke.class).isEmpty())
            throw new AssertionError("Hidden native whammy bar");
        String small = template.formatted(graph.formatted("")).replace("<Score>", "<Score><Style><Spatium>1.25</Spatium></Style>");
        var size = find(render(file, small), TremoloBarStroke.class).get(0).graph();
        if (Math.abs(size.points().get(1).x() - 30 * 25.4 / (1200 * 1.25)) > 1e-8)
            throw new AssertionError("Native whammy bar timing uses physical coordinates");
        String cue = template.formatted(graph.formatted("")).replace("<StaffType group=\"tablature\">",
                "<StaffType group=\"tablature\"><small>1</small>");
        Scene cueScene = render(file, cue);
        double factor = cueScene.anchors().get(0).staffScale();
        var cueGraph = find(cueScene, TremoloBarStroke.class).get(0).graph();
        if (Math.abs(factor - .7) > 1e-8 || Math.abs(cueGraph.points().get(1).x() * factor - advance) > 1e-8)
            throw new AssertionError("Small staves retain the physical horizontal graph width");
    }

    private static void nativePlayingTechnique(Path file) throws Exception {
        String score = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Style><staffTextFontSize>15</staffTextFontSize><staffTextFontStyle>3</staffTextFontStyle>
                <staffTextPosAbove x=".5" y="-3"/></Style><Part><Staff/></Part><Staff><Measure><voice>
                <%s><text>pizz.</text><color r="30" g="90" b="160"/>%s</%s>
                <Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String style = "<offset x='.4' y='-.6'/>";
        var staff = find(render(file, score.formatted("StaffText", style, "StaffText")), Label.class)
                .stream().filter(l -> l.mark() == Mark.WORDS).findFirst().orElseThrow();
        var play = find(render(file, score.formatted("PlayTechAnnotation", style, "PlayTechAnnotation")), Label.class)
                .stream().filter(l -> l.mark() == Mark.PLAY_TECHNIQUE).findFirst().orElseThrow();
        if (!play.content().equals(staff.content()) || !play.style().equals(staff.style())
                || play.x() != staff.x() || play.y() != staff.y() || play.style().argb() != 0xff1e5aa0)
            throw new AssertionError("Native playing-technique labels must share staff-text typography and placement");
        if (find(render(file, score.formatted("PlayTechAnnotation", "<visible>0</visible>", "PlayTechAnnotation")), Label.class)
                .stream().anyMatch(l -> l.mark() == Mark.PLAY_TECHNIQUE))
            throw new AssertionError("Hidden playing-technique text");
        if (find(render(file, score.formatted("PlayTechAnnotation", "<playTechType>2</playTechType>", "PlayTechAnnotation")
                .replace("<text>pizz.</text>", "")), Label.class).stream().anyMatch(l -> l.mark() == Mark.PLAY_TECHNIQUE))
            throw new AssertionError("Playback-only playing technique should have no printed text");
    }

    private static void nativeStringTunings(Path file) throws Exception {
        String source = Files.readString(Path.of("examples/lettered-tab.mscx")).replaceFirst("<Chord>", "%s<Chord>");
        String data = "<StringData><frets>24</frets><string>38</string><string>45</string><string>50</string>"
                + "<string>55</string><string>59</string><string>66</string></StringData>";
        String tuning = "<StringTunings><visibleStrings>%s</visibleStrings>" + data + "%s</StringTunings>";
        var scene = render(file, source.formatted(tuning.formatted("0,1,2,3,4,5", "")));
        var label = find(scene, Label.class).stream().filter(l -> l.mark() == Mark.STRING_TUNINGS).findFirst().orElseThrow();
        String[] rows = label.value().split("\n");
        if (rows.length != 3 || rows[0].split("\t").length != 2 || !rows[0].contains("F\u266f")
                || !rows[2].contains("D\u266e") || !rows[0].startsWith("\ue834") || !rows[2].contains("\ue839"))
            throw new AssertionError("Tuning diagram must retain the string numbers, pitches and column order");
        double staffLeft = find(scene, Line.class).stream().filter(l -> l.role() == LineRole.STAFF)
                .mapToDouble(Line::x).min().orElseThrow();
        if (Math.abs(label.x() - staffLeft - 1) > 1e-8)
            throw new AssertionError("Native tuning diagram belongs at the opening of its bar");
        var styled = render(file, source.formatted(tuning.formatted("0,5", "<size>15</size><color r='30' g='90' b='160'/>"
                + "<offset x='.4' y='-.6'/>")));
        var subset = find(styled, Label.class).stream().filter(l -> l.mark() == Mark.STRING_TUNINGS).findFirst().orElseThrow();
        if (subset.value().contains("\t") || subset.value().split("\n").length != 2 || subset.style().size() != 3
                || subset.style().argb() != 0xff1e5aa0 || Math.abs(subset.x() - staffLeft - 1.4) > 1e-8)
            throw new AssertionError("Native tuning selection and authored appearance");
        var empty = render(file, source.formatted(tuning.formatted("", "")));
        if (!Svg.render(empty, new byte[0]).contains("class='StringTunings'"))
            throw new AssertionError("Empty native tuning annotation needs the tuning-fork sign");
        if (find(render(file, source.formatted(tuning.formatted("0,5", "<visible>0</visible>"))), Label.class)
                .stream().anyMatch(l -> l.mark() == Mark.STRING_TUNINGS))
            throw new AssertionError("Hidden tuning annotation");
    }

    static void run(Path file) throws Exception {
        nativeTabStyle(file);
        nativePlayingTechnique(file);
        nativeStringTunings(file);
        nativeTremoloBar(file);
        fretFonts(file);
        fretFamilies(file);
        fretGaps(file);
        tabFingering(file);
        tabRhythm(file);
        tabLongRhythm(file);
        historicalTabRhythm(file);
        nativeTabProfileChange(file);
        tabTies(file);
        tabDottedValues(file);
        tabDotAppearance(file);
        tabArticulations(file);
        tabVisibility(file);
        tabWahVisibility(file);
        nativeTechniqueLines(file);
        nativeVibrato(file);
        tabTremolos(file);
        tabAlternatingTremolos(file);
        tabLetRing(file);
        halfNotes(file);
        deadNotes(file);
        String xml = "<score-partwise><part><measure><attributes><clef><sign>TAB</sign></clef>"
                + "<staff-details><staff-lines>6</staff-lines></staff-details></attributes>%s</measure></part></score-partwise>";
        String note = """
                <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notations>%s<technical><string>1</string><fret>%d</fret>%s</technical></notations></note>
                """;
        String first = note.formatted("<slur type='start' placement='below'/>", 0, "<hammer-on type='start' number='2'/>");
        String middle = note.formatted("<slur type='stop'/>", 2,
                "<hammer-on type='stop' number='2'/><pull-off type='start'>PO</pull-off>");
        String last = note.formatted("", 0, "<pull-off type='stop'/><open-string/>");
        for (boolean split : List.of(false, true)) {
            String boundary = split ? "</measure><measure><print new-system='yes'/>" : "";
            Scene scene = render(file, xml.formatted(first + boundary + middle + last));
            var labels = find(scene, Label.class).stream().filter(l -> l.mark() == Mark.LEGATO).toList();
            var curves = find(scene, Curve.class);
            if (split && curves.get(0).endY() <= scene.anchors().get(0).top() + 7.5)
                throw new AssertionError("Continuation must clear all six strings");
            if (curves.size() != (split ? 3 : 2)
                    || !labels.stream().map(Label::value).toList().equals(List.of("H", "PO"))
                    || labels.get(0).y() <= scene.anchors().get(0).top() + 7.5
                    || labels.get(1).y() >= scene.anchors().get(1).top()
                    || find(scene, Glyph.class).stream().noneMatch(g -> g.code() == 0xe614))
                throw new AssertionError("Technical slur, continuation or open string");
        }

        String rise = "<bend><bend-alter>2</bend-alter></bend>";
        String drop = "<bend><bend-alter>2</bend-alter><release/></bend>";
        String nativeScore = """
                <museScore><Score><Part><Staff id="1"><StaffType group="tablature">
                  <lines>6</lines></StaffType></Staff></Part><Staff><Measure><voice>
                  <Chord><durationType>quarter</durationType><Note><pitch>76</pitch><string>0</string><fret>12</fret>
                    <Bend><point time="0" pitch="0"/><point time="20" pitch="100"/>
                      <point time="40" pitch="100"/><point time="60" pitch="0"/></Bend>
                  </Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        String signedDrop = drop.replace(">2<", ">-2<");
        for (String input : List.of(nativeScore, xml.formatted(note.formatted("", 12, rise + drop)),
                xml.formatted(note.formatted("", 12, rise + signedDrop)))) {
            Scene scene = render(file, input);
            var strokes = find(scene, BendStroke.class);
            boolean legacy = input.equals(nativeScore);
            int finalStroke = legacy ? 2 : 1;
            if (strokes.size() != finalStroke + 1 || !strokes.get(0).label().equals("full")
                    || strokes.get(0).endY() >= strokes.get(0).y()
                    || strokes.get(0).x() <= scene.anchors().get(0).x() + .9
                    || strokes.get(0).endY() != strokes.get(1).y())
                throw new AssertionError("Bend and release");
            if (legacy) {
                var hold = strokes.get(1);
                if (hold.y() != hold.endY() || hold.endY() != strokes.get(finalStroke).y()
                        || Math.abs(hold.endX() - hold.x() - 1) > 1e-6
                        || Math.abs(strokes.get(finalStroke).endY() - scene.anchors().get(0).y() - 1) > 1e-6)
                    throw new AssertionError("Legacy bend plateau and release");
            } else if (strokes.get(finalStroke).endY() != strokes.get(0).y()) throw new AssertionError("MusicXML bend release");
        }
        Scene legacy = render(file, nativeScore);
        String legacyStyled = nativeScore.replace("<Bend>", "<Bend><color r='30' g='90' b='160'/><offset x='.4' y='-.6'/>");
        Scene legacyEdited = render(file, legacyStyled);
        var originalLegacy = find(legacy, BendStroke.class);
        var styledLegacy = find(legacyEdited, BendStroke.class);
        double legacyShift = legacyEdited.anchors().get(0).top() - legacy.anchors().get(0).top();
        double anchorShift = legacyEdited.anchors().get(0).headX() - legacy.anchors().get(0).headX();
        for (int i = 0; i < originalLegacy.size(); i++) {
            var a = originalLegacy.get(i);
            var b = styledLegacy.get(i);
            bendDelta(a, b, legacyShift, .4 + anchorShift, -.6, .4 + anchorShift, -.6);
            if (!b.appearance().legacy() || b.appearance().argb() != 0xff1e5aa0
                    || b.appearance().caption().argb() != 0xff1e5aa0 || b.appearance().width() != .15
                    || b.appearance().arrowWidth() != .5 || b.appearance().arrowHeight() != .5)
                throw new AssertionError("Legacy bend appearance and translation");
        }
        String legacyStyle = "<Style><bendLineWidth>.3</bendLineWidth><bendArrowWidth>1.2</bendArrowWidth>"
                + "<bendFontSize>14</bendFontSize><bendFontFace>DejaVu Sans</bendFontFace><bendFontStyle>1</bendFontStyle></Style>";
        Scene legacyGlobal = render(file, nativeScore.replace("<Score>", "<Score>" + legacyStyle));
        var legacyAppearance = find(legacyGlobal, BendStroke.class).get(0).appearance();
        if (legacyAppearance.width() != .3 || legacyAppearance.arrowWidth() != 1.2 || legacyAppearance.arrowHeight() != 1.2
                || legacyAppearance.caption().size() != 2.8 || !legacyAppearance.caption().bold()
                || !legacyAppearance.caption().families().equals(List.of("DejaVu Sans")))
            throw new AssertionError("Legacy bend source stroke, square arrow and font style");
        String angle = "<bend shape='angled'><bend-alter>2</bend-alter></bend>";
        Scene plainAngle = render(file, xml.formatted(note.formatted("", 12, angle)));
        String authoredAngle = angle.replace("shape='angled'", "shape='angled' color='#1E5AA0' font-family='DejaVu Sans' "
                + "font-size='14' font-weight='bold' relative-x='5' relative-y='8'");
        Scene styledAngle = render(file, xml.formatted(note.formatted("", 12, authoredAngle)));
        var plainStroke = find(plainAngle, BendStroke.class).get(0);
        var styledStroke = find(styledAngle, BendStroke.class).get(0);
        double angleShift = styledAngle.anchors().get(0).top() - plainAngle.anchors().get(0).top();
        double angleAnchorShift = styledAngle.anchors().get(0).headX() - plainAngle.anchors().get(0).headX();
        bendDelta(plainStroke, styledStroke, angleShift, .5 + angleAnchorShift, -.8, .5 + angleAnchorShift, -.8);
        if (!styledStroke.angled() || styledStroke.arrowDirection() != 0 || styledStroke.appearance().argb() != 0xff1e5aa0
                || styledStroke.appearance().caption().size() != 2.8 || !styledStroke.appearance().caption().bold()
                || !styledStroke.appearance().caption().families().equals(List.of("DejaVu Sans")))
            throw new AssertionError("MusicXML authored bend appearance and angled geometry");
        String dip = "<bend><bend-alter>-1</bend-alter><with-bar placement='above' color='#1E5AA0'>dip</with-bar></bend>";
        String scoop = "<bend><bend-alter>1</bend-alter><with-bar>scoop</with-bar></bend>";
        Scene bar = render(file, xml.formatted(note.formatted("", 12, dip) + note.formatted("", 12, scoop)));
        if (!find(bar, BendStroke.class).isEmpty()
                || find(bar, Glyph.class).stream().noneMatch(g -> g.code() == 0xe831 && g.argb() == 0xff1e5aa0)
                || find(bar, Glyph.class).stream().noneMatch(g -> g.code() == 0xe830))
            throw new AssertionError("MusicXML whammy-bar symbols use their authored SMuFL glyphs");
        String customBar = "<bend><bend-alter>1</bend-alter><with-bar font-size='10'>w/bar</with-bar></bend>";
        Scene barText = render(file, xml.formatted(note.formatted("", 12, customBar)));
        if (find(barText, BendStroke.class).size() != 1 || find(barText, Label.class).stream()
                .noneMatch(label -> label.value().equals("w/bar") && label.style().size() == 2))
            throw new AssertionError("MusicXML custom whammy-bar text");
        String wide = "<bend font-size='24' relative-x='-40'><bend-alter>2</bend-alter></bend>";
        Scene wideBend = render(file, xml.formatted(note.formatted("", 12, "") + note.formatted("", 12, wide)
                + note.formatted("", 12, "")));
        var wideStroke = find(wideBend, BendStroke.class).get(0);
        var wideAnchors = wideBend.anchors();
        if (wideStroke.left() <= wideAnchors.get(0).headX() + .6 || wideStroke.right() >= wideAnchors.get(2).headX() - .6
                || Math.abs(wideStroke.x() - wideAnchors.get(1).headX() - BendLayout.tabInset(12) + 4) > 1e-6)
            throw new AssertionError("Authored local bend position and caption preserve both neighboring note clearances");
        var wideNote = ScoreFiles.read(file).staves().get(0).get(0).events().get(1);
        if (BendLayout.reserve(wideNote, true, 0).before() < 4)
            throw new AssertionError("Local bend reach includes a large caption at a negative offset");
        String denseBend = "<bend font-size='18' relative-x='-20'><bend-alter>2</bend-alter></bend>";
        String denseNote = note.formatted("", 12, denseBend).replace("<type>quarter</type>", "<type>16th</type>");
        String denseXml = xml.replace("<attributes>", "<attributes><divisions>4</divisions>").formatted(denseNote.repeat(16));
        Files.writeString(file, denseXml);
        var denseScore = ScoreFiles.read(file);
        var dense = find(Layout.prepare(denseScore, denseScore.paper()).pages().get(0).scene(), BendStroke.class);
        if (dense.size() != 16) throw new AssertionError("Dense authored local bends remain printable");
        for (int i = 1; i < dense.size(); i++)
            if (dense.get(i).left() - dense.get(i - 1).right() < .05)
                throw new AssertionError("Dense authored bend labels retain adjacent ink clearance");
        String pre = "<bend><bend-alter>1</bend-alter><pre-bend/></bend>";
        for (String source : List.of(pre, pre.replace(">1<", ">-1<"))) {
            var strokes = find(render(file, xml.formatted(note.formatted("", 2, source))), BendStroke.class);
            if (strokes.size() != 2 || !strokes.get(0).label().equals("1/2")
                    || strokes.get(0).x() != strokes.get(0).endX() || strokes.get(1).y() != strokes.get(1).endY())
                throw new AssertionError("Pre-bend and hold");
        }
        String partialRelease = "<bend><bend-alter>-0.5</bend-alter><release/></bend>";
        Files.writeString(file, xml.formatted(note.formatted("", 12, rise + partialRelease)));
        var partialBend = ScoreFiles.read(file).staves().get(0).get(0).events().get(0).style().bend();
        if (!partialBend.levels().equals(List.of(0.0, 2.0, 1.5)))
            throw new AssertionError("MusicXML signed microtonal release");
        nativeBends(file);
    }

    private static void nativeBends(Path file) throws Exception {
        String score = """
                <museScore version="4.70"><Score><Part><Staff id="1"><StaffType group="tablature">
                <lines>6</lines></StaffType></Staff></Part><Staff id="1"><Measure><voice>
                %s%s%s%s</voice></Measure></Staff></Score></museScore>
                """;
        String note = """
                <Chord><durationType>quarter</durationType><Note><pitch>%d</pitch>
                <string>0</string><fret>3</fret>%s</Note></Chord>
                """;
        String start = "<Spanner type='GuitarBend'><GuitarBend><guitarBendType>0</guitarBendType>"
                + "</GuitarBend><next><location/></next></Spanner>";
        String stop = "<Spanner type='GuitarBend'><prev><location/></prev></Spanner>";
        String first = note.formatted(67, start);
        String peak = note.formatted(69, stop + start);
        String partial = note.formatted(68, stop + start);
        String last = note.formatted(67, stop);
        Scene tab = render(file, score.formatted(first, peak, partial, last));
        var bends = find(tab, BendStroke.class);
        if (tab.anchors().size() != 4 || !find(tab, TabNumber.class).stream().map(TabNumber::text)
                .toList().equals(List.of("3", "(3)"))
                || !bends.stream().map(BendStroke::label).toList().equals(List.of("1", "1/2", ""))
                || bends.get(0).endY() != bends.get(1).y() || bends.get(1).endY() != bends.get(2).y()
                || bends.get(1).endY() - bends.get(1).y() < 2)
            throw new AssertionError("Partial and full releases must preserve rhythm and share bend levels");
        double staffTop = tab.anchors().get(0).top();
        if (Math.abs(bends.get(0).endY() - staffTop + 3.25) > 1e-6
                || Math.abs(bends.get(1).endY() - staffTop + .675) > 1e-6
                || Math.abs(bends.get(2).endY() - staffTop + .925) > 1e-6
                || bends.get(0).arrowDirection() != -1 || bends.get(1).arrowDirection() != 1 || bends.get(2).arrowDirection() != 1)
            throw new AssertionError("Native bend lane heights and release arrow direction");
        if (!bends.get(1).captionText().equals("\u00bd") || bends.get(1).captionHalfWidth() < .6)
            throw new AssertionError("Native compact bend fraction caption");
        if (bends.get(0).appearance().width() != .15 || bends.get(0).appearance().arrowWidth() != 1
                || bends.get(0).appearance().arrowHeight() != 1 || bends.get(0).appearance().caption().size() != 1.6)
            throw new AssertionError("Native tablature bend profile");
        for (int dependent : new int[] {0, 1}) {
            for (double space : new double[] {1.25, 2.5}) {
                for (int small : new int[] {0, 1}) {
                    String physical = score.replace("<Score>", "<Score><Style><spatium>" + space
                            + "</spatium><smallStaffMag>0.7</smallStaffMag><bendFontSpatiumDependent>" + dependent
                            + "</bendFontSpatiumDependent></Style>").replace("<lines>6</lines>",
                                    "<lines>6</lines><small>" + small + "</small>");
                    var source = TestScores.nativeScore(physical.formatted(first, peak, partial, last));
                    var scaled = find(Layout.prepare(source, source.paper()).pages().get(0).scene(), BendStroke.class);
                    double factor = small == 0 ? 1 : .7;
                    double expected = 1.6 / factor * (dependent == 0 ? 1.75 / space : 1);
                    if (scaled.size() != 3 || scaled.stream().filter(stroke -> !stroke.label().isEmpty())
                            .anyMatch(stroke -> Math.abs(stroke.appearance().caption().size() - expected) > 1e-8)
                            || scaled.get(0).appearance().width() != .15 || scaled.get(0).appearance().arrowWidth() != 1)
                        throw new AssertionError("Native bend caption scope " + scaled);
                }
            }
        }
        String manual = first.replace("</GuitarBend>", "<Segment><offset x='.4' y='-.6'/><off2 x='.6' y='.5'/></Segment></GuitarBend>");
        Scene editedTab = render(file, score.formatted(manual, peak, partial, last));
        var edited = find(editedTab, BendStroke.class);
        double shift = editedTab.anchors().get(0).top() - tab.anchors().get(0).top();
        bendDelta(bends.get(0), edited.get(0), shift, .4, -.6, 1, -.1);
        bendDelta(bends.get(1), edited.get(1), shift, 1, -.1, 0, -.1);
        bendDelta(bends.get(2), edited.get(2), shift, 0, -.1, 0, 0);
        if (Math.abs(edited.get(0).controlOffset().x() + .6) > 1e-6)
            throw new AssertionError("Native TAB bend control points and chained endpoints");
        String hiddenBend = first.replace("<Spanner type='GuitarBend'>", "<Spanner type='GuitarBend'><visible>0</visible>");
        Scene hiddenTab = render(file, score.formatted(hiddenBend, peak, partial, last));
        if (find(hiddenTab, BendStroke.class).size() != 2 || !find(hiddenTab, TabNumber.class).stream().map(TabNumber::text)
                .toList().equals(List.of("3", "(3)")))
            throw new AssertionError("Hidden native bend keeps the logical fret chain");
        Scene standard = render(file, score.replace("tablature", "pitched").replace("6", "5")
                .formatted(first, peak, partial, last));
        var angles = find(standard, BendStroke.class);
        if (angles.size() != 3 || !angles.stream().allMatch(BendStroke::angled))
            throw new AssertionError("Standard staff bend segments");
        for (var angle : angles) {
            double rise = StrictMath.hypot(angle.cornerX() - (angle.x() + angle.endX()) / 2,
                    angle.corner() - (angle.y() + angle.endY()) / 2);
            if (Math.abs(rise - .96) > 1e-6 || angle.appearance().width() != .13)
                throw new AssertionError("Native pitched bend apex and stroke");
        }
        Scene editedStandard = render(file, score.replace("tablature", "pitched").replace("6", "5")
                .formatted(manual, peak, partial, last));
        var firstAngle = find(editedStandard, BendStroke.class).get(0);
        double angleShift = editedStandard.anchors().get(0).top() - standard.anchors().get(0).top();
        bendDelta(angles.get(0), firstAngle, angleShift, .4, -.6, 1, -.1);
        if (Math.abs(firstAngle.cornerX() - angles.get(0).cornerX() - .4) > 1e-6
                || Math.abs(firstAngle.corner() - angles.get(0).corner() - angleShift + .6) > 1e-6)
            throw new AssertionError("Native pitched bend corner translation");
        String style = "<Style><guitarBendLineWidth>0.25</guitarBendLineWidth><guitarBendArrowWidth>1.2</guitarBendArrowWidth>"
                + "<bendFontSize>14</bendFontSize></Style>";
        String colored = first.replace("</GuitarBend>", "<color r='30' g='90' b='160'/></GuitarBend>");
        Scene customTab = render(file, score.replace("<Score>", "<Score>" + style).formatted(colored, peak, partial, last));
        var customBend = find(customTab, BendStroke.class).get(0);
        if (customBend.appearance().width() != .15 || customBend.appearance().arrowWidth() != 1.2
                || customBend.appearance().caption().size() != 2.8 || customBend.appearance().argb() != 0xff1e5aa0
                || customBend.appearance().caption().argb() != NoteColors.BLACK)
            throw new AssertionError("Authored bend arrows, colors and independent label font");
        Scene customStaff = render(file, score.replace("<Score>", "<Score>" + style).replace("tablature", "pitched")
                .replace("<lines>6</lines>", "<lines>5</lines>").formatted(colored, peak, partial, last));
        if (find(customStaff, BendStroke.class).get(0).appearance().width() != .25
                || !Svg.render(customStaff, new byte[0]).contains("#1e5aa0"))
            throw new AssertionError("Native pitched bend style and stroke color");
        String split = "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>";
        Scene wrapped = render(file, score.formatted(first, peak + split, partial, last));
        if (find(wrapped, BendStroke.class).size() != 4)
            throw new AssertionError("Bend crossing a system break");
        String splitManual = peak.replace("</GuitarBend>", "<Segment><offset x='.4' y='-.6'/></Segment>"
                + "<Segment><offset x='-.2' y='.7'/><off2 x='.8' y='-.3'/></Segment></GuitarBend>");
        Scene wrappedManual = render(file, score.formatted(first, splitManual + split, partial, last));
        var baseFragments = find(wrapped, BendStroke.class);
        var positionedFragments = find(wrappedManual, BendStroke.class);
        if (positionedFragments.size() != 4) throw new AssertionError("Native bend authored system fragments");
        double firstShift = wrappedManual.anchors().get(1).top() - wrapped.anchors().get(1).top();
        double secondShift = wrappedManual.anchors().get(2).top() - wrapped.anchors().get(2).top();
        bendDelta(baseFragments.get(1), positionedFragments.get(1), firstShift, .4, -.6, .4, -.6);
        bendDelta(baseFragments.get(2), positionedFragments.get(2), secondShift, -.2, .7, .6, .4);
        String hidden = "<visible>0</visible>" + start.replace(">0<", ">1<");
        Scene pre = render(file, score.formatted(note.formatted(67, hidden), peak, "", last));
        var arrow = find(pre, BendStroke.class).get(0);
        if (arrow.x() != arrow.endX() || arrow.x() != pre.anchors().get(1).x()
                || find(pre, TabNumber.class).size() != 2)
            throw new AssertionError("Pre-bend on the visible target");
    }
    private static void bendDelta(BendStroke original, BendStroke moved, double staffShift,
                                  double x, double y, double endX, double endY) {
        if (Math.abs(moved.x() - original.x() - x) > 1e-6 || Math.abs(moved.y() - original.y() - staffShift - y) > 1e-6
                || Math.abs(moved.endX() - original.endX() - endX) > 1e-6
                || Math.abs(moved.endY() - original.endY() - staffShift - endY) > 1e-6)
            throw new AssertionError("Native bend position delta");
    }

}

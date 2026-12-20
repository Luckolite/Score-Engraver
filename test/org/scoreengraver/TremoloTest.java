package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Tremolos change ink, never the cursor or the duration of an imported event. */
final class TremoloTest {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static List<Beam> strokes(Scene scene, Stroke kind) {
        return scene.ink().stream().filter(Beam.class::isInstance).map(Beam.class::cast)
                .filter(b -> b.stroke() == kind).toList();
    }

    private static String note(String type, String tremolo) {
        return "<note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><type>" + type
                + "</type><notations><ornaments>" + tremolo + "</ornaments></notations></note>";
    }

    private static void crossStaff(Path file, String xml, String start, String end) throws Exception {
        String two = "<attributes><staves>2</staves><clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
        String lower = start.replace("<notations>", "<staff>2</staff><notations>");
        String upper = end.replace("<notations>", "<staff>1</staff><notations>");
        Files.writeString(file, xml.formatted(two + (lower + upper).repeat(4)));
        var dense = Layout.engrave(ScoreFiles.read(file), 36);
        var strips = strokes(dense, Stroke.ALTERNATING);
        require(strips.size() == 12 && strips.stream().allMatch(b -> b.endX() - b.x() >= 1.2 - 1e-6
                && Math.abs(b.endY() - b.y()) <= .25), "protect strokes between opposing stems");
        require(strokes(dense, Stroke.BEAM).isEmpty() && dense.anchors().size() == 8, "preserve cross-staff attacks");

        for (String mismatch : List.of(lower + upper.replace("<staff>", "<voice>2</voice><staff>"),
                lower + "<forward><duration>1</duration></forward>" + upper)) {
            Files.writeString(file, xml.formatted(two + mismatch));
            require(strokes(Layout.engrave(ScoreFiles.read(file), 80), Stroke.ALTERNATING).isEmpty(),
                    "do not link different voices or nonadjacent tremolo attacks");
        }

        String nativePair = """
                <museScore><Score><Staff id="1"><Measure><voice>
                  <Chord><durationType>whole</durationType><duration>1/2</duration>
                    <TremoloTwoChord><subtype>c16</subtype></TremoloTwoChord><Note><pitch>65</pitch></Note></Chord>
                  <Chord><durationType>whole</durationType><duration>1/2</duration>
                    <staffMove>1</staffMove><Note><pitch>50</pitch></Note></Chord>
                </voice></Measure></Staff><Staff id="2"><Measure><voice/></Measure></Staff></Score></museScore>
                """;
        Files.writeString(file, nativePair);
        var nativeScene = Layout.engrave(ScoreFiles.read(file), 80);
        require(strokes(nativeScene, Stroke.ALTERNATING).size() == 2
                && nativeScene.ink().stream().noneMatch(i -> i instanceof Line l && l.stem()),
                "native move retains alternating whole notes without stems");
    }

    private static void barlines(Path file, String xml, String start, String end) throws Exception {
        String boundary = "</measure><measure>";
        String meter = "<attributes><time><beats>1</beats><beat-type>4</beat-type></time></attributes>";
        Files.writeString(file, xml.formatted(meter + start + boundary + end));
        var pair = Layout.engrave(ScoreFiles.read(file), 65);
        require(strokes(pair, Stroke.ALTERNATING).size() == 3 && pair.anchors().size() == 2,
                "preserve both attacks of a tremolo across a barline");
        for (String next : List.of("<print new-system='yes'/>" + end,
                end.replace("<type>", "<voice>2</voice><type>"),
                end.replace("<note>", "<note print-object='no'>"),
                "<note><rest/><duration>1</duration><type>quarter</type></note>" + end)) {
            Files.writeString(file, xml.formatted(meter + start + boundary + next));
            require(strokes(Layout.engrave(ScoreFiles.read(file), 65), Stroke.ALTERNATING).isEmpty(),
                    "never join across a system break, voice change, hidden endpoint or rest");
        }
        String beam = note("eighth", "").replace("<notations>", "<beam>%s</beam><notations>");
        String shortBar = "<attributes><divisions>2</divisions><time><beats>1</beats><beat-type>8</beat-type></time></attributes>";
        Files.writeString(file, xml.formatted(shortBar + beam.formatted("begin") + boundary
                + beam.formatted("continue").replace(">D<", ">B<") + boundary + beam.formatted("end")));
        var group = Layout.engrave(ScoreFiles.read(file), 65);
        require(strokes(group, Stroke.BEAM).size() == 1 && group.anchors().size() == 3,
                "keep an explicit beam intact through two barlines");

        String plain = note("half", "");
        String wrapped = meter + plain + boundary + start + boundary + end + boundary + plain;
        var tremoloLine = Layout.engrave(TestScores.parse("<measure>" + wrapped + "</measure>"), 36);
        require(strokes(tremoloLine, Stroke.ALTERNATING).size() == 3
                && tremoloLine.anchors().get(1).top() == tremoloLine.anchors().get(2).top(),
                "move the automatic break away from an alternating pair");
        String spare = note("eighth", "");
        String two = spare + boundary + spare;
        String run = shortBar + two + boundary + beam.formatted("begin") + boundary
                + beam.formatted("end") + boundary + two;
        var beamLine = Layout.engrave(TestScores.parse("<measure>" + run + "</measure>"), 36);
        require(strokes(beamLine, Stroke.BEAM).size() == 1
                && beamLine.anchors().get(2).top() == beamLine.anchors().get(3).top(),
                "retain a written beam when the line can break on either side");
        Files.writeString(file, """
                <museScore><Score><Staff id="1"><Measure><voice>
                  <Chord><durationType>whole</durationType><duration>1/2</duration>
                    <TremoloTwoChord><subtype>c16</subtype></TremoloTwoChord><Note><pitch>65</pitch></Note></Chord>
                </voice></Measure><Measure><voice>
                  <Chord><durationType>whole</durationType><duration>1/2</duration><Note><pitch>50</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var nativePair = Layout.engrave(ScoreFiles.read(file), 65);
        require(strokes(nativePair, Stroke.ALTERNATING).size() == 2
                && nativePair.ink().stream().noneMatch(i -> i instanceof Line l && l.stem()),
                "retain the unmarked native whole note across a barline");
    }

    private static void styledTremolos(Path file, String xml) throws Exception {
        String[] names = {"buzzRoll", "pendereckiTremolo", "unmeasuredTremolo", "unmeasuredTremoloSimple",
                "stockhausenTremolo", "oneHandedRollStevens", "doubleLateralRollStevens"};
        int[] codes = {0xe22a, 0xe22b, 0xe22c, 0xe22d, 0xe232, 0xe233, 0xe234};
        for (int i = 0; i < names.length; i++) {
            String mark = "<tremolo type='unmeasured' smufl='" + names[i] + "' color='#104080' font-size='large'>0</tremolo>";
            Files.writeString(file, xml.formatted(note("quarter", mark)));
            var score = ScoreFiles.read(file);
            var scene = Layout.engrave(score, 90);
            int code = codes[i];
            var symbol = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.code() == code)
                    .map(Glyph.class::cast).findFirst().orElseThrow();
            require(symbol.argb() == 0xff104080 && Math.abs(symbol.scale() - 1.2) < 1e-9,
                    "Exact unmeasured tremolo glyph and appearance " + names[i]);
            require(score.staves().get(0).get(0).events().get(0).duration().quarters() == 1, "Unmeasured symbol preserves time");
        }
        String marked = note("quarter", "<tremolo color='#804080C0' font-size='large' relative-x='8' relative-y='12'>2</tremolo>");
        Files.writeString(file, xml.formatted(marked));
        var scene = Layout.engrave(ScoreFiles.read(file), 90);
        var beams = strokes(scene, Stroke.TREMOLO);
        var shaft = Scene.leaves(scene.ink()).filter(op -> op instanceof Line l && l.stem()).map(Line.class::cast)
                .findFirst().orElseThrow();
        require(beams.size() == 2 && beams.stream().allMatch(b -> b.argb() == 0x804080c0
                && Math.abs(b.thickness() - .6) < 1e-9 && Math.abs((b.x() + b.endX()) / 2 - shaft.x() - .8) < 1e-9),
                "Authored measured tremolo appearance");
        Files.writeString(file, xml.formatted(note("half", "<tremolo type='start' color='#123456'>3</tremolo>")
                + note("half", "<tremolo type='stop'>3</tremolo>")));
        var pair = strokes(Layout.engrave(ScoreFiles.read(file), 90), Stroke.ALTERNATING);
        require(pair.size() == 3 && pair.stream().allMatch(b -> b.argb() == 0xff123456), "Paired tremolo color");
        Files.writeString(file, """
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <TremoloSingleChord><subtype>r16</subtype><color r="16" g="64" b="128"/></TremoloSingleChord>
                <Note><pitch>62</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeScene = Layout.engrave(ScoreFiles.read(file), 90);
        require(strokes(nativeScene, Stroke.TREMOLO).stream().allMatch(b -> b.argb() == 0xff104080)
                && Svg.render(nativeScene, new byte[0]).contains("color='#104080'"), "Native rendered tremolo color");
    }

    private static void authoredNativeAppearance(Path file) throws Exception {
        String header = "<museScore version='4.70'><Score><Style>%s</Style><Staff id='1'><Measure><voice>";
        String ending = "</voice></Measure></Staff></Score></museScore>";
        String single = "<Chord><durationType>quarter</durationType><StemDirection>up</StemDirection>%s"
                + "<TremoloSingleChord><subtype>r32</subtype></TremoloSingleChord><Note><pitch>67</pitch><tpc>15</tpc>"
                + "</Note></Chord>";
        String style = "<tremoloWidth>1.8</tremoloWidth><tremoloLineWidth>.8</tremoloLineWidth><tremoloDistance>1.1</tremoloDistance>";
        for (boolean cue : List.of(false, true)) {
            Files.writeString(file, header.formatted(style) + single.formatted(cue ? "<small>1</small>" : "") + ending);
            var scene = Layout.engrave(ScoreFiles.read(file), 100);
            var strips = strokes(scene, Stroke.TREMOLO);
            double scale = cue ? .7 : 1;
            require(strips.size() == 3, "Native authored single tremolo count");
            for (Beam b : strips)
                require(Math.abs(b.endX() - b.x() - 1.8 * scale) < .001
                        && Math.abs(b.y() - b.endY() - .8 * scale) < .001
                        && Math.abs(b.thickness() - .8 * scale) < .001,
                        "Native authored width, incline and thickness");
            require(Math.abs(strips.get(1).y() - strips.get(0).y() - 1.1 * scale) < .001,
                    "Native authored single stroke spacing");
        }

        String pair = "<Chord><durationType>%s</durationType><duration>1/4</duration><StemDirection>%s</StemDirection>%s"
                + "<Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>";
        String tremolo = "<TremoloTwoChord><subtype>c32</subtype></TremoloTwoChord>";
        for (int mode = 0; mode < 3; mode++) {
            String pairStyle = "<beamWidth>.8</beamWidth><useWideBeams>1</useWideBeams>"
                    + "<stemWidth>.22</stemWidth><tremoloStyle>" + mode + "</tremoloStyle>";
            Files.writeString(file, header.formatted(pairStyle + style) + pair.formatted("half", "up", tremolo)
                    + pair.formatted("half", "up", "") + ending);
            var score = ScoreFiles.read(file);
            var scene = Layout.engrave(score, 100);
            var strips = strokes(scene, Stroke.ALTERNATING);
            var shafts = scene.ink().stream().filter(op -> op instanceof Line l && l.stem()).map(Line.class::cast)
                    .sorted(java.util.Comparator.comparingDouble(Line::x)).toList();
            require(strips.size() == 3 && shafts.size() == 2 && score.staves().get(0).get(0).events().size() == 2,
                    "Native authored alternating tremolo rhythm");
            double pad = mode == 0 ? .89 : -.11;
            for (var strip : strips)
                require(Math.abs(strip.x() - shafts.get(0).x() - pad) < .001
                        && Math.abs(shafts.get(1).x() - strip.endX() - pad) < .001
                        && Math.abs(strip.thickness() - .8) < .001, "Authored alternating beam edge and width");
            require(Math.abs(strips.get(1).y() - strips.get(0).y() - (mode == 2 ? .93 : 1)) < .001,
                    "Authored alternating spacing and compact connected style");
        }

        Files.writeString(file, header.formatted("<tremoloStyle>1</tremoloStyle>") + pair.formatted("whole", "down", tremolo)
                + pair.formatted("whole", "down", "") + ending);
        var wholeScore = ScoreFiles.read(file);
        var whole = Layout.engrave(wholeScore, 100);
        var strips = strokes(whole, Stroke.ALTERNATING);
        var event = wholeScore.staves().get(0).get(0).events().get(0);
        require(strips.size() == 3 && whole.ink().stream().noneMatch(op -> op instanceof Line l && l.stem())
                && Math.abs(strips.get(0).x() - whole.anchors().get(0).headX() + event.printedHeadRadius() - 1) < .001
                && Math.abs(whole.anchors().get(1).headX() - strips.get(0).endX() - event.printedHeadRadius() - 1) < .001,
                "Connected source style leaves whole-note tremolos detached from their virtual shafts");

        String tab = "<museScore version='4.70'><Score><Style><tremoloStyle>1</tremoloStyle><beamWidth>.8</beamWidth>"
                + "<useWideBeams>1</useWideBeams></Style><Part><Staff id='1'><StaffType group='tablature'>"
                + "<lines>6</lines><lineDistance>1.5</lineDistance><stemsThrough>1</stemsThrough><minimStyle>2</minimStyle>"
                + "</StaffType><defaultClef>TAB</defaultClef></Staff></Part><Staff id='1'><Measure><voice>"
                + "<Chord><durationType>half</durationType><duration>1/4</duration>" + tremolo
                + "<Note><pitch>64</pitch><tpc>18</tpc><string>0</string><fret>0</fret></Note></Chord>"
                + "<Chord><durationType>half</durationType><duration>1/4</duration>"
                + "<Note><pitch>55</pitch><tpc>15</tpc><string>2</string><fret>0</fret></Note></Chord>" + ending;
        Files.writeString(file, tab);
        var tabScene = Layout.engrave(ScoreFiles.read(file), 100);
        var tabStrips = strokes(tabScene, Stroke.ALTERNATING);
        var tabShafts = tabScene.ink().stream().filter(op -> op instanceof Line l && l.stem()).map(Line.class::cast)
                .sorted(java.util.Comparator.comparingDouble(Line::x)).toList();
        require(tabStrips.size() == 3 && tabShafts.size() == 2, "Native TAB alternating tremolo");
        for (var strip : tabStrips)
            require(Math.abs(strip.x() - tabShafts.get(0).x() - .95) < .001
                    && Math.abs(tabShafts.get(1).x() - strip.endX() - .95) < .001
                    && Math.abs(Math.abs(strip.thickness()) - .8) < .001 && strip.y() == strip.endY(),
                    "Native TAB tremolos remain flat and detached with authored beam dimensions");
        require(Math.abs(Math.abs(tabStrips.get(1).y() - tabStrips.get(0).y()) - 1) < .001, "Native TAB wide tremolo gap");

        String xml = "<score-partwise><defaults><appearance><line-width type='beam'>8</line-width>"
                + "</appearance></defaults><part><measure>" + note("half", "<tremolo type='start'>3</tremolo>")
                + note("half", "<tremolo type='stop'>3</tremolo>") + "</measure></part></score-partwise>";
        Files.writeString(file, xml);
        var imported = strokes(Layout.engrave(ScoreFiles.read(file), 100), Stroke.ALTERNATING);
        require(imported.size() == 3 && imported.stream().allMatch(b -> Math.abs(Math.abs(b.thickness()) - .8) < .001),
                "MusicXML authored beam width also applies to alternating strokes");
    }

    static void run(Path file) throws Exception {
        authoredNativeAppearance(file);
        String xml = "<score-partwise><part><measure>%s</measure></part></score-partwise>";
        styledTremolos(file, xml);
        String start = note("half", "<tremolo type='start'>3</tremolo>");
        String end = note("half", "<tremolo type='stop'>3</tremolo>");
        crossStaff(file, xml, start, end);
        barlines(file, xml, start, end);
        String music = note("quarter", "<tremolo>2</tremolo>") + start + end
                + note("quarter", "<tremolo type='unmeasured'>0</tremolo>");
        String chord = "<Chord><durationType>%s</durationType>%s<Note><pitch>62</pitch><tpc>16</tpc></Note></Chord>";
        String duration = "<duration>1/4</duration>";
        String nativeScore = "<museScore><Score><Staff><Measure><voice>"
                + chord.formatted("quarter", "<Tremolo><subtype>r16</subtype></Tremolo>")
                + chord.formatted("half", duration + "<TremoloTwoChord><subtype>c32</subtype></TremoloTwoChord>")
                + chord.formatted("half", duration)
                + chord.formatted("quarter", "<TremoloSingleChord><subtype>buzzroll</subtype></TremoloSingleChord>")
                + "</voice></Measure></Staff></Score></museScore>";
        for (String input : List.of(xml.formatted(music), nativeScore)) {
            Files.writeString(file, input);
            var score = ScoreFiles.read(file);
            var events = score.staves().get(0).get(0).events();
            require(events.size() == 4 && events.get(1).value() == 2, "written half notes");
            for (int i = 0; i < 4; i++)
                require(events.get(i).onset().quarters() == i && events.get(i).duration().quarters() == 1,
                        "preserve sounding duration");
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var pair = strokes(scene, Stroke.ALTERNATING);
            require(pair.size() == 3 && strokes(scene, Stroke.TREMOLO).size() == 2, "tremolo stroke counts");
            require(strokes(scene, Stroke.BEAM).isEmpty(), "no extra connecting beam");
            require(scene.ink().stream().anyMatch(i -> i instanceof Glyph g && g.code() == 0xe22a), "buzz roll");
            for (var stroke : pair)
                require(stroke.x() > scene.anchors().get(1).headX() + .53
                        && stroke.endX() < scene.anchors().get(2).headX() + .53, "inset tremolo ends");
        }

        Files.writeString(file, xml.formatted(start + note("half", "")));
        require(strokes(Layout.engrave(ScoreFiles.read(file), 100), Stroke.ALTERNATING).isEmpty(),
                "unclosed XML pair cannot consume a plain note");
        String inner = note("whole", "<tremolo>3</tremolo>").replace("<note>", "<note><chord/>")
                .replace("<step>D", "<step>F");
        Files.writeString(file, xml.formatted(note("whole", "") + inner));
        var whole = Layout.engrave(ScoreFiles.read(file), 100);
        require(strokes(whole, Stroke.TREMOLO).size() == 3 && whole.ink().stream()
                .noneMatch(i -> i instanceof Line l && l.thickness() == .12), "stemless chord tremolo");
    }
}

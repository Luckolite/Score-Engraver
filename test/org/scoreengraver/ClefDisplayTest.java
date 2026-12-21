package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class ClefDisplayTest {
    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        tabHeaders();
        additionalClefs();
        cueSizes();
        staffClefs();
        compactTab();
        historicalClefs();
        ambitus();
        changeScale();
        writtenSignature();
        Score xml = ScoreFiles.read(Path.of("examples/clef-registers.musicxml"));
        expect(xml, List.of(0xe054, 0xe051, 0xe063, 0xe066, 0xe05d, 0xe050, 0xe062, 0xe062),
                List.of(44, 16, 4, 32, 17, 32, 20, 16));

        StringBuilder nativeXml = new StringBuilder("<museScore><Score><Staff id='1'>");
        for (String type : List.of("G15ma", "G15mb", "F15mb", "F15ma", "G1", "F3", "F5", "C4_8VB"))
            nativeXml.append("<Measure><voice><Clef><concertClefType>").append(type)
                    .append("</concertClefType></Clef><Rest><durationType>measure</durationType></Rest></voice></Measure>");
        nativeXml.append("</Staff></Score></museScore>");
        expect(MuseScore.read(Xml.parse(stream(nativeXml.toString())), null),
                List.of(0xe054, 0xe051, 0xe063, 0xe066, 0xe050, 0xe062, 0xe062, 0xe05d),
                List.of(44, 16, 4, 32, 32, 20, 16, 15));
        percussionClefs();

        String notes = "<note><pitch><step>F</step><alter>1</alter><octave>3</octave></pitch>"
                + "<duration>4</duration><type>whole</type></note>";
        String hidden = "<score-partwise><part><measure><attributes>"
                + "<key print-object='no'><fifths>1</fifths></key>"
                + "<clef print-object='no'><sign>F</sign></clef></attributes>" + notes
                + "</measure><measure><print new-system='yes'/>" + notes + "</measure></part></score-partwise>";
        expectHidden(MusicXml.read(Xml.parse(stream(hidden))));
        String nativeHidden = """
                <museScore><Score><Staff id="1"><Measure><voice>
                <Clef><concertClefType>F</concertClefType><visible>0</visible></Clef>
                <KeySig><concertKey>1</concertKey><visible>0</visible></KeySig>
                <Chord><durationType>whole</durationType><Note><pitch>54</pitch><tpc>20</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        expectHidden(MuseScore.read(Xml.parse(stream(nativeHidden)), null));

        Score none = MusicXml.read(Xml.parse(stream(hidden.replace("<sign>F</sign>", "<sign>none</sign>")
                .replace("<clef print-object='no'>", "<clef>"))));
        var clef = none.staves().get(0).get(0).opening().clef();
        if (!clef.hidden() || clef.bottomStep() != 30) throw new AssertionError("Legacy none needs hidden treble");
    }

    private static void historicalClefs() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Part><Staff/></Part><Staff>
                <Measure><voice><Clef><concertClefType>%s</concertClefType><isHeader>1</isHeader></Clef>
                <KeySig><concertKey>1</concertKey></KeySig><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>
                <Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String[] types = {"G8vbo", "G8vbc", "G8vbp", "C_19C", "C1_F18C", "C3_F18C", "C4_F18C",
                "C1_F20C", "C3_F20C", "C4_F20C", "F_F18C", "F_19C"};
        int[] codes = {0xe055, 0xe056, 0xe057, 0xe060, 0xf408, 0xf408, 0xf408,
                0xf4bf, 0xf4bf, 0xf4bf, 0xf406, 0xf407};
        double[] pitches = {1.5, 1.5, 5, 5, 4, 2, 1, 4, 2, 1, -1, -1};
        double[] origins = {3, 3, 3, 1.5, 4, 2, 1, 4, 2, 1, 1, 1};
        for (int i = 0; i < types.length; i++) {
            var score = MuseScore.read(Xml.parse(stream(xml.formatted(types[i]))), null);
            var scene = Layout.engrave(score, 105);
            var signs = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
            var clef = signs.stream().filter(g -> g.clefWidth() > 0).findFirst().orElseThrow();
            var key = signs.stream().filter(g -> g.code() == 0xe262).findFirst().orElseThrow();
            var anchor = scene.anchors().get(0);
            if (clef.code() != codes[i] || Math.abs(clef.y() - anchor.top() - origins[i]) > 1e-8
                    || Math.abs(anchor.y() - anchor.top() - pitches[i]) > 1e-8
                    || key.x() < clef.x() + clef.clefWidth() + .3)
                throw new AssertionError("Historical clef pitch, bearing or header clearance changed " + types[i]);
        }
        String wide = xml.formatted("G8vbo").replace("</Staff></Score>",
                "<Measure><voice><Clef><concertClefType>F_19C</concertClefType></Clef>"
                        + "<KeySig><concertKey>2</concertKey></KeySig><Rest><durationType>measure</durationType></Rest>"
                        + "</voice></Measure></Staff></Score>");
        var changed = Layout.engrave(MuseScore.read(Xml.parse(stream(wide)), null), 105);
        var signs = Scene.leaves(changed.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        var clef = signs.stream().filter(g -> g.code() == 0xf407).findFirst().orElseThrow();
        var key = signs.stream().filter(g -> g.code() == 0xe262 && g.x() > clef.x()).findFirst().orElseThrow();
        if (key.x() <= clef.x() + clef.clefWidth())
            throw new AssertionError("Historical courtesy clef touches following key");
        String ensemble = """
                <museScore version="4.70"><Score><Part><Staff id="1"/><Staff id="2"/></Part>
                <Staff id="1"><Measure><voice><Clef><concertClefType>G8vbo</concertClefType><isHeader>1</isHeader></Clef>
                <KeySig><concertKey>1</concertKey></KeySig><Rest><durationType>measure</durationType></Rest>
                </voice></Measure></Staff>
                <Staff id="2"><Measure><voice><Clef><concertClefType>F</concertClefType><isHeader>1</isHeader></Clef>
                <KeySig><concertKey>1</concertKey></KeySig><Rest><durationType>measure</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var paired = Layout.engrave(MuseScore.read(Xml.parse(stream(ensemble)), null), 105);
        var pairKeys = Scene.leaves(paired.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xe262)
                .map(Glyph.class::cast).toList();
        if (pairKeys.size() != 2 || Math.abs(pairKeys.get(0).x() - pairKeys.get(1).x()) > 1e-8)
            throw new AssertionError("Wide historical clefs must preserve shared key columns");
    }

    private static void ambitus() throws Exception {
        String header = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Part><Staff/></Part><Staff>
                """;
        String note = "<Chord><durationType>half</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String signs = "<Clef><concertClefType>G</concertClefType><isHeader>1</isHeader></Clef>"
                + "<KeySig><concertKey>1</concertKey></KeySig><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>";
        String range = "<Ambitus><topPitch>77</topPitch><topTpc>13</topTpc><bottomPitch>64</bottomPitch>"
                + "<bottomTpc>18</bottomTpc>%s</Ambitus>";
        String measure = "<Measure><voice>%s</voice></Measure>";
        String suffix = "</Staff></Score></museScore>";
        String first = header + measure.formatted(signs + range.formatted("") + note + note) + suffix;
        var score = MuseScore.read(Xml.parse(stream(first)), null);
        var scene = Layout.engrave(score, 105);
        var mark = Scene.leaves(scene.ink()).filter(AmbitusMark.class::isInstance).map(AmbitusMark.class::cast).findFirst().orElseThrow();
        var symbols = mark.parts().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        var heads = symbols.stream().filter(g -> Notehead.radius(g.code()) > 0).toList();
        var then = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        var key = then.stream().filter(g -> g.code() == 0xe262).findFirst().orElseThrow();
        var meter = then.stream().filter(g -> g.code() == 0xe084).findFirst().orElseThrow();
        if (heads.size() != 2 || Math.abs(heads.get(0).y() - scene.anchors().get(0).top()) > 1e-8
                || Math.abs(heads.get(1).y() - scene.anchors().get(0).top() - 4) > 1e-8
                || symbols.stream().noneMatch(g -> g.code() == 0xe261)
                || mark.left() <= key.x() + Accidental.inkWidth(key.code()) || mark.right() >= meter.x()
                || !Svg.render(scene, new byte[0]).contains("<g class='Ambitus'>"))
            throw new AssertionError("Ambitus pitch, accidental or signature spacing changed");
        String inline = header + measure.formatted(signs + note + range.formatted("") + note)
                + measure.formatted(note + note) + suffix;
        var inlineScore = MuseScore.read(Xml.parse(stream(inline)), null);
        var inlineScene = Layout.engrave(inlineScore, 105);
        var later = Scene.leaves(inlineScene.ink()).filter(AmbitusMark.class::isInstance).map(AmbitusMark.class::cast).toList();
        if (later.size() != 1 || inlineScore.staves().get(0).get(1).opening().ambitus() != null
                || later.get(0).right() >= inlineScene.anchors().get(1).headX()
                || later.get(0).left() <= inlineScene.anchors().get(0).headX())
            throw new AssertionError("Timed ambitus must occupy only its authored column");
        String wide = range.formatted("<headType>half</headType><lineWidth>.4</lineWidth><color r='30' g='90' b='160'/>")
                .replace("<topPitch>77</topPitch><topTpc>13</topTpc>", "<topPitch>84</topPitch><topTpc>14</topTpc>")
                .replace("<bottomPitch>64</bottomPitch><bottomTpc>18</bottomTpc>", "<bottomPitch>48</bottomPitch><bottomTpc>14</bottomTpc>");
        var span = Layout.engrave(MuseScore.read(Xml.parse(stream(header + measure.formatted(signs + wide + note + note) + suffix)), null), 105);
        var manual = Scene.leaves(span.ink()).filter(AmbitusMark.class::isInstance).map(AmbitusMark.class::cast).findFirst().orElseThrow();
        if (manual.parts().stream().filter(i -> i instanceof Line l && l.role() == LineRole.LEDGER).count() != 6
                || manual.parts().stream().noneMatch(i -> i instanceof Line l && l.role() == LineRole.PLAIN && l.thickness() == .4)
                || manual.parts().stream().filter(i -> i instanceof Glyph g && g.code() == 0xe0a3 && g.argb() == 0xff1e5aa0).count() != 2)
            throw new AssertionError("Ambitus ledger lines, head shapes and authored stroke appearance");
        String near = range.formatted("").replace("<topPitch>77</topPitch>", "<topPitch>65</topPitch>");
        var close = Layout.engrave(MuseScore.read(Xml.parse(stream(header + measure.formatted(signs + near + note + note) + suffix)), null), 105);
        var adjacent = Scene.leaves(close.ink()).filter(AmbitusMark.class::isInstance).map(AmbitusMark.class::cast).findFirst().orElseThrow();
        var pair = adjacent.parts().stream().filter(i -> i instanceof Glyph g && Notehead.radius(g.code()) > 0)
                .map(Glyph.class::cast).toList();
        if (pair.size() != 2 || pair.get(0).x() + 2 * Notehead.radius(pair.get(0).code()) * pair.get(0).scale() >= pair.get(1).x())
            throw new AssertionError("A narrow range needs distinct noteheads");
        String hidden = header + measure.formatted(signs + range.formatted("<visible>0</visible>") + note + note) + suffix;
        if (Scene.leaves(Layout.engrave(MuseScore.read(Xml.parse(stream(hidden)), null), 105).ink()).anyMatch(AmbitusMark.class::isInstance))
            throw new AssertionError("Hidden ambitus");
    }

    private static void writtenSignature() throws Exception {
        String nativeXml = """
                <museScore><Score><Style><concertPitch>%d</concertPitch></Style>
                <Part><Staff/><Instrument/></Part><Staff><Measure><voice>
                <Clef><concertClefType>G</concertClefType><transposingClefType>F</transposingClefType></Clef>
                <KeySig><concertKey>0</concertKey><actualKey>2</actualKey></KeySig>
                <Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc><tpc2>26</tpc2></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String xml = """
                <score-partwise><part><measure><attributes><key><fifths>2</fifths></key>
                <clef><sign>F</sign><line>4</line></clef></attributes>
                <note><pitch><step>B</step><alter>1</alter><octave>3</octave></pitch><duration>4</duration>
                <type>whole</type></note></measure></part></score-partwise>
                """;
        var written = MuseScore.read(Xml.parse(stream(nativeXml.formatted(0))), null).staves().get(0).get(0);
        var expected = MusicXml.read(Xml.parse(stream(xml))).staves().get(0).get(0);
        var note = written.events().get(0);
        if (!written.opening().equals(expected.opening()) || !note.step().equals(expected.events().get(0).step())
                || note.alteration() != 1 || !note.accidental().equals("sharp"))
            throw new AssertionError("Unison instrument lost explicit written clef, key or B-sharp spelling");
        var concert = MuseScore.read(Xml.parse(stream(nativeXml.formatted(1))), null).staves().get(0).get(0);
        if (concert.opening().fifths() != 0 || concert.opening().clef().glyph() != 0xe050
                || concert.events().get(0).step() != 28 || concert.events().get(0).alteration() != 0)
            throw new AssertionError("Written overrides leaked into concert view");
    }

    private static void changeScale() throws Exception {
        String xml = """
                <score-partwise><part>
                  <measure><note><rest measure="yes"/><duration>4</duration><type>whole</type></note>
                    <barline location="right"><bar-style>light-light</bar-style></barline></measure>
                  <measure><print new-system="yes"/><attributes><clef><sign>F</sign><line>4</line></clef></attributes>
                    <note><rest measure="yes"/><duration>4</duration><type>whole</type></note></measure>
                </part></score-partwise>
                """;
        Scene scene = Layout.engrave(MusicXml.read(Xml.parse(stream(xml))), 105);
        Glyph warning = change(scene, .8);
        double edge = scene.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(l -> !l.stem() && l.x() == l.endX() && l.x() > warning.x()
                        && l.y() <= warning.y() && l.endY() >= warning.y())
                .mapToDouble(l -> l.x() - l.thickness() / 2).min().orElseThrow();
        if (edge < warning.x() + warning.clefWidth() + .1)
            throw new AssertionError("Clef intersects double rule");

        String nativeXml = """
                <museScore><Score><Style><smallClefMag>%s</smallClefMag></Style>
                  <Staff id="1"><Measure><voice><Rest><durationType>measure</durationType></Rest></voice>
                  <LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>
                  <Measure><voice><Clef><concertClefType>F</concertClefType></Clef>
                  <Rest><durationType>measure</durationType></Rest></voice></Measure></Staff>
                </Score></museScore>
                """;
        for (double scale : List.of(.65, .95)) {
            var score = MuseScore.read(Xml.parse(stream(nativeXml.formatted(scale))), null);
            change(Layout.engrave(score, 105), scale);
        }
    }

    private static Glyph change(Scene scene, double scale) {
        var signs = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() == 0xe062).toList();
        if (signs.size() != 2 || signs.get(0).scale() != scale || signs.get(1).scale() != 1)
            throw new AssertionError("Courtesy scale leaked into the next system " + signs);
        return signs.get(0);
    }

    private static void percussionClefs() throws Exception {
        String xml = """
                <museScore><Score><Part><Staff id="1"><StaffType group="percussion"><lines>1</lines></StaffType>
                <defaultClef>%s</defaultClef></Staff></Part><Staff id="1"><Measure><voice>%s
                <KeySig><concertKey>1</concertKey></KeySig><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>
                <Rest><durationType>measure</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        for (String type : List.of("PERC", "PERC2")) for (boolean explicit : List.of(false, true)) {
            String change = explicit ? "<Clef><concertClefType>" + type + "</concertClefType></Clef>" : "";
            Score score = MuseScore.read(Xml.parse(stream(xml.formatted(explicit ? "PERC" : type, change))), null);
            var bar = score.staves().get(0).get(0);
            boolean alternate = type.equals("PERC2");
            var signs = Layout.engrave(score, 100).ink().stream().filter(Glyph.class::isInstance)
                    .map(Glyph.class::cast).toList();
            var clef = signs.stream().filter(g -> g.clefWidth() > 0).findFirst().orElseThrow();
            var meter = signs.stream().filter(g -> g.code() == 0xe084).findFirst().orElseThrow();
            if (bar.lines() != 1 || clef.code() != (alternate ? 0xe06a : 0xe069)
                    || (clef.reach(-1) > 1.8) != alternate || signs.stream().anyMatch(g -> g.code() == 0xe262)
                    || Math.abs(meter.x() - clef.x() - (alternate ? 2.19 : 2.38)) > .05)
                throw new AssertionError("Percussion sign, staff lines or meter position changed");
        }
    }

    private static void compactTab() throws Exception {
        String nativeTab = """
                <museScore><Score><Part><Staff id="1">
                <StaffType group="tablature"><lines>%d</lines><lineDistance>1.5</lineDistance></StaffType>
                <defaultClef>%s</defaultClef></Staff></Part>
                <Staff id="1"><Measure><voice>%s<TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>
                <Rest><durationType>measure</durationType></Rest></voice>
                <LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>
                <Measure><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>
                </Staff></Score></museScore>
                """;
        for (int lines : List.of(4, 6)) for (String type : List.of("TAB4", "TAB", "TAB2", "TAB4_SERIF")) {
            for (boolean change : List.of(false, true)) {
                String explicit = change ? "<Clef><concertClefType>" + type + "</concertClefType></Clef>" : "";
                String xml = nativeTab.formatted(lines, change ? "TAB" : type, explicit);
                Score score = MuseScore.read(Xml.parse(stream(xml)), null);
                var scene = Layout.engrave(score, 120);
                var clefs = scene.ink().stream().filter(op -> op instanceof Glyph g && g.clefWidth() > 0)
                        .map(Glyph.class::cast).toList();
                boolean compact = type.startsWith("TAB4");
                int expected = switch (type) {
                    case "TAB2" -> 0xf40b;
                    case "TAB4_SERIF" -> 0xf40d;
                    default -> compact ? 0xe06e : 0xe06d;
                };
                if (clefs.size() != 1 || clefs.get(0).code() != expected
                        || score.staves().get(0).get(0).tabLines() != lines)
                    throw new AssertionError("TAB clef variant must be independent of the string count");
                Glyph clef = clefs.get(0);
                double meter = scene.ink().stream().filter(op -> op instanceof Glyph g && g.code() == 0xe084)
                        .mapToDouble(op -> ((Glyph) op).x()).min().orElseThrow();
                if ((meter - clef.x() < 2.5) != compact || (clef.reach(1) < 2.5) != compact)
                    throw new AssertionError("TAB clef width and skyline must follow the chosen glyph");
            }
        }
    }

    private static void cueSizes() throws Exception {
        String xml = """
                <score-partwise><defaults><appearance><note-size type="cue">65</note-size>
                <note-size type="large">120</note-size><note-size type="grace-cue">42</note-size>
                </appearance></defaults><part><measure><attributes>
                <clef additional="yes" size="cue"><sign>F</sign></clef>
                <clef additional="yes" size="grace-cue"><sign>F</sign></clef>
                <clef additional="yes" size="large"><sign>F</sign></clef>
                <clef additional="yes" size="full"><sign>F</sign></clef></attributes>
                <note><rest/><duration>4</duration></note></measure></part></score-partwise>
                """;
        var scene = Layout.engrave(MusicXml.read(Xml.parse(stream(xml))), 120);
        var scales = scene.ink().stream().filter(i -> i instanceof Glyph g && g.code() == 0xe062)
                .map(i -> ((Glyph) i).scale()).toList();
        if (!scales.equals(List.of(.65, .42, 1.2, 1.0)))
            throw new AssertionError("Additional clefs ignore appearance settings " + scales);
    }

    private static void staffClefs() throws Exception {
        String xml = """
                <score-partwise><part><measure><attributes><staves>2</staves>
                <clef number="1"><sign>G</sign></clef><clef number="2"><sign>F</sign></clef></attributes>
                <note><rest/><duration>4</duration></note></measure>
                <measure><attributes><clef %s><sign>C</sign><line>3</line></clef></attributes>
                <note><rest/><duration>4</duration></note></measure></part></score-partwise>
                """;
        for (String option : List.of("", "additional='yes'", "additional='yes' number='2'")) {
            var staves = MusicXml.read(Xml.parse(stream(xml.formatted(option)))).staves();
            var upper = staves.get(0).get(1).opening();
            var lower = staves.get(1).get(1).opening();
            boolean bottom = option.contains("number");
            if (upper.clef().glyph() != (option.isEmpty() ? 0xe05c : 0xe050) || lower.clef().glyph() != 0xe062
                    || upper.additional().size() != (option.isEmpty() || bottom ? 0 : 1)
                    || lower.additional().size() != (bottom ? 1 : 0))
                throw new AssertionError("An unnumbered clef must affect only the first staff");
        }
    }

    private static void additionalClefs() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>2</duration><type>half</type></note>";
        String extra = "<attributes><clef additional='yes' size='cue' default-y='-5' after-barline='%s'>"
                + "<sign>F</sign><line>2</line></clef></attributes>";
        String source = """
                <score-partwise><defaults><appearance><note-size type="cue">65</note-size></appearance></defaults>
                <part><measure><attributes><clef><sign>G</sign><line>2</line></clef></attributes>%s</measure>
                <measure>%s</measure><measure><print new-system="yes"/>%s</measure></part></score-partwise>
                """;
        for (String position : List.of("start", "mid", "no", "yes", "end", "split", "hidden")) {
            String cue = extra.formatted(position.equals("yes") ? "yes" : "no");
            String first = switch (position) {
                case "start" -> cue + note + note;
                case "mid" -> note + cue + note;
                case "end" -> note + note + cue;
                case "hidden" -> cue.replace("<clef ", "<clef print-object='no' ") + note + note;
                default -> note + note;
            };
            String second = switch (position) {
                case "split" -> "<print new-system='yes'/>" + cue;
                case "yes", "no" -> cue;
                default -> "";
            };
            var score = MusicXml.read(Xml.parse(stream(source.formatted(first, second + note + note, note + note))));
            var scene = Layout.engrave(score, 130);
            if (scene.anchors().stream().anyMatch(a -> Math.abs(a.y() - a.top() - 3) > .001))
                throw new AssertionError("An additional clef must leave primary pitches unchanged");
            var signs = scene.ink().stream().filter(i -> i instanceof Glyph g && g.code() == 0xe062)
                    .map(Glyph.class::cast).toList();
            if (signs.size() != (position.equals("hidden") ? 0 : 1))
                throw new AssertionError("An additional clef prints only once at its authored location");
            if (signs.isEmpty()) continue;
            Glyph sign = signs.get(0);
            if (sign.scale() != .65 || scene.anchors().stream().noneMatch(a -> Math.abs(a.top() + .5 - sign.y()) < .001))
                throw new AssertionError("Missing cue scale or additional clef offset");
            if (position.equals("no") || position.equals("yes")) {
                double rule = scene.ink().stream().filter(i -> i instanceof Line l && l.x() == l.endX() && !l.stem()
                        && l.y() < sign.y() && l.endY() > sign.y())
                        .mapToDouble(i -> ((Line) i).x()).min().orElseThrow();
                if (position.equals("yes") ? sign.x() <= rule : sign.x() + sign.clefWidth() >= rule)
                    throw new AssertionError("Wrong side of the barline for an additional clef");
            }
        }
    }

    private static void tabHeaders() throws Exception {
        String note = "<note><pitch><step>G</step><octave>3</octave></pitch><duration>4</duration>"
                + "<type>whole</type><notations><technical><string>3</string><fret>0</fret></technical></notations></note>";
        for (String print : List.of("", " print-object='yes'", " print-object='no'")) {
            String xml = "<score-partwise><part><measure><attributes><clef" + print + "><sign>TAB</sign></clef>"
                    + "</attributes>" + note + "</measure><measure><print new-system='yes'/>"
                    + note + "</measure></part></score-partwise>";
            Score score = MusicXml.read(Xml.parse(stream(xml)));
            Scene scene = Layout.engrave(score, 100);
            expectTab(scene, print.isEmpty() ? 1 : print.contains("yes") ? 2 : 0);
            if (scene.anchors().size() != 2 || scene.anchors().stream().anyMatch(a -> Math.abs(a.y() - a.top() - 3) > .001))
                throw new AssertionError("TAB clef visibility changed string placement");
        }
        String rest = "<Rest><durationType>measure</durationType></Rest>";
        for (int firstOnly : List.of(0, 1)) {
            String xml = "<museScore><Score><Style><hideTabClefAfterFirst>" + firstOnly
                    + "</hideTabClefAfterFirst></Style><Staff id='1'><Measure><voice>"
                    + "<Clef><concertClefType>TAB</concertClefType></Clef>" + rest
                    + "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>"
                    + rest + "</voice></Measure></Staff></Score></museScore>";
            expectTab(Layout.engrave(MuseScore.read(Xml.parse(stream(xml)), null), 100), 2 - firstOnly);
        }
    }

    private static void expectTab(Scene scene, int expected) {
        long count = scene.ink().stream().filter(ink -> ink instanceof Glyph g && g.code() == 0xe06d).count();
        if (count != expected) throw new AssertionError("Expected " + expected + " TAB clefs, got " + count);
    }

    private static ByteArrayInputStream stream(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    private static void expectHidden(Score score) {
        for (var bar : score.staves().get(0)) {
            var signature = bar.opening();
            if (signature.clef().bottomStep() != 18 || signature.fifths() != 1)
                throw new AssertionError("Hidden signature lost its pitch defaults");
        }
        for (Ink ink : Layout.engrave(score, 105).ink())
            if (ink instanceof Glyph g && (g.clefWidth() > 0 || g.code() == 0xe262))
                throw new AssertionError("Hidden signature leaked into engraving " + g);
    }

    private static void expect(Score score, List<Integer> glyphs, List<Integer> steps) {
        var clefs = score.staves().get(0).stream().map(b -> b.opening().clef()).toList();
        if (!clefs.stream().map(Score.Clef::glyph).toList().equals(glyphs)
                || !clefs.stream().map(Score.Clef::bottomStep).toList().equals(steps))
            throw new AssertionError("Incorrect clef signs or staff positions " + clefs);
        var drawn = Layout.engrave(score, 230).ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.clefWidth() > 0).map(Glyph::code).toList();
        if (!drawn.equals(glyphs)) throw new AssertionError("Missing or misplaced clef " + drawn);
    }
}

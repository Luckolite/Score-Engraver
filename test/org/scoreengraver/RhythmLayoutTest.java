package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class RhythmLayoutTest {
    static void run() throws Exception {
        nativeCrossBeams();
        beamGroups();
        tupletBreaks();
        tupletAppearance();
        octavesAndTuplets();
        octaveScopes();
        legacyOctavePosition();
    }

    private static void nativeCrossBeams() throws Exception {
        String xml = """
                <museScore version="4.0"><Score>
                  <Staff id="1"><Measure><voice>
                    <Chord><staffMove>1</staffMove><BeamMode>begin</BeamMode><durationType>16th</durationType>
                      <Note><pitch>48</pitch><tpc>14</tpc></Note></Chord>
                    <Chord><staffMove>1</staffMove><BeamMode>mid</BeamMode><durationType>16th</durationType>
                      <Note><pitch>52</pitch><tpc>18</tpc></Note></Chord>
                    <Chord><BeamMode>mid</BeamMode><durationType>16th</durationType>
                      <Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                    <Chord><BeamMode>end</BeamMode><durationType>16th</durationType>
                      <Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                  </voice></Measure></Staff>
                  <Staff id="2"><Measure><voice><Clef><concertClefType>F</concertClefType></Clef></voice></Measure></Staff>
                </Score></museScore>
                """;
        for (String input : new String[]{xml, xml.replace("staffMove", "move")}) {
            var root = Xml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.engrave(MuseScore.read(root, null), 96);
            check(scene.anchors().stream().filter(a -> a.staff() == 1).count() == 2, "native staff moves");
            var beams = scene.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
            double shaft = scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem())
                    .map(Scene.Line.class::cast).findFirst().orElseThrow().thickness();
            check(shaft == StemWidths.NATIVE_MODERN && beams.size() == 2
                    && beams.stream().allMatch(b -> Math.abs(b.yAt(b.endX() - shaft / 2) - b.yAt(b.x() + shaft / 2) + .5) < 1e-8),
                    "both beams follow hand contours at the native stem edges");
            for (var beam : beams) {
                long stems = scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.x() == l.endX()
                        && l.x() >= beam.x() && l.x() <= beam.endX()
                        && Math.min(l.y(), l.endY()) <= beam.yAt(l.x()) + Math.max(0, beam.thickness())
                        && Math.max(l.y(), l.endY()) >= beam.yAt(l.x()) + Math.min(0, beam.thickness())).count();
                check(stems == 4, "each cross-staff stem touches both beams");
            }
        }
    }

    private static void beamGroups() throws Exception {
        String start = "<measure><attributes><divisions>4</divisions>";
        String pitch = "<note><pitch><step>C</step><octave>4</octave></pitch>";
        String eighth = pitch + "<duration>2</duration><type>eighth</type>";
        String attack = eighth + "</note>";
        String held = pitch + "<duration>4</duration><type>quarter</type></note>";
        String sync = start + "</attributes>" + attack.repeat(3) + held + attack.repeat(3) + "</measure>";
        var pulses = Chord.plan(parse(sync).staves().get(0).get(0));
        check(pulses.stream().map(Chord::group).toList().equals(java.util.List.of(0, 0, 0, 1, 2, 2, 2)),
                "syncopation occupies the outside eighth of each half bar");
        String pair = pitch + "<duration>3</duration><type>eighth</type><dot/></note>";
        String across = start + "</attributes>" + held.replace(">4</duration>", ">6</duration>")
                .replace("</note>", "<dot/></note>") + pair.repeat(2) + held + "</measure>";
        var paired = Chord.plan(parse(across).staves().get(0).get(0));
        check(paired.get(1).group() == paired.get(2).group(), "dotted pair across mid-bar");
        String broken = sync.replaceFirst("<type>eighth</type>", "<type>eighth</type><beam>end</beam>");
        var separated = Chord.plan(parse(broken).staves().get(0).get(0));
        check(separated.get(0).group() != separated.get(1).group(), "respect explicit beam boundary");
        String tagged = start + "</attributes>" + eighth + "<beam>begin</beam></note>" + eighth
                + "<beam>end</beam></note></measure>";
        String bare = start + "</attributes>" + (eighth + "</note>").repeat(2) + "</measure>";
        var spelled = parse(tagged + bare).staves().get(0);
        check(Chord.plan(spelled.get(1)).stream().map(Chord::group).distinct().count() == 2,
                "preserve separate flags after a written group without encoding declaration");
        var other = parse(tagged + bare.replace("<type>", "<voice>2</voice><type>")).staves().get(0);
        check(Chord.plan(other.get(1)).stream().map(Chord::group).distinct().count() == 1,
                "another voice retains inferred beams");
        String five = start + "<time><beats>5</beats><beat-type>4</beat-type></time></attributes>"
                + (pitch + "<duration>2</duration><type>eighth</type></note>").repeat(10) + "</measure>";
        var groups = Chord.plan(parse(five).staves().get(0).get(0)).stream().map(Chord::group).toList();
        check(groups.equals(java.util.List.of(0, 0, 0, 0, 0, 0, 1, 1, 1, 1)), "5/4 regular eighths");
        String three = start + "<time><beats>3</beats><beat-type>8</beat-type></time></attributes>"
                + (pitch + "<duration>1</duration><type>16th</type></note>").repeat(6) + "</measure>";
        check(Chord.plan(parse(three).staves().get(0).get(0)).stream().map(Chord::group).distinct().count() == 1,
                "3/8 primary beam");
        String bridge = start + "<staves>2</staves><clef number='2'><sign>F</sign><line>4</line></clef></attributes>"
                + pitch + "<duration>3</duration><voice>5</voice><type>eighth</type><dot/><staff>2</staff>"
                + "<beam>begin</beam></note>" + pitch + "<duration>1</duration><voice>5</voice>"
                + "<type>16th</type><staff>1</staff><beam>end</beam>"
                + "<beam number='2'>backward hook</beam></note></measure>";
        Scene scene = Layout.engrave(parse(bridge), 96);
        var beams = scene.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
        check(beams.size() == 2 && beams.get(1).endX() < beams.get(1).x(), "cross-staff backward hook");
        check(scene.anchors().size() == 2 && scene.anchors().stream().allMatch(a ->
                a.staff() == 0 ? a.stem() == -1 && a.y() < beams.get(0).top()
                        : a.stem() == 1 && a.y() > beams.get(0).bottom()), "opposed stems");
        check(scene.ink().stream().noneMatch(i -> i instanceof Scene.Glyph g && g.flag()), "no extra flags");
        var main = beams.get(0);
        var hook = beams.get(1);
        check(main.endY() < main.y() && Math.abs((main.endY() - main.y()) / (main.endX() - main.x())
                - (hook.endY() - hook.y()) / (hook.endX() - hook.x())) < 1e-8, "parallel rising beam and hook");
        var separate = Layout.engrave(parse(bridge.replaceFirst("<voice>5", "<voice>6")), 96);
        check(separate.ink().stream().noneMatch(Scene.Beam.class::isInstance), "independent voices");
        String phrased = bridge.replace("</attributes>", "<staff-details number='2'><staff-size>%d</staff-size>"
                + "</staff-details></attributes>").replace("<beam>begin</beam></note>",
                "<beam>begin</beam><notations><slur type='start' placement='above'/></notations></note>")
                .replace("<beam number='2'>backward hook</beam></note>",
                        "<beam number='2'>backward hook</beam><notations><slur type='stop'/></notations></note>");
        for (int percent : new int[]{65, 125}) {
            var mixed = Layout.engrave(parse(phrased.formatted(percent)), 96);
            double factor = percent / 100.;
            var strips = mixed.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
            check(strips.size() == 2 && strips.stream().allMatch(b -> Math.abs(Math.abs(b.thickness())
                    - .5 * Math.max(1, factor)) < 1e-8), "shared beam uses a consistent thickness");
            var stems = mixed.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem())
                    .map(Scene.Line.class::cast).toList();
            check(stems.size() == 2 && stems.stream().anyMatch(l -> Math.abs(l.thickness() - .12 * factor) < 1e-8),
                    "mixed-scale stems retain their staff thickness");
            var primary = strips.get(0);
            check(Math.abs(primary.x() - stems.get(0).x() + stems.get(0).thickness() / 2) < 1e-8
                    && Math.abs(primary.endX() - stems.get(1).x() - stems.get(1).thickness() / 2) < 1e-8
                    && Math.abs(strips.get(1).x() - primary.endX()) < 1e-8,
                    "beam and backward hook reach the outside edges of unequal stems");
            check(SlurAudit.clear(mixed), "mixed-scale cross-staff slur clears both hands");
        }
        var original = new Scene.Curve(CurveKind.SLUR, 3, 4, 23, 6, -2, -3, .2);
        var scaled = (Scene.Curve) ScaledObstacles.collect(java.util.List.of(
                new Scene.Scaled(5, 7, .65, java.util.List.of(original)))).get(0);
        for (int i = 0; i <= 8; i++) {
            double t = i / 8.;
            check(Math.abs(scaled.xAt(t) - (5 + .65 * original.xAt(t))) < 1e-8
                    && Math.abs(scaled.yAt(t) - (7 + .65 * original.yAt(t))) < 1e-8,
                    "scaled curve obstacle matches its rendered outline geometry");
        }
    }

    private static Scene.TupletMark firstTuplet(Scene scene) {
        return scene.ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).findFirst().orElseThrow();
    }

    private static void tupletAppearance() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>eighth</type>";
        String tuplet = "<tuplet type='start' bracket='yes' placement='above' %s>%s</tuplet>";
        String xml = "<measure>" + note + "<notations>" + tuplet + "</notations></note>"
                + note + "</note>" + note + "<notations><tuplet type='stop'/></notations></note></measure>";
        var plain = firstTuplet(Layout.engrave(parse(xml.formatted("", "")), 110));
        var styled = Layout.engrave(parse(xml.formatted("color='#804080C0' relative-x='5' relative-y='20' line-shape='curved'",
                "<tuplet-actual><tuplet-number color='#008000' font-size='large' font-style='normal'>3</tuplet-number></tuplet-actual>")), 110);
        var mark = firstTuplet(styled);
        check(mark.appearance().color() == 0x804080c0 && mark.appearance().numberColor() == 0xff008000
                && mark.appearance().curved() && mark.appearance().bold() && !mark.appearance().italic(),
                "Independent tuplet bracket and number styling");
        check(Math.abs(mark.left() - plain.left() - .5) < 1e-6 && mark.size() > plain.size(),
                "Authored tuplet x position and number size");
        check(mark.y() < plain.y() - 1, "Authored tuplet vertical offset");
        String svg = Svg.render(styled, new byte[0]);
        check(svg.contains("color='#4080c0'") && svg.contains("color='#008000'") && svg.matches("(?s).*d=\u0027M[^\u0027]*C[^\u0027]*\u0027.*"),
                "Curved colored tuplet engraving");
        var typed = Layout.engrave(parse(xml.formatted("show-number='both' show-type='both'",
                "<tuplet-actual><tuplet-number>3</tuplet-number><tuplet-type>eighth</tuplet-type><tuplet-dot/></tuplet-actual>"
                + "<tuplet-normal><tuplet-number>2</tuplet-number><tuplet-type>quarter</tuplet-type></tuplet-normal>")), 110);
        var typedMark = firstTuplet(typed);
        check(typedMark.label().equals("3 \ueca7 \uecb7:2 \ueca5"), "Independent written tuplet beat glyphs and numbers");
        String typedSvg = Svg.render(typed, new byte[0]);
        check(typedSvg.contains("&#60581;") && typedSvg.contains("&#60599;") && typedSvg.contains("&#60583;"),
                "Music-font tuplet label and augmentation dot in SVG");
        var typesOnly = firstTuplet(Layout.engrave(parse(xml.formatted("show-number='none' show-type='actual'", "")), 110));
        check(typesOnly.label().equals("\ueca7"), "Tuplet note symbols can be displayed without numbers");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes><bracketType>1</bracketType>
                  <direction>up</direction><color r="64" g="128" b="192"/>
                  <Number><color r="32" g="80" b="16"/><fontStyle>0</fontStyle></Number>%s</Tuplet>
                %s<endTuplet/></voice></Measure></Staff></Score></museScore>
                """;
        String chord = "<Chord><durationType>eighth</durationType><Note><pitch>67</pitch></Note></Chord>";
        var nativeScore = nativeScore(nativeXml.formatted("", chord.repeat(3)));
        var nativeMark = firstTuplet(Layout.engrave(nativeScore, 90));
        check(nativeMark.label().equals("3") && nativeMark.appearance().numberColor() == 0xff205010
                && nativeMark.appearance().color() == 0xff4080c0 && !nativeMark.appearance().bold(),
                "Native tuplet number appearance retains automatic number");
        var hidden = nativeScore(nativeXml.formatted("<visible>0</visible>", chord.repeat(3)));
        check(Layout.engrave(hidden, 90).ink().stream().noneMatch(Scene.TupletMark.class::isInstance)
                && hidden.staves().get(0).get(0).events().equals(nativeScore.staves().get(0).get(0).events()),
                "Hidden native tuplet preserves scaled duration");
    }

    private static void tupletBreaks() throws Exception {
        String opening = "<measure><attributes><divisions>3</divisions></attributes>";
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>eighth</type>";
        String start = note + "<notations><tuplet type='start' placement='below' bracket='yes' show-number='both'/>"
                + "</notations></note>";
        String stop = note + "<notations><tuplet type='stop'/></notations></note>";
        String ascending = opening + start + note + "</note>" + stop.replace(">G<", ">A<") + "</measure>";
        var up = firstTuplet(Layout.engrave(parse(ascending), 110));
        check(up.rise() == -.5 && up.yAt(up.left()) == up.y() + .25 && up.yAt(up.right()) == up.y() - .25,
                "below bracket follows upward step");
        String descending = ascending.replace(">A<", ">F<").replace("below", "above").replace("eighth", "quarter");
        var down = firstTuplet(Layout.engrave(parse(descending), 110));
        check(down.above() && down.rise() == .5, "above bracket follows downward step");
        String leap = ascending.replace(">A</step><octave>4", ">A</step><octave>6").replace("eighth", "quarter");
        var steep = firstTuplet(Layout.engrave(parse(leap), 110));
        check(steep.rise() < 0 && steep.rise() >= -1.5, "limit steep bracket");
        var moved = new java.util.ArrayList<Scene.Ink>();
        moved.add(up);
        StaffShift.move(moved, new java.util.ArrayList<>(), 3, 7);
        var shifted = (Scene.TupletMark) moved.get(0);
        check(shifted.rise() == up.rise() && shifted.yAt(up.left() + 3) == up.yAt(up.left()) + 7,
                "preserve slope when positioning staff");
        String beamed = ascending.replace("below", "above").replace("<type>eighth</type>",
                "<type>eighth</type><stem>up</stem>").replaceFirst("<notations>", "<beam>begin</beam><notations>")
                .replace("</stem></note>", "</stem><beam>continue</beam></note>")
                .replace("</stem><notations>", "</stem><beam>end</beam><notations>");
        Scene group = Layout.engrave(parse(beamed), 110);
        var markAbove = firstTuplet(group);
        var beam = group.ink().stream().filter(Scene.Beam.class::isInstance)
                .map(Scene.Beam.class::cast).findFirst().orElseThrow();
        double gap = beam.y() - markAbove.yAt(beam.x());
        check(gap >= 1 && markAbove.rise() < 0
                && Math.abs(gap - (beam.endY() - markAbove.yAt(beam.endX()))) < .001, "bracket parallel to beam");
        String joined = opening + start + "</measure><measure>" + note + "</note>" + stop + "</measure>";
        Scene scene = Layout.engrave(parse(joined), 110);
        var marks = scene.ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).toList();
        check(marks.size() == 1 && marks.get(0).label().equals("3:2") && !marks.get(0).above()
                && marks.get(0).leftHook() && marks.get(0).rightHook(), "joined tuplet across barline");
        var pages = Layout.pages(parse(joined.replace("</measure><measure>", "</measure><measure><print new-page='yes'/>")),
                110, 80);
        check(pages.size() == 2, "tuplet page turn");
        for (var page : pages) {
            var mark = page.scene().ink().stream().filter(Scene.TupletMark.class::isInstance)
                    .map(Scene.TupletMark.class::cast).findFirst().orElseThrow();
            check(mark.rise() == 0 && mark.leftHook() == (page.first() == 0) && mark.rightHook() == (page.first() == 1)
                    && mark.label().isEmpty() == (page.first() == 1), "open fragment ends and single label");
        }
        Score truncated = parse(joined.replace(stop, note + "</note>"));
        check(truncated.staves().get(0).stream().allMatch(b -> b.tuplets().isEmpty()), "unclosed MusicXML span");
        String hidden = joined.replace("bracket='yes'", "bracket='no'").replace("'both'", "'none'");
        check(Layout.engrave(parse(hidden), 110).ink().stream().noneMatch(Scene.TupletMark.class::isInstance),
                "explicitly suppressed tuplet");
        String inner = "<tuplet type='start' number='2' bracket='yes' show-number='both' placement='below'>"
                + "<tuplet-actual><tuplet-number>5</tuplet-number></tuplet-actual>"
                + "<tuplet-normal><tuplet-number>4</tuplet-number></tuplet-normal></tuplet>";
        String nested = opening + start + note + "<notations>" + inner + "</notations></note>"
                + (note + "</note>").repeat(3) + note + "<notations><tuplet number='2' type='stop'/></notations></note>"
                + stop + "</measure>";
        var layer = Layout.engrave(parse(nested), 110).ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).toList();
        check(layer.size() == 2 && layer.get(0).label().equals("5:4") && layer.get(1).label().equals("3:2")
                && layer.get(1).y() - layer.get(0).y() > 2, "separate inner and outer brackets");
    }

    private static void octaveScopes() throws Exception {
        String first = "<note><pitch><step>C</step><octave>6</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type></note>";
        String second = first.replace("<octave>6", "<octave>4").replace("<voice>1", "<voice>2");
        String start = "<direction><direction-type><octave-shift type='down' number='1'/></direction-type>"
                + "<voice>1</voice></direction>";
        String stop = start.replace("type='down'", "type='stop'");
        String other = start.replace("type='down'", "type='up' size='15'").replace("<voice>1", "<voice>2");
        String endOther = other.replace("type='up'", "type='stop'");
        var score = parse("<measure>" + start + first.repeat(3) + stop + first
                + "<backup><duration>4</duration></backup>" + second + other + second.repeat(2) + endOther + second
                + "</measure>");
        var notes = score.staves().get(0).get(0).events();
        check(notes.stream().filter(e -> e.voice().equals("1")).map(Event::step).toList()
                .equals(java.util.List.of(35, 35, 35, 42)), "octave range retains its own voice");
        check(notes.stream().filter(e -> e.voice().equals("2")).map(Event::step).toList()
                .equals(java.util.List.of(28, 42, 42, 28)), "overlapping reused number resolves a separate voice");
        var fragments = Scene.leaves(Layout.engrave(score, 100).ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).toList();
        check(fragments.size() == 2 && fragments.stream().allMatch(Scene.Ottava::end)
                && fragments.stream().anyMatch(Scene.Ottava::below)
                && fragments.stream().anyMatch(o -> !o.below()), "independent printed octave ranges");

        // A numbered voice scope adds to the staff-wide shift and ends independently.
        String outer = start.replace("<voice>1</voice>", "");
        String inner = start.replace("number='1'", "number='2' size='15'");
        String innerEnd = inner.replace("type='down'", "type='stop'").replace("<voice>1</voice>", "");
        var nested = parse("<measure>" + outer + first + inner + first + innerEnd + first
                + outer.replace("type='down'", "type='stop'") + first + "</measure>");
        check(nested.staves().get(0).get(0).events().stream().map(Event::step).toList()
                .equals(java.util.List.of(35, 21, 35, 42)), "nested range restores underlying shift");

        // A hidden octave line still changes the displayed pitch.
        var hidden = parse("<measure>" + start.replace("<direction>", "<direction print-object='no'>")
                + first + stop + first + "</measure>");
        check(hidden.staves().get(0).get(0).events().stream().map(Event::step).toList()
                .equals(java.util.List.of(35, 42)), "hidden octave shift retains pitch meaning");
        check(Scene.leaves(Layout.engrave(hidden, 80).ink()).noneMatch(Scene.Ottava.class::isInstance),
                "hidden octave shift has no printed fragment");

        // Offsets address musical time, even when the direction appears after notes.
        var delayed = parse("<measure>" + first + first
                + start.replace("<voice>", "<offset>-2</offset><voice>") + stop + first + "</measure>");
        check(delayed.staves().get(0).get(0).events().stream().map(Event::step).toList()
                .equals(java.util.List.of(35, 35, 42)), "octave shift endpoints sorted by written time");
        var styled = parse("<measure>" + start.replace("number='1'", "number='1' dash-length='9' space-length='7'"
                + " font-size='15' relative-x='5' default-y='80'") + first.repeat(2) + stop + "</measure>");
        var printed = Scene.leaves(Layout.engrave(styled, 80).ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        double glyphSize = styled.paper().spaceMm() * OctaveGlyph.SIZE * 72 / 25.4;
        check(Math.abs(printed.style().glyphScale() - 15 / glyphSize) < 1e-8 && printed.style().line().stroke().ink() == .9
                && printed.style().line().stroke().gap() == .7, "authored MusicXML octave line style");

        String continuation = start.replace("type='down'", "type='continue' color='#0033CC' dash-length='9' relative-x='5'");
        String split = "<measure>" + start + first.repeat(2) + "</measure><measure><print new-system='yes'/>"
                + continuation + first.repeat(2) + stop + first + "</measure>";
        var continued = parse(split);
        var splitNotes = continued.staves().get(0).stream().flatMap(bar -> bar.events().stream())
                .map(Event::step).toList();
        check(splitNotes.equals(java.util.List.of(35, 35, 35, 35, 42)), "continuation leaves octave pitch scope intact");
        var splitFragments = Scene.leaves(Layout.engrave(continued, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(splitFragments.size() == 2 && !splitFragments.get(0).end()
                && splitFragments.get(1).end() && splitFragments.get(1).label().equals("8va")
                && splitFragments.get(1).argb() == 0xff0033cc
                && splitFragments.get(1).style().line().stroke().ink() == .9
                && splitFragments.get(1).style().line().stroke().gap() == StrokePattern.OCTAVE.gap(),
                "written continuation updates the next fragment's appearance");
        var hiddenOpening = parse(split.replace(start, start.replace("<direction>", "<direction print-object='no'>")));
        check(Scene.leaves(Layout.engrave(hiddenOpening, 100).ink()).noneMatch(Scene.Ottava.class::isInstance),
                "a continuation inherits an invisible opening range");
        var hiddenContinuation = parse(split.replace(continuation,
                continuation.replace("<direction>", "<direction print-object='no'>")));
        var firstOnly = Scene.leaves(Layout.engrave(hiddenContinuation, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(firstOnly.size() == 1 && !firstOnly.get(0).end(), "authored hidden continuation suppresses only its fragment");
        var reflowed = Scene.leaves(Layout.engrave(Reflow.ALL.apply(continued, false), 180).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(reflowed.size() == 1 && reflowed.get(0).argb() == NoteColors.BLACK,
                "reflow does not add a redundant octave fragment");

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note></Chord>";
        String nativeOpen = "<museScore><Score><Staff><Measure><voice>";
        String nativeClose = "</voice></Measure></Staff></Score></museScore>";
        String openOne = "<Spanner type='Ottava'><Ottava><subtype>8va</subtype></Ottava>"
                + "<next><location><fractions>1/2</fractions></location></next></Spanner>";
        String openTwo = openOne.replace("8va", "15mb");
        String close = "<Spanner type='Ottava'><prev><location><fractions>-1/2</fractions></location></prev></Spanner>";
        var nativeOverlap = nativeScore(nativeOpen + openOne + chord + openTwo + chord
                + close + chord + close + chord + nativeClose);
        var nativeFragments = Scene.leaves(Layout.engrave(nativeOverlap, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(nativeFragments.size() == 2 && nativeFragments.get(0).label().equals("8va")
                && nativeFragments.get(1).label().equals("15mb")
                && nativeFragments.get(0).endX() < nativeFragments.get(1).endX(),
                "native octave brackets match reciprocal locations");
        var legacyOverlap = nativeScore(nativeOpen + "<Ottava id='3'><subtype>8va</subtype></Ottava>" + chord
                + "<Ottava id='4'><subtype>15mb</subtype></Ottava>" + chord + "<endSpanner id='3'/>" + chord
                + "<endSpanner id='4'/>" + chord + nativeClose);
        var legacyFragments = Scene.leaves(Layout.engrave(legacyOverlap, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(legacyFragments.size() == 2 && legacyFragments.get(0).label().equals("8va")
                && legacyFragments.get(1).label().equals("15mb"), "legacy octave ids match non-LIFO endpoints");
        var hiddenNative = nativeScore(nativeOpen + openOne.replace("<Ottava>", "<Ottava><visible>0</visible>")
                + chord.repeat(2) + close + chord + nativeClose);
        check(Scene.leaves(Layout.engrave(hiddenNative, 100).ink()).noneMatch(Scene.Ottava.class::isInstance),
                "native hidden octave scope has no printed fragment");
    }

    private static void legacyOctavePosition() throws Exception {
        String source = """
                <museScore version="2.06"><Score>
                  <Staff id="1"><Measure><Rest><durationType>quarter</durationType></Rest></Measure></Staff>
                  <Staff id="2"><Measure><Ottava id="1"><subtype>8va</subtype>%s</Ottava>
                    <Chord><move>-1</move><durationType>quarter</durationType>
                      <Note><pitch>72</pitch><tpc>14</tpc></Note></Chord>
                    <endSpanner id="1"/>
                  </Measure></Staff>
                </Score></museScore>
                """;
        String segment = "<Segment><subtype>0</subtype><pos x='60' y='-12'/></Segment>";
        Score positioned = nativeScore(source.formatted(segment));
        var upper = positioned.staves().get(0).get(0);
        var lower = positioned.staves().get(1).get(0);
        check(upper.events().stream().anyMatch(e -> e.step() != null) && lower.events().isEmpty(),
                "cross-staff note keeps its written staff");
        check(upper.directions().stream().noneMatch(d -> d.mark() == Mark.OCTAVE)
                && lower.directions().stream().anyMatch(d -> d.mark() == Mark.OCTAVE
                && d.placement().staffY() == -12 && !d.placement().automatic()),
                "a fixed legacy octave remains on its authored staff");
        var scene = Layout.engrave(positioned, 100);
        var rules = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        var octave = Scene.leaves(scene.ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(Math.abs(octave.y() - rules.get(5) + 12) < 1e-8 && octave.end()
                && rules.get(5) - rules.get(4) >= 12
                && octave.style().edgeAligned()
                && octave.style().glyphBaseline(false) == OctaveGlyph.ASCENT * octave.style().glyphScale(),
                "legacy octave keeps its source vertical position and reserves inter-staff clearance");
        Score automatic = nativeScore(source.formatted(""));
        check(automatic.staves().get(0).get(0).directions().stream().anyMatch(d -> d.mark() == Mark.OCTAVE),
                "unpositioned octave still follows cross-staff notes");
        var below = nativeScore(source.formatted(segment.replace("-12", "8")).replace("8va", "8vb"));
        var belowScene = Layout.engrave(below, 100);
        var belowRules = Scene.leaves(belowScene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        var belowOctave = Scene.leaves(belowScene.ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(belowOctave.below() && Math.abs(belowOctave.y() - belowRules.get(5) - 8) < 1e-8
                && belowOctave.style().edgeAligned()
                && belowOctave.style().glyphBaseline(true) == .05 * belowOctave.style().glyphScale(),
                "legacy below-staff octave position uses the staff top as its origin");
    }

    private static void octavesAndTuplets() throws Exception {
        String eighth = "<note><pitch><step>C</step><octave>6</octave></pitch><duration>1</duration>"
                + "<type>eighth</type><time-modification><actual-notes>3</actual-notes>"
                + "<normal-notes>2</normal-notes></time-modification>";
        String triplet = eighth + "<notations><tuplet type='start' bracket='yes'/></notations></note>"
                + eighth + "</note>" + eighth + "<notations><tuplet type='stop'/></notations></note>";
        String shift = "<direction><direction-type><octave-shift type='down' size='8'/></direction-type></direction>";
        Score score = parse("<measure><attributes><divisions>3</divisions></attributes>" + shift + triplet
                + "</measure><measure>" + triplet + shift.replace("down", "stop") + triplet + "</measure>");
        var bars = score.staves().get(0);
        check(bars.get(0).events().get(0).step() == 35 && bars.get(1).events().get(3).step() == 42,
                "octave shift and restore");
        check(bars.get(1).tuplets().size() == 2 && bars.get(1).tuplets().get(0).end().equals(new Time(1, 1)),
                "written triplet span");
        var scene = Layout.engrave(score, 100);
        check(scene.ink().stream().filter(Scene.TupletMark.class::isInstance).count() == 3, "tuplet labels");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.end()
                && o.label().equals("8va") && !o.below()), "octave line");
        String nativeShift = """
                <museScore><Score><Style><ottavaNumbersOnly>1</ottavaNumbersOnly></Style>
                <Staff><Measure><voice>
                  <Spanner type="Ottava"><Ottava><subtype>15mb</subtype>%s</Ottava></Spanner>
                  <Chord><durationType>quarter</durationType><Note><pitch>48</pitch></Note></Chord>
                  <Spanner type="Ottava"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (boolean abbreviated : new boolean[] {true, false}) {
            String override = abbreviated ? "" : "<numbersOnly>0</numbersOnly>";
            var shifted = Layout.engrave(nativeScore(nativeShift.formatted(override)), 80);
            String label = abbreviated ? "15" : "15mb";
            check(shifted.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.end()
                    && o.below() && o.label().equals(label)), "octave style preserves direction and local override");
            check(Svg.render(shifted, new byte[0]).contains("&#" + (abbreviated ? 0xe514 : 0xe51d) + ";"),
                    "octave sign uses its music glyph");
        }
        var savedModern = nativeShift.formatted("").replace("<museScore>",
                "<museScore version='4.70'><programVersion>4.7.5</programVersion>")
                .replace("<Style><ottavaNumbersOnly>1</ottavaNumbersOnly></Style>", "");
        check(Layout.engrave(nativeScore(savedModern), 80).ink().stream().anyMatch(op -> op instanceof Scene.Ottava o
                && o.label().equals("15")), "saved modern native files inherit numeric octave labels");
        String styledShift = nativeShift.formatted("""
                <lineStyle>solid</lineStyle><lineWidth>0.28</lineWidth>
                <endHookType>1</endHookType><endHookHeight>-2.1</endHookHeight>
                <beginText><text>lower</text></beginText>
                """);
        var authored = Layout.engrave(nativeScore(styledShift), 80);
        var octaveLine = authored.ink().stream().filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(octaveLine.label().equals("lower") && octaveLine.style().line().stroke().solid()
                && Math.abs(octaveLine.style().line().width() - .28) < 1e-8
                && Math.abs(octaveLine.style().line().end().up() - 2.1) < 1e-8, "custom octave label and stroke");
        var large = Layout.engrave(nativeScore(styledShift.replace("<ottavaNumbersOnly>",
                "<ottavaMusicalSymbolSize>15</ottavaMusicalSymbolSize><ottavaNumbersOnly>")), 80);
        check(large.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.style().glyphScale() == 1.5),
                "native octave music symbol size");
        var bare = Layout.engrave(nativeScore(styledShift.replace(
                "<Style><ottavaNumbersOnly>1</ottavaNumbersOnly></Style>", "")), 80);
        check(bare.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.style().glyphScale() == 1.25),
                "native octave size without an authored style");
        var offset = Layout.engrave(nativeScore(styledShift.replace("<endHookHeight>-2.1</endHookHeight>",
                "<endHookHeight>-2.1</endHookHeight><Segment><off2 x='-1.2' y='0'/></Segment>")), 80);
        var shortened = offset.ink().stream().filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(Math.abs(octaveLine.endX() - shortened.endX() - 1.2) < 1e-8, "authored octave endpoint offset");
        var hiddenLine = Layout.engrave(nativeScore(styledShift.replace("<lineWidth>", "<lineVisible>0</lineVisible><lineWidth>")), 80);
        check(hiddenLine.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o
                && !o.style().visible() && o.label().equals("lower")), "octave line visibility independent of label");
        var continuation = nativeShift.formatted("""
                <beginText><text><sym>quindicesima</sym></text></beginText>
                <continueText><text><sym>quindicesimaBassa</sym></text></continueText>
                """).replace("<Spanner type=\"Ottava\"><prev/></Spanner>",
                "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>"
                        + "<Chord><durationType>quarter</durationType><Note><pitch>48</pitch></Note></Chord>"
                        + "<Spanner type=\"Ottava\"><prev/></Spanner>");
        var fragments = Scene.leaves(Layout.engrave(nativeScore(continuation), 80).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(fragments.size() == 2 && fragments.get(0).label().equals("15") && !fragments.get(0).end()
                && fragments.get(1).label().equals("15mb") && fragments.get(1).end()
                && fragments.get(0).style().line().end().equals(DirectionLine.End.NONE), "authored octave continuation");
        String nativeDefault = continuation.replace("<beginText><text><sym>quindicesima</sym></text></beginText>", "")
                .replace("<continueText><text><sym>quindicesimaBassa</sym></text></continueText>", "");
        var repeated = Scene.leaves(Layout.engrave(nativeScore(nativeDefault), 80).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(repeated.size() == 2 && repeated.stream().allMatch(o -> o.label().equals("15")),
                "native octave labels repeat their default across systems");
        String nativeStyle = nativeDefault.replace("</Style>",
                "<ottava15MBnoText>&lt;sym&gt;quindicesimaBassa&lt;/sym&gt;</ottava15MBnoText>"
                        + "<ottava15MBnoContinueText></ottava15MBnoContinueText></Style>");
        var styled = Scene.leaves(Layout.engrave(nativeScore(nativeStyle), 80).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(styled.size() == 2 && styled.get(0).label().equals("15mb") && styled.get(1).label().isEmpty(),
                "native global octave style preserves independent opening and continuation text");
        for (double length : new double[] {.4, 1.2, 4.69, 17.84, 101.2}) {
            var pattern = StrokePattern.octave(length);
            if (length < 1.3) check(pattern.solid(), "short octave stroke stays visible");
            else {
                double repeats = (length - pattern.ink()) / (pattern.ink() + pattern.gap());
                check(repeats >= 1 && Math.abs(repeats - Math.rint(repeats)) < 1e-8,
                        "last octave dash ends at the hook");
            }
        }
        var boundary = Layout.engrave(parse("<measure><attributes><divisions>3</divisions></attributes>"
                + shift + triplet + "</measure><measure>" + shift.replace("down", "stop")
                + triplet + "</measure>"), 100);
        double last = boundary.anchors().get(2).x(), next = boundary.anchors().get(3).x();
        check(boundary.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.end()
                && o.endX() > last && o.endX() < next && boundary.ink().stream().anyMatch(
                part -> part instanceof Scene.Line l && l.x() == l.endX() && !l.stem()
                        && l.x() > o.endX() && l.x() < next)), "octave hook precedes the barline");
    }
}

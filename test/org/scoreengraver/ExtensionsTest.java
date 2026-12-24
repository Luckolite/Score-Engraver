package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Extension.Kind.*;

/** Cross-page extensions and isolated signs in both import formats. */
final class ExtensionsTest {
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Extension regression");
    }

    private static List<ExtensionLine> lines(Scene scene) {
        return Scene.leaves(scene.ink()).filter(ExtensionLine.class::isInstance).map(ExtensionLine.class::cast).toList();
    }

    private static long symbols(Scene scene, int code) {
        return Scene.leaves(scene.ink()).filter(i -> i instanceof Glyph g && g.code() == code).count();
    }

    private static void nativeExtensionFontScope() throws Exception {
        String template = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Style><spatium>%s</spatium><smallStaffMag>0.7</smallStaffMag>
                    <%sFontSpatiumDependent>%d</%sFontSpatiumDependent></Style>
                <Part><Staff id="1"><StaffType group="pitched"><small>%d</small></StaffType></Staff>
                <Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                 <Spanner type="%s"><%s><beginText>%s</beginText><continueText>Again</continueText><lineVisible>1</lineVisible></%s>
                    <next><location><fractions>3/4</fractions></location></next></Spanner>
                 <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                 <Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                 <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                 <Spanner type="%s"><prev><location><fractions>-3/4</fractions></location></prev></Spanner>
                 <Chord><durationType>quarter</durationType><Note><pitch>72</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String[][] kinds = {{"TextLine", "textLine"}, {"Pedal", "pedal"},
                {"GradualTempoChange", "tempoChange"}, {"PalmMute", "palmMute"}, {"LetRing", "letRing"}};
        for (String[] kind : kinds) for (int dependent : new int[]{0, 1}) for (int small : new int[]{0, 1}) {
            String source = template.formatted(1.25, kind[1], dependent, kind[1], small, kind[0], kind[0], "Label", kind[0], kind[0]);
            var score = TestScores.nativeScore(source);
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            double staff = scene.anchors().get(0).staffScale();
            boolean system = kind[0].equals("GradualTempoChange");
            double factor = dependent == 0 ? TextMetrics.nativePhysicalScale(score.paper().spaceMm(), staff) : system ? 1 / staff : 1;
            var label = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                    .filter(l -> l.value().equals("Label")).findFirst().orElseThrow();
            TestScores.check(Math.abs(label.style().size() - (system ? 2.4 : 2) * factor) < 1e-8,
                    "native line label physical font scope: " + kind[0]);
            var opening = score.staves().get(0).get(0).directions().stream()
                    .filter(d -> d.extension() != null && !d.extension().action().closes()).findFirst().orElseThrow();
            var resolved = NativeTextSizing.extensionAtStaff(opening, staff, score.paper().spaceMm());
            double width = (kind[0].equals("TextLine") || system ? .15 : .11) / (system ? staff : 1);
            TestScores.check(Math.abs(resolved.extension().line().width() - width) < 1e-8
                            && lines(scene).stream().allMatch(line -> Math.abs(line.line().width() - width) < 1e-8),
                    "physical text size does not change local line thickness; tempo change uses score space");
        }
        for (int dependent : new int[]{0, 1}) for (int small : new int[]{0, 1}) {
            var hairpin = TestScores.nativeScore(template.formatted(1.25, "hairpin", dependent, "hairpin", small,
                    "HairPin", "HairPin", "cresc.", "HairPin", "HairPin").replace("<HairPin><beginText>", "<HairPin><subtype>2</subtype><beginText>"));
            var scene = Layout.pages(hairpin, hairpin.paper()).get(0).scene();
            double factor = dependent == 0 ? TextMetrics.nativePhysicalScale(hairpin.paper().spaceMm(), scene.anchors().get(0).staffScale()) : 1;
            var label = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                    .filter(l -> l.value().equals("cresc.")).findFirst().orElseThrow();
            TestScores.check(Math.abs(label.style().size() - 2 * factor) < 1e-8,
                    "text hairpin labels honor the source native font scope");
            var octave = TestScores.nativeScore(template.formatted(1.25, "ottava", dependent, "ottava", small,
                    "Ottava", "Ottava", "Higher", "Ottava", "Ottava").replace("<Ottava><beginText>", "<Ottava><subtype>8va</subtype><beginText>"));
            var octaveScene = Layout.pages(octave, octave.paper()).get(0).scene();
            var custom = Scene.leaves(octaveScene.ink()).filter(Ottava.class::isInstance).map(Ottava.class::cast).findFirst().orElseThrow();
            TestScores.check(custom.label().equals("Higher") && Math.abs(custom.style().textFont(true, 1, 1.75).size() - 2 * factor) < 1e-8,
                    "custom octave text honors physical font scope");
            var standard = TestScores.nativeScore(template.formatted(1.25, "ottava", dependent, "ottava", small,
                    "Ottava", "Ottava", "8", "Ottava", "Ottava").replace("<Ottava><beginText>", "<Ottava><subtype>8va</subtype><beginText>"));
            var glyphOctave = Scene.leaves(Layout.pages(standard, standard.paper()).get(0).scene().ink())
                    .filter(Ottava.class::isInstance).map(Ottava.class::cast).findFirst().orElseThrow();
            var sourceGlyph = standard.staves().get(0).get(0).directions().stream()
                    .filter(d -> d.mark() == Score.Mark.OCTAVE).findFirst().orElseThrow();
            TestScores.check(glyphOctave.label().equals("8") && glyphOctave.style().textAppearance() == null
                            && glyphOctave.style().glyphScale() == sourceGlyph.octave().glyphScale(),
                    "ordinary musical octave signs retain their local glyph scale");
        }
        var source = TestScores.nativeScore(template.formatted(1.25, "textLine", 0, "textLine", 0,
                "TextLine", "TextLine", "Label", "TextLine", "TextLine"));
        var directions = source.staves().get(0).get(0).directions();
        var opening = directions.stream().filter(d -> d.extension() != null && !d.extension().action().closes()).findFirst().orElseThrow();
        var closing = directions.stream().filter(d -> d.extension() != null && d.extension().action().closes()).findFirst().orElseThrow();
        var extensions = new ExtensionLines();
        var ink = new java.util.ArrayList<Ink>();
        var ranges = new java.util.ArrayList<Expressions.Range>();
        extensions.draw(List.of(new Expressions.Located(opening, 10, 5, 0, 5)), ink, ranges, 5, 40, 10, 4, 1, 1.25);
        var first = Scene.leaves(ink).filter(Label.class::isInstance).map(Label.class::cast).findFirst().orElseThrow();
        ink.clear(); ranges.clear();
        extensions.draw(List.of(new Expressions.Located(closing, 30, 5, 0, 5)), ink, ranges, 5, 40, 10, 4, .7, 2.5);
        var second = Scene.leaves(ink).filter(Label.class::isInstance).map(Label.class::cast).findFirst().orElseThrow();
        TestScores.check(first.value().equals("Label") && Math.abs(first.style().size() - 2.8) < 1e-8
                        && second.value().equals("Again") && Math.abs(second.style().size() - 2) < 1e-8,
                "continued lines recover original text size before resolving the next system's staff and paper");
        var pedal = TestScores.nativeScore(template.formatted(1.25, "pedal", 0, "pedal", 0, "Pedal", "Pedal",
                "&lt;sym&gt;keyboardPedalPed&lt;/sym&gt;", "Pedal", "Pedal"));
        var pedalScene = Layout.pages(pedal, pedal.paper()).get(0).scene();
        var sign = Scene.leaves(pedalScene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() == 0xe650).findFirst().orElseThrow();
        TestScores.check(Math.abs(sign.scale() - 3.928 / 4.076) < 1e-8,
                "escaped native pedal symbol is parsed and retains local symbol scale independently of text size");
    }

    private static void nativePedals(Path file) throws Exception {
        var hooks = lines(Layout.engrave(ScoreFiles.read(Path.of("examples/pedal-hooks.mscx")), 120));
        require(hooks.size() == 4 && hooks.stream().allMatch(h -> h.line().width() == .17));
        var vertical = hooks.get(0).line();
        var slant = hooks.get(1).line();
        var both = hooks.get(2).line();
        require(vertical.start().up() == 2 && vertical.end().up() == 2.5 && vertical.start().inset() == 0);
        require(slant.start().inset() == .8 && slant.end().inset() == 1);
        require(!both.stroke().solid() && both.start().up() == 2 && both.start().down() == 2);
        require(both.end().equals(DirectionLine.End.NONE));
        require(hooks.get(3).line().end().up() == 2.5 && hooks.get(3).line().end().down() == 2.5);

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String first = """
                <Spanner type="Pedal"><Pedal><beginHookType>1</beginHookType><endHookType>1</endHookType></Pedal>
                  <next><location><fractions>1/2</fractions></location></next></Spanner>
                """;
        String stop = """
                <Spanner type="Pedal"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>
                """;
        String source = "<museScore><Score><Style><pedalHookHeight>1.8</pedalHookHeight>"
                + "<pedalLineWidth>0.2</pedalLineWidth></Style><Staff><Measure><voice>"
                + first + chord + first + chord + stop + chord + stop + chord + "</voice></Measure></Staff></Score></museScore>";
        for (String type : List.of("Pedal", "Trill")) {
            Files.writeString(file, source.replace("Pedal", type));
            var scene = Layout.engrave(ScoreFiles.read(file), 96);
            if (type.equals("Pedal")) {
                var spans = lines(scene);
                require(spans.size() == 2 && spans.get(0).x() < spans.get(1).x());
                require(spans.get(0).endX() < spans.get(1).endX() && spans.get(0).y() != spans.get(1).y());
                require(spans.get(0).line().start().up() == 1.8 && spans.get(0).line().width() == .2);
            } else {
                var starts = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xe566)
                        .map(Glyph.class::cast).toList();
                require(starts.size() == 2 && starts.get(0).x() < starts.get(1).x() && starts.get(0).y() != starts.get(1).y());
                require(Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xeaa4)
                        .map(Glyph.class::cast).map(Glyph::y).distinct().count() == 2);
            }
        }
        String split = "</voice><LayoutBreak><subtype>page</subtype></LayoutBreak></Measure><Measure><voice>";
        Files.writeString(file, source.replace(first + chord + first + chord + stop + chord + stop + chord,
                first.replace("<fractions>1/2</fractions>", "<measures>1</measures><fractions>1/4</fractions>")
                + chord.repeat(4) + split + chord + stop.replace("<fractions>-1/2</fractions>",
                "<measures>-1</measures><fractions>-1/4</fractions>") + chord.repeat(3)));
        var score = ScoreFiles.read(file);
        var pages = Layout.pages(score, score.paper());
        var before = lines(pages.get(0).scene()).get(0).line();
        var after = lines(pages.get(1).scene()).get(0).line();
        require(before.start().up() == 1.8 && before.end().equals(DirectionLine.End.NONE));
        require(after.start().equals(DirectionLine.End.NONE) && after.end().up() == 1.8);
    }

    private static void pedalStudy(Path file) throws Exception {
        Path study = Path.of("examples/pedal-study.musicxml");
        var scene = Layout.engrave(ScoreFiles.read(study), 120);
        var pedals = lines(scene);
        require(pedals.size() == 3);
        var suspended = pedals.get(0);
        var resumed = pedals.get(1);
        var signed = pedals.get(2);
        require(suspended.start() && !suspended.end() && suspended.changes().size() == 1);
        require(!resumed.start() && resumed.end() && resumed.kind() == PEDAL_HOOK);
        require(signed.start() && !signed.end() && signed.y() == resumed.y());
        // Separate stop/start endpoints on the same beat must not overlap the
        // preceding hook-only bracket and force the next pedal into a lower lane.
        String adjacent = Files.readString(study)
                .replace("<pedal type=\"sostenuto\" line=\"yes\" sign=\"yes\"/>",
                        "<pedal type=\"start\" line=\"yes\" sign=\"no\"/>")
                .replace("<pedal type=\"change\" line=\"yes\"/>",
                        "<pedal type=\"stop\" line=\"yes\"/><pedal type=\"start\" line=\"yes\"/>");
        Files.writeString(file, adjacent);
        var touching = lines(Layout.engrave(ScoreFiles.read(file), 120));
        require(touching.size() == 3);
        require(touching.get(0).notches().size() == 1 && touching.get(0).notches().get(0).split());
        require(!suspended.notches().get(0).split());
        Files.writeString(file, adjacent.replace("<pedal type=\"start\" line=\"yes\" sign=\"no\"/>",
                "<pedal type=\"sostenuto\" line=\"yes\" sign=\"yes\"/>"));
        var distinct = lines(Layout.engrave(ScoreFiles.read(file), 120));
        require(distinct.size() == 4 && distinct.get(0).endX() <= distinct.get(1).x());
        for (int code : new int[] {0xe650, 0xe651, 0xe659, 0xe65a})
            require(symbols(scene, code) == 1);
        require(symbols(scene, 0xe655) == 3);
        require(scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() == 0xe655).allMatch(g -> g.y() == signed.y()));

        // A discontinued line can also end on the next page's downbeat.
        String bar = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        Files.writeString(file, """
                <score-partwise><part><measure>
                  <direction><direction-type><pedal type="start" line="yes"/></direction-type></direction>
                  %s
                </measure><measure><print new-page="yes"/>
                  <direction><direction-type><pedal type="discontinue" line="yes"/></direction-type></direction>
                  <direction><direction-type><pedal type="resume" line="yes"/></direction-type></direction>
                  %s
                  <direction><direction-type><pedal type="stop" line="yes"/></direction-type></direction>
                </measure></part></score-partwise>
                """.formatted(bar, bar));
        var pages = Layout.pages(ScoreFiles.read(file), 120, 100);
        require(pages.size() == 2 && lines(pages.get(0).scene()).size() == 1);
        require(!lines(pages.get(0).scene()).get(0).end());
        var afterBreak = lines(pages.get(1).scene());
        require(afterBreak.size() == 1 && !afterBreak.get(0).start() && afterBreak.get(0).end());
        String repedal = Files.readString(file)
                .replace("type=\"discontinue\"", "type=\"stop\"")
                .replace("type=\"resume\"", "type=\"start\"");
        Files.writeString(file, repedal);
        pages = Layout.pages(ScoreFiles.read(file), 120, 100);
        afterBreak = lines(pages.get(1).scene());
        require(afterBreak.size() == 1 && afterBreak.get(0).start() && afterBreak.get(0).end());
        require(afterBreak.get(0).notches().isEmpty());
    }

    private static void brackets(Path file) throws Exception {
        var source = Files.readString(Path.of("examples/bracket-lines.musicxml"));
        Files.writeString(file, source.replace("new-system", "new-page"));
        var pages = Layout.pages(ScoreFiles.read(file), 120, 100);
        require(pages.size() == 2);
        var first = lines(pages.get(0).scene());
        var second = lines(pages.get(1).scene());
        require(first.size() == 3 && second.size() == 2);
        var plain = first.get(0).line();
        require(plain.start().down() == 1.5 && plain.end().arrow() && plain.stroke().solid());
        var dots = first.get(1).line();
        require(dots.stroke().equals(StrokePattern.DOTTED) && dots.end().up() == .8 && dots.end().down() == .8);
        var opening = first.get(2);
        var closing = second.get(0);
        require(opening.below() && opening.start() && !opening.end() && opening.line().start().up() == 1);
        require(opening.line().end().equals(DirectionLine.End.NONE));
        require(closing.below() && !closing.start() && closing.end() && closing.line().end().up() == 1);
        require(closing.line().start().equals(DirectionLine.End.NONE));
        var stroke = closing.line().stroke();
        require(stroke.ink() == .9 && stroke.gap() == .5 && stroke.equals(opening.line().stroke()));
        double length = closing.endX() - closing.x();
        var fitted = stroke.fitted(length);
        double periods = (length - fitted.ink()) / (fitted.ink() + fitted.gap());
        require(Math.abs(periods - Math.rint(periods)) < 1e-8);
        var wave = second.get(1).line();
        require(wave.wavy() && wave.start().arrow() && wave.end().arrow());
        String svg = Svg.render(pages.get(1).scene(), new byte[0]);
        require(svg.split("class='LineArrow'").length == 3 && !svg.contains("poco a poco"));

        // Brackets and ordinary dashes have separate numbering domains.
        String overlapping = """
                <score-partwise><part><measure>
                  <direction><direction-type><bracket type="start" line-end="down"/></direction-type></direction>
                  <direction><direction-type><dashes type="start" dash-length="7" space-length="4"/></direction-type></direction>
                  <note><rest/><duration>4</duration><type>whole</type></note>
                  <direction><direction-type><bracket type="stop" line-end="up"/></direction-type></direction>
                  <direction><direction-type><dashes type="stop"/></direction-type></direction>
                </measure></part></score-partwise>
                """;
        Files.writeString(file, overlapping);
        var pair = lines(Layout.engrave(ScoreFiles.read(file), 80));
        require(pair.size() == 2 && pair.get(0).kind() == BRACKET && pair.get(1).kind() == DASHES);
        require(pair.get(1).line().stroke().ink() == .7 && pair.get(1).line().stroke().gap() == .4);
    }

    private static void nativeLines(Path file) throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>";
        String source = """
                <museScore version="4.00"><Score><Style>
                  <textLineHookHeight>1.25</textLineHookHeight><textLineLineWidth>0.18</textLineLineWidth>
                </Style><Staff><Measure><voice>
                  <Spanner type="TextLine"><TextLine><beginHookType>1</beginHookType>
                    <beginHookHeight>-1.5</beginHookHeight><endHookType>5</endHookType>
                    <beginText>dolce</beginText></TextLine>
                    <next><location><fractions>1/2</fractions></location></next></Spanner>
                  %s
                  <Spanner type="TextLine"><TextLine><lineStyle>dotted</lineStyle>
                    <beginHookType>2</beginHookType><endHookType>3</endHookType><endHookHeight>0.4</endHookHeight>
                    </TextLine><next><location><fractions>1/2</fractions></location></next></Spanner>
                  %s
                  <Spanner type="TextLine"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>
                  %s
                  <Spanner type="TextLine"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>
                  <Spanner type="TextLine"><TextLine><placement>below</placement>
                    <lineStyle>dashed</lineStyle><dashLineLen>5</dashLineLen><dashGapLen>3</dashGapLen>
                    <beginHookType>4</beginHookType><endHookType>1</endHookType></TextLine>
                    <next><location><measures>1</measures><fractions>-1/2</fractions></location></next></Spanner>
                  %s
                </voice><LayoutBreak><subtype>page</subtype></LayoutBreak></Measure><Measure><voice>
                  %s
                  <Spanner type="TextLine"><prev><location><measures>-1</measures>
                    <fractions>1/2</fractions></location></prev></Spanner>
                  %s
                </voice></Measure></Staff></Score></museScore>
                """.formatted(chord, chord, chord, chord, chord, chord.repeat(3));
        Files.writeString(file, source);
        var pages = Layout.pages(ScoreFiles.read(file), 120, 100);
        require(pages.size() == 2);
        var first = pages.get(0).scene();
        var spans = lines(first);
        require(spans.size() == 3 && lines(pages.get(1).scene()).size() == 1);
        var solid = spans.get(0);
        var dots = spans.get(1);
        require(solid.line().start().up() == 1.5 && solid.line().end().arrow());
        require(Math.abs(solid.endX() - first.anchors().get(2).x() + 1.65) < 1e-6);
        require(Math.abs(dots.endX() - first.anchors().get(3).x() + 1.65) < 1e-6);
        require(dots.line().start().inset() == .5 && dots.line().stroke().cap() == StrokePattern.Cap.ROUND);
        require(dots.line().end().up() == .4 && dots.line().end().down() == .4);
        var before = spans.get(2).line();
        var after = lines(pages.get(1).scene()).get(0).line();
        require(before.start().arrow() && before.start().inset() > 0 && before.end().equals(DirectionLine.End.NONE));
        require(after.start().equals(DirectionLine.End.NONE) && after.end().up() == 1.25);
        require(after.width() == .18 && after.stroke().equals(before.stroke()));
        require(Math.abs(after.stroke().ink() - .9) < 1e-6 && Math.abs(after.stroke().gap() - .54) < 1e-6);

        String words = source.replace("<lineStyle>dotted", "<lineVisible>0</lineVisible><lineStyle>dotted")
                .replace("<placement>below", "<continueText>sempre</continueText><endText>fine</endText><placement>below");
        Files.writeString(file, words);
        pages = Layout.pages(ScoreFiles.read(file), 120, 100);
        require(lines(pages.get(0).scene()).size() == 2);
        var last = pages.get(1).scene();
        var labels = Scene.leaves(last.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(label -> label.mark() == Score.Mark.EXTENSION).toList();
        require(labels.size() == 2 && labels.get(0).content().value().equals("sempre")
                && labels.get(1).content().value().equals("fine"));
        var segment = lines(last).get(0);
        require(segment.endX() > segment.x() && labels.get(1).x() > segment.endX());
        require(labels.get(0).y() > labels.get(1).y() && labels.get(0).x() == segment.x());

        String longLabel = "sempre piu dolce e molto cantabile ".repeat(7).strip();
        Files.writeString(file, words.replace("sempre", longLabel).replace(">fine<", ">" + longLabel + "<"));
        last = Layout.pages(ScoreFiles.read(file), 120, 180).get(1).scene();
        var wrapped = Scene.leaves(last.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(label -> label.mark() == Score.Mark.EXTENSION).toList();
        require(wrapped.size() == 2 && lines(last).size() == 1);
        for (var label : wrapped) {
            require(label.rows().size() > 1 && label.content().value().equals(longLabel));
            for (var row : label.rows())
                require(label.x() >= 0 && label.x() + row.width(label.style().size()) <= last.width());
        }
        var a = wrapped.get(0);
        var b = wrapped.get(1);
        require(b.y() > a.y() + a.leading() * (a.rows().size() - 1));
    }

    private static void nativeLineAppearance(Path file) throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch></Note></Chord>";
        String start = "<Spanner type='%s'><%s>%s</%s><next><location><fractions>3/4</fractions>"
                + "</location></next></Spanner>";
        String end = "<Spanner type='%s'><prev><location><fractions>-3/4</fractions></location></prev></Spanner>";
        String prefix = "<museScore version='4.70'><Score><Staff><Measure><voice>";
        String suffix = "</voice></Measure></Staff></Score></museScore>";
        for (String type : List.of("TextLine", "Pedal")) {
            String opening = start.formatted(type, type, "", type);
            String source = prefix + opening + chord.repeat(3) + end.formatted(type) + chord + suffix;
            Files.writeString(file, source);
            var scene = Layout.engrave(ScoreFiles.read(file), 100);
            var natural = lines(scene).get(0);
            require(natural.line().end().equals(DirectionLine.End.NONE));
            boolean pedal = type.equals("Pedal");
            require(symbols(scene, 0xe650) == (pedal ? 1 : 0));
            String position = "<Segment><offset x='.4' y='" + (pedal ? "4.4" : "-3.4")
                    + "'/><off2 x='1.2' y='.5'/></Segment>";
            Files.writeString(file, source.replace(opening, start.formatted(type, type, position, type)));
            var positioned = Layout.engrave(ScoreFiles.read(file), 100);
            var manual = lines(positioned).get(0);
            require(Math.abs(manual.x() - natural.x() - .4) < 1e-6);
            require(Math.abs(manual.endX() - natural.endX() - 1.6) < 1e-6);
            require(pedal ? manual.y() > natural.y() : manual.y() < natural.y());
            if (pedal) {
                Files.writeString(file, source.replace(opening, start.formatted(type, type,
                        "<lineVisible>0</lineVisible>", type)));
                var signs = Layout.engrave(ScoreFiles.read(file), 100);
                require(lines(signs).isEmpty() && symbols(signs, 0xe650) == 1 && symbols(signs, 0xe655) == 1);
                Files.writeString(file, source.replace(opening, start.formatted(type, type,
                        "<beginText></beginText>", type)));
                var noLabel = Layout.engrave(ScoreFiles.read(file), 100);
                require(lines(noLabel).size() == 1 && symbols(noLabel, 0xe650) == 0);
                String across = prefix + start.formatted(type, type, "<lineVisible>0</lineVisible>", type)
                        .replace("<fractions>3/4</fractions>", "<measures>1</measures><fractions>1/2</fractions>")
                        + chord.repeat(4) + "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>"
                        + "<Measure><voice>" + chord.repeat(2) + end.formatted(type)
                        .replace("<fractions>-3/4</fractions>", "<measures>-1</measures><fractions>-1/2</fractions>")
                        + chord.repeat(2) + suffix;
                Files.writeString(file, across);
                var repeated = Layout.engrave(ScoreFiles.read(file), 100);
                require(lines(repeated).isEmpty() && symbols(repeated, 0xe650) == 2 && symbols(repeated, 0xe655) == 1);
                require(symbols(repeated, 0xe676) == 1 && symbols(repeated, 0xe677) == 1);
            } else {
                Files.writeString(file, source.replace(opening, start.formatted(type, type,
                        "<beginText>dolce</beginText><beginFontSize>14</beginFontSize>", type)));
                var label = Scene.leaves(Layout.engrave(ScoreFiles.read(file), 100).ink())
                        .filter(i -> i instanceof Label l && l.mark() == Score.Mark.EXTENSION)
                        .map(Label.class::cast).findFirst().orElseThrow();
                require(label.content().value().equals("dolce") && Math.abs(label.style().size() - 2.8) < 1e-6);
            }
        }
    }

    private static void coloredExtensions() throws Exception {
        String rest = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        String start = "<direction><direction-type><bracket type='start' number='1' line-end='up' color='#118800'/>"
                + "<pedal type='start' line='yes' sign='yes' color='#800000FF'/>"
                + "<octave-shift type='down' color='#CC1122'/></direction-type></direction>";
        String end = "<direction><direction-type><bracket type='stop' number='1' line-end='down'/>"
                + "<pedal type='stop'/><octave-shift type='stop'/></direction-type></direction>";
        var score = TestScores.parse("<measure>" + start + rest + "</measure><measure><print new-system='yes'/>"
                + rest + end + rest + "</measure>");
        var scene = Layout.engrave(score, 90);
        var lines = Scene.leaves(scene.ink()).filter(ExtensionLine.class::isInstance).map(ExtensionLine.class::cast).toList();
        require(lines.stream().filter(l -> l.kind() == BRACKET).count() == 2
                && lines.stream().filter(l -> l.kind() == BRACKET).allMatch(l -> l.line().argb() == 0xff118800));
        require(lines.stream().filter(l -> l.kind() == PEDAL).count() == 2
                && lines.stream().filter(l -> l.kind() == PEDAL).allMatch(l -> l.line().argb() == 0x800000ff));
        var octaves = Scene.leaves(scene.ink()).filter(Ottava.class::isInstance).map(Ottava.class::cast).toList();
        require(octaves.size() == 2 && octaves.stream().allMatch(o -> o.argb() == 0xffcc1122));
        String svg = Svg.render(scene, new byte[0]);
        require(svg.contains("fill='#118800'") && svg.contains("fill='#0000ff'") && svg.contains("fill='#cc1122'"));
        // Rotated wave groups must restore the enclosing line color before drawing the hook.
        var style = new DirectionLine(StrokePattern.SOLID, true, DirectionLine.End.NONE,
                new DirectionLine.End(1, 0, false)).withColor(0xff118800);
        var wave = new Scene.ExtensionLine(BRACKET, 2, 10, 4, false, true, true, List.of(), style);
        String waveSvg = Svg.render(new Scene(20, 20, List.of(wave), List.of()), new byte[0]);
        require(waveSvg.contains("stroke='currentColor'") && !waveSvg.contains("stroke='black'"));
    }

    static void run(Path file) throws Exception {
        coloredExtensions();
        nativeExtensionFontScope();
        nativeLineAppearance(file);
        nativeLines(file);
        brackets(file);
        pedalStudy(file);
        nativePedals(file);
        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>2</duration><type>half</type>";
        String plain = note + "</note>";
        String start = note + """
                <notations><ornaments><trill-mark/><wavy-line type="start" number="2"/></ornaments></notations></note>
                """;
        String stop = note + """
                <notations><ornaments><wavy-line type="stop" number="2"/></ornaments></notations></note>
                """;
        String source = """
                <score-partwise><part><measure>
                <direction><direction-type><pedal type="start" line="yes"/></direction-type></direction>
                <direction><direction-type><words>cresc.</words></direction-type>
                  <direction-type><dashes type="start"/></direction-type></direction>
                """ + start + """
                <direction><direction-type><pedal type="change" line="yes"/></direction-type></direction>
                """ + plain + """
                </measure><measure><print new-page="yes"/>
                <direction><direction-type><dashes type="stop"/></direction-type></direction>
                """ + stop + """
                <direction><direction-type><pedal type="stop" line="yes"/></direction-type></direction>
                """ + plain + "</measure></part></score-partwise>";
        Files.writeString(file, source);
        var score = ScoreFiles.read(file);
        var pages = Layout.pages(score, 80, 90);
        require(pages.size() == 2);
        var first = pages.get(0).scene();
        var second = pages.get(1).scene();
        require(lines(first).size() == 3 && lines(second).size() == 2);
        require(lines(first).stream().anyMatch(e -> e.kind() == DASHES && e.start() && e.end()));
        require(lines(first).stream().anyMatch(e -> e.kind() == PEDAL_HOOK && e.changes().size() == 1
                && e.start() && !e.end() && e.below()));
        require(symbols(first, 0xe566) == 1 && symbols(second, 0xe566) == 0);
        require(lines(second).stream().allMatch(e -> !e.start() && e.end() && e.x() < e.endX()));
        var svg = Svg.render(first, new byte[0]);
        require(svg.contains("stroke-dasharray") && svg.contains("cresc.") && svg.contains("class='Trill'"));
        require(!Svg.render(second, new byte[0]).contains("cresc."));

        // Two simultaneous text spans have independent end points, even when
        // the older one closes first. The muted trill must not print a sign.
        String numbered = source.replace(start, start.replace("<trill-mark/>", "<trill-mark print-object='no'/>"));
        String secondStart = "<direction><direction-type><dashes type='start' number='2'/></direction-type></direction>";
        String secondEnd = "<direction><direction-type><dashes type='stop' number='2'/></direction-type></direction>";
        numbered = numbered.replace(plain + "</measure><measure>", secondStart + plain + "</measure><measure>")
                .replace(stop, stop + secondEnd);
        Files.writeString(file, numbered);
        var paired = ScoreFiles.read(file);
        var split = Layout.pages(paired, 80, 90);
        require(symbols(split.get(0).scene(), 0xe566) == 0);
        require(lines(split.get(0).scene()).stream().filter(e -> e.kind() == DASHES).count() == 2);
        require(lines(split.get(1).scene()).stream().anyMatch(e -> e.kind() == DASHES && !e.start() && e.end()));

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note></Chord>";
        String nativeScore = """
                <museScore version="4.00"><Score><Staff><Measure><voice>
                <Spanner type="Pedal"><Pedal><endHookType>2</endHookType></Pedal></Spanner>
                <Spanner type="Trill"><Trill><subtype>trill</subtype></Trill></Spanner>
                """ + chord + """
                <Spanner type="Pedal"><prev/></Spanner>
                <Spanner type="Pedal"><Pedal><beginHookType>2</beginHookType><endHookType>1</endHookType></Pedal></Spanner>
                """ + chord + """
                <Spanner type="Trill"><prev/></Spanner><Spanner type="Pedal"><prev/></Spanner>
                <Spanner type="Pedal"><Pedal><lineVisible>0</lineVisible></Pedal></Spanner>
                """ + chord.replace("<Note>", "<Ornament><subtype>ornamentTrill</subtype></Ornament><Note>") + """
                <Spanner type="Pedal"><prev/></Spanner>
                """ + chord + "</voice></Measure></Staff></Score></museScore>";
        Files.writeString(file, nativeScore);
        Scene scene = Layout.engrave(ScoreFiles.read(file), 80);
        require(lines(scene).size() == 1 && symbols(scene, 0xe566) == 2 && symbols(scene, 0xeaa4) > 0);
        require(symbols(scene, 0xe650) == 2 && symbols(scene, 0xe655) == 1);
        var change = lines(scene).stream().filter(e -> e.kind() == PEDAL).findFirst().orElseThrow();
        require(change.notches().size() == 1 && change.notches().get(0).height() == -1.2);
        require(change.line().end().up() == 1.2);
    }
}

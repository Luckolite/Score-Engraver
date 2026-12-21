package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class InstrumentDirectionTest {
    private static List<Glyph> glyphs(Scene scene) {
        return Scene.leaves(scene.ink()).flatMap(op -> {
            if (op instanceof Glyph glyph) return java.util.stream.Stream.of(glyph);
            if (op instanceof SymbolMark symbol) return java.util.stream.Stream.of(symbol.glyph());
            return java.util.stream.Stream.<Glyph>empty();
        }).toList();
    }

    private static void nativeMusicalSize() throws Exception {
        String[][] controls = {
                {"StaffText", "staffText", "", "10"}, {"SystemText", "systemText", "", "10"},
                {"Expression", "expression", "", "10"}, {"StaffText", "user1", "<style>user_1</style>", "10"},
                {"Tempo", "tempo", "<tempo>1.66667</tempo>", "20"},
                {"RehearsalMark", "rehearsalMark", "", "10"},
                {"InstrumentChange", "instrumentChange", "", "10"},
                {"PlayTechAnnotation", "staffText", "", "0"}
        };
        for (var control : controls) for (int size : new int[] {5, 10, 20}) {
            String tag = control[0], prefix = control[1], extra = control[2];
            int nominal = Integer.parseInt(control[3]);
            boolean tempo = tag.equals("Tempo");
            var score = TestScores.nativeScore("""
                    <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                    <%1$sFontSize>16</%1$sFontSize><%1$sFontSpatiumDependent>0</%1$sFontSpatiumDependent>
                    <%1$sMusicalSymbolSize>%2$d</%1$sMusicalSymbolSize>
                    </Style><Staff><Measure><voice>
                    <%3$s>%4$s<musicalSymbolSize>33</musicalSymbolSize><text><sym>%5$s</sym></text></%3$s>
                    <Chord><durationType>whole</durationType><Note><pitch>72</pitch></Note></Chord>
                    </voice></Measure></Staff></Score></museScore>
                    """.formatted(prefix, size, tag, extra, tempo ? "metNoteQuarterUp" : "accidentalFlat"));
            var direction = score.staves().get(0).get(0).directions().get(0);
            var content = direction.content();
            double expected = nominal == 0 ? 1 : (double) size / nominal;
            if (!content.hasNativeMusic() || Math.abs(content.musicScale() - expected) > 1e-9
                    || Math.abs(direction.style().size() - 3.2) > 1e-9)
                throw new AssertionError("Native authored music-only size " + tag);
            var rendered = NativeTextSizing.atStaff(direction, .7, 1.25);
            double factor = TextMetrics.nativePhysicalScale(1.25, .7);
            if (Math.abs(rendered.content().musicScale() - expected * factor) > 1e-9
                    || Math.abs(rendered.style().size() - 3.2 * factor) > 1e-9)
                throw new AssertionError("Native music glyph scope " + tag);
            var scene = Layout.engrave(score, 85);
            if (Scene.leaves(scene.ink()).noneMatch(ink -> ink instanceof SymbolMark symbol
                    && symbol.glyph().code() == 0xe260 || ink instanceof Label label && label.content().hasNativeMusic()))
                throw new AssertionError("Native music symbol lost in layout " + tag);
        }
    }

    private static void nativeTextGlyphs() throws Exception {
        var score = TestScores.nativeScore("""
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Part><Staff id="1"/><Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                  <StaffText><text><sym>miscEyeglasses</sym></text></StaffText>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <SystemText><text><sym>pictXyl</sym></text></SystemText>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <PlayTechAnnotation><text><sym>pictXyl</sym></text></PlayTechAnnotation>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <Expression><text><sym>miscEyeglasses</sym></text></Expression>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var scene = Layout.engrave(score, 105);
        var marks = Scene.leaves(scene.ink()).filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast).toList();
        var roles = List.of(SymbolRole.STAFF_TEXT, SymbolRole.SYSTEM_TEXT, SymbolRole.PLAY_TECHNIQUE, SymbolRole.EXPRESSION);
        TestScores.check(marks.size() == 4 && marks.stream().map(SymbolMark::role).toList().equals(roles),
                "native text glyphs retain the authored annotation classes");
        double[] scales = {.404, .505, 1, .404};
        for (int i = 0; i < marks.size(); i++) {
            var mark = marks.get(i);
            var anchor = scene.anchors().get(i);
            var event = score.staves().get(0).get(0).events().get(anchor.index());
            double left = NativeSymbol.noteLeft(score.staves().get(0).get(0), event, anchor);
            TestScores.check(Math.abs(mark.left() - left) < .08 && mark.glyph().scale() == scales[i],
                    "native text glyph uses logical note-left anchor and text-specific optical scale");
            TestScores.check(i == 3 ? mark.top() > anchor.top() + 4 : mark.bottom() < anchor.top(), "native glyph annotation side");
        }
        var inventory = new java.util.TreeMap<String, Integer>();
        Reference.count(scene, inventory);
        for (String role : List.of("StaffText", "SystemText", "PlayTechAnnotation", "Expression"))
            TestScores.check(inventory.getOrDefault(role, 0) == 1, "native annotation semantic inventory");
    }

    private static void nativeMixedTextGlyphs() throws Exception {
        var score = TestScores.nativeScore("""
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Part><Staff id="1"/><Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                  <StaffText><text>look <sym>miscEyeglasses</sym></text></StaffText>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <SystemText><text>play <sym>pictXyl</sym></text></SystemText>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <PlayTechAnnotation><text>play <sym>pictXyl</sym></text></PlayTechAnnotation>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <Expression><text>see <sym>chantPunctum</sym></text></Expression>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var scene = Layout.engrave(score, 105);
        var labels = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast).toList();
        TestScores.check(labels.size() == 4 && labels.stream().allMatch(l -> l.content().hasNativeMusic()),
                "mixed native text retains its musical-glyph context");
        for (int i = 0; i < labels.size(); i++) {
            var label = labels.get(i);
            var anchor = scene.anchors().get(i);
            var event = score.staves().get(0).get(0).events().get(anchor.index());
            double left = NativeSymbol.noteLeft(score.staves().get(0).get(0), event, anchor);
            TestScores.check(i == 2 ? label.x() <= left : Math.abs(label.x() - left) < .08,
                    "mixed native text uses the note-left anchor before system-edge clearance");
        }
        String svg = Svg.render(scene, new byte[0]);
        TestScores.check(svg.contains("font:1.616px music") && svg.contains("font:2.02px music")
                && svg.contains("font:4.0px music") && svg.contains("baseline-shift='0.808'"),
                "inline native music uses role-specific optical scale and fallback baseline");
        var dynamic = NativeTextSymbol.inline(SmuflGlyphs.find("dynamicForte").code(), false);
        var mixedDynamic = new StyledText("cue " + Character.toString(dynamic.metrics().code())).nativeMusic(false);
        var dynamicLabel = new Label(Score.Mark.WORDS, mixedDynamic, 2, 6, Score.TextStyle.standard(Score.Mark.WORDS));
        String aspectSvg = Svg.render(new Scene(20, 12, List.of(dynamicLabel), List.of()), new byte[0]);
        TestScores.check(aspectSvg.contains("font:" + dynamic.fontSize() + "px music'")
                        && aspectSvg.contains("textLength='" + dynamic.advance() + "' lengthAdjust='spacingAndGlyphs'"),
                "mixed dynamics text preserves distinct measured glyph width and height");
        var labeled = labels.get(0).content();
        TestScores.check(labeled.strip().hasNativeMusic() && labeled.scaled(2).hasNativeMusic()
                        && labeled.wrap(2, 2).stream().allMatch(StyledText::hasNativeMusic),
                "mixed musical text preserves its font context through wrapped and scaled runs");
    }

    private static void nativeTextSpecialtyGlyphs() throws Exception {
        String[] names = {"noteheadBlack", "noteheadXBlack", "restQuarter", "articStaccatoAbove", "accidentalSharp",
                "fermataAbove", "cClef", "fClef", "ornamentTrill", "dynamicForte", "segno"};
        double[] scales = {.451, .404, .404, .404, .404, .404, .404, .404, .733, .901, .404};
        double[] shifts = {0, -.808, -.808, -.808, -.808, -.808, -.808, -1.212, 0, 0, 0};
        StringBuilder voice = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            var glyph = SmuflGlyphs.find(names[i]);
            var optical = NativeTextSymbol.inline(glyph.code(), false);
            TestScores.check(Math.abs(optical.scale() - scales[i]) < 1e-9
                            && Math.abs(optical.baselineShift() - shifts[i]) < 1e-9
                            && Math.abs(optical.verticalScale() - (names[i].equals("dynamicForte") ? .995 : scales[i])) < 1e-9,
                    "native text optical glyph class: " + names[i]);
            voice.append("<StaffText><text><sym>").append(names[i]).append("</sym></text></StaffText>")
                    .append("<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>");
        }
        var score = TestScores.nativeScore("""
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Part><Staff id="1"/><Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """.formatted(voice));
        var scene = Layout.engrave(score, 130);
        var marks = Scene.leaves(scene.ink()).filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast).toList();
        TestScores.check(marks.size() == names.length && marks.stream().allMatch(mark -> mark.role() == SymbolRole.STAFF_TEXT),
                "literal accidentals and navigation signs keep their source staff-text identity");
        var inventory = new java.util.TreeMap<String, Integer>();
        Reference.count(scene, inventory);
        TestScores.check(inventory.getOrDefault("StaffText", 0) == names.length
                        && inventory.getOrDefault("Note", 0) == names.length,
                "literal noteheads, rests and signs do not enter the rhythm inventory");
    }

    private static void nativeTextPhysicalGlyphs() throws Exception {
        String template = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Style><spatium>%s</spatium><smallStaffMag>0.7</smallStaffMag>
                  <staffTextFontSpatiumDependent>%d</staffTextFontSpatiumDependent>
                  <systemTextFontSpatiumDependent>%d</systemTextFontSpatiumDependent></Style>
                <Part><Staff id="1"><StaffType group="pitched"><small>%d</small></StaffType></Staff>
                <Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                  <%s><text><sym>miscEyeglasses</sym></text></%s>
                  <Chord><durationType>half</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <%s><text>look <sym>chantPunctum</sym></text></%s>
                  <Chord><durationType>half</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (double space : new double[]{1.25, 2.5}) for (int dependent : new int[]{0, 1})
            for (int small : new int[]{0, 1}) for (String tag : List.of("StaffText", "SystemText")) {
                var score = TestScores.nativeScore(template.formatted(space, dependent, dependent, small, tag, tag, tag, tag));
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                double staff = scene.anchors().get(0).staffScale();
                double factor = dependent == 0 ? 1.75 / (score.paper().spaceMm() * staff)
                        : tag.equals("SystemText") ? 1 / staff : 1;
                var pure = Scene.leaves(scene.ink()).filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast)
                        .findFirst().orElseThrow();
                var mixed = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                        .filter(l -> l.value().startsWith("look")).findFirst().orElseThrow();
                var glyph = mixed.content().inline(0xe990);
                TestScores.check(Math.abs(pure.glyph().scale() - .404 * factor) < 1e-8
                                && Math.abs(glyph.scale() - .404 * factor) < 1e-8
                                && Math.abs(glyph.baselineShift() + .808 * factor) < 1e-8,
                        "native pure and mixed musical text respect staff, system and physical font scope");
            }
    }

    private static void freeSymbols() throws Exception {
        var score = TestScores.nativeScore("""
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Part><Staff id="1"/><Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                <Symbol><name>miscEyeglasses</name><offset x="1" y="-5"/><color r="255" g="0" b="0"/></Symbol>
                <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                <Symbol><name>pictXyl</name><mag>2</mag></Symbol>
                <Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                <Symbol><name>noteheadBlack</name><pos x=".5" y="1"/></Symbol>
                <Symbol><name>noteheadHalf</name><visible>0</visible></Symbol>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                <Symbol><name>restQuarter</name></Symbol><Rest><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """);
        var scene = Layout.engrave(score, 105);
        var symbols = Scene.leaves(scene.ink()).filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast).toList();
        TestScores.check(symbols.size() == 4, "visible free symbols retain independent scene operations");
        for (int i = 0; i < symbols.size(); i++) {
            var mark = symbols.get(i);
            var anchor = scene.anchors().get(i);
            var note = score.staves().get(0).get(0).events().get(anchor.index());
            double reach = note.step() == null ? Chord.restOrigin(note) * note.chordScale() : note.printedHeadRadius() * note.headScale();
            double left = anchor.headX() - reach;
            double x = left + new double[]{1, 0, .5, 0}[i], y = anchor.top() + new double[]{-5, 0, 1, 0}[i];
            TestScores.check(Math.abs(mark.glyph().x() - x) < 1e-8 && Math.abs(mark.glyph().y() - y) < 1e-8
                            && mark.glyph().scale() == 1, "free symbols use note-left and staff-top origins");
        }
        TestScores.check(symbols.get(0).glyph().argb() == 0xffff0000, "authored symbol color");
        var inventory = new java.util.TreeMap<String, Integer>();
        Reference.count(scene, inventory);
        TestScores.check(inventory.getOrDefault("Symbol", 0) == 4 && inventory.getOrDefault("Note", 0) == 3,
                "free notehead is not a played note in the inventory");
        String svg = Svg.render(scene, new byte[0]);
        TestScores.check(svg.split("class='Symbol'", -1).length - 1 == 4, "semantic free symbol SVG groups");
    }

    private static void attachedFreeSymbols() throws Exception {
        String source = """
                <museScore version="%s"><programVersion>%s</programVersion><Score>
                <Part><Staff id="1"/><Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                <Chord><durationType>quarter</durationType><small>1</small>
                  <Note><pitch>60</pitch><tpc>14</tpc><Symbol><name>articStaccatoBelow</name><offset x="1" y="2"/></Symbol></Note>
                  <Note><pitch>64</pitch><tpc>18</tpc><Symbol><name>miscEyeglasses</name><offset x="-2" y="-1"/></Symbol></Note>
                  <Note><pitch>67</pitch><tpc>15</tpc><Symbol><name>noteheadParenthesisRight</name></Symbol>
                  <Symbol><name>noteheadBlack</name><visible>0</visible></Symbol></Note>
                </Chord><Rest><durationType>half</durationType></Rest><Rest><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String[] version : new String[][]{{"3.60", "3.6.2"}, {"4.70", "4.7.0"}}) {
            var score = TestScores.nativeScore(source.formatted(version[0], version[1]));
            var bar = score.staves().get(0).get(0);
            boolean legacy = version[0].startsWith("3.");
            TestScores.check(bar.directions().stream().filter(d -> d.mark() == Score.Mark.FREE_SYMBOL)
                            .map(Score.Direction::eventIndex).sorted().toList().equals(legacy ? List.of(0, 1) : List.of(0, 1, 2)),
                    "literal note symbols retain their own event index");
            TestScores.check(bar.events().stream().limit(3).allMatch(e -> e.marks().isEmpty())
                            && bar.events().get(2).style().parentheses().present() == legacy,
                    "literal symbols do not turn into automatic chord signs");
            var scene = Layout.engrave(score, 105);
            var marks = Scene.leaves(scene.ink()).filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast).toList();
            TestScores.check(marks.size() == (legacy ? 2 : 3), "visible literal note symbols");
            for (int i = 0; i < marks.size(); i++) {
                int index = i, code = new int[]{0xe4a3, 0xec62, 0xe0f6}[i];
                var symbol = marks.stream().filter(m -> m.glyph().code() == code).findFirst().orElseThrow();
                var note = scene.anchors().stream().filter(a -> a.index() == index).findFirst().orElseThrow();
                double x = NativeSymbol.noteLeft(bar, bar.events().get(note.index()), note) + new double[]{1, -2, 0}[i];
                double y = note.y() + new double[]{2, -1, 0}[i];
                TestScores.check(Math.abs(symbol.glyph().x() - x) < 1e-8 && Math.abs(symbol.glyph().y() - y) < 1e-8
                        && symbol.glyph().scale() == 1, "literal note symbol uses its full-size note-local origin");
            }
        }
    }

    private static void nativeInstrumentChangeFontScope() throws Exception {
        String source = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Style><spatium>1.25</spatium><smallStaffMag>0.7</smallStaffMag>
                  <instrumentChangeFontSpatiumDependent>%d</instrumentChangeFontSpatiumDependent></Style>
                <Part><Staff id="1"><StaffType group="pitched"><small>%d</small></StaffType></Staff>
                <Instrument id="violin"><longName>Violin</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                 <Chord><durationType>half</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                 <InstrumentChange><text>to flute</text><Instrument id="flute"/></InstrumentChange>
                 <Chord><durationType>half</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (int dependent : new int[]{0, 1}) for (int small : new int[]{0, 1}) {
            var score = TestScores.nativeScore(source.formatted(dependent, small));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var label = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                    .filter(l -> l.mark() == Score.Mark.INSTRUMENT_CHANGE).findFirst().orElseThrow();
            double factor = dependent == 0 ? TextMetrics.nativePhysicalScale(score.paper().spaceMm(), scene.anchors().get(0).staffScale()) : 1;
            TestScores.check(Math.abs(label.style().size() - 2 * factor) < 1e-8,
                    "native instrument change respects local staff and fixed physical font sizes");
        }
    }

    private static void instrumentChangeAppearance() throws Exception {
        String xml = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>%s</Style>
                <Part><Staff id="1"/><Instrument id="violin"/></Part><Staff id="1"><Measure><voice>
                <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                <InstrumentChange><text>to flute</text><Instrument id="flute"/>%s</InstrumentChange>
                <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted("", "").getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 105);
        var label = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.INSTRUMENT_CHANGE).findFirst().orElseThrow();
        var note = scene.anchors().get(1);
        var event = score.staves().get(0).get(0).events().get(note.index());
        double left = note.headX() - event.printedHeadRadius() * event.headScale();
        if (!label.style().bold() || label.style().italic() || label.style().size() != 2
                || Math.abs(label.x() - left) > 1e-8 || label.y() >= note.top())
            throw new AssertionError("Instrument changes retain their bold typography and attach to the printed head");
        String global = "<instrumentChangeFontSize>15</instrumentChangeFontSize><instrumentChangeFontStyle>3</instrumentChangeFontStyle>"
                + "<instrumentChangePlacement>1</instrumentChangePlacement><instrumentChangeMinDistance>2</instrumentChangeMinDistance>"
                + "<instrumentChangeFrameType>1</instrumentChangeFrameType><instrumentChangeFrameWidth>.2</instrumentChangeFrameWidth>";
        String local = "<placement>above</placement><offset x='.4' y='-6'/><autoplace>0</autoplace>"
                + "<color r='30' g='90' b='160'/>";
        var styledScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(global, local).getBytes(StandardCharsets.UTF_8))), null);
        var styled = Layout.engrave(styledScore, 105);
        var authored = Scene.leaves(styled.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.INSTRUMENT_CHANGE).findFirst().orElseThrow();
        var direction = styledScore.staves().get(0).get(0).directions().get(0);
        if (!authored.style().bold() || !authored.style().italic() || authored.style().size() != 3
                || authored.style().argb() != 0xff1e5aa0 || !authored.style().enclosure().visible()
                || authored.style().enclosure().stroke() != .2 || direction.below()
                || direction.placement().minimumDistance() != 2
                || Math.abs(authored.y() - styled.anchors().get(1).top() + 6) > 1e-8)
            throw new AssertionError("Authored instrument-change font, frame, placement and color");
        var below = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(global, "").getBytes(StandardCharsets.UTF_8))), null);
        if (!below.staves().get(0).get(0).directions().get(0).below())
            throw new AssertionError("Inherited instrument-change placement");
        var hidden = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted("", "<visible>0</visible>").getBytes(StandardCharsets.UTF_8))), null);
        if (!hidden.staves().get(0).get(0).directions().isEmpty())
            throw new AssertionError("Hidden instrument change label");
    }

    private static void harp(Scene scene) {
        var pedals = glyphs(scene).stream().filter(g -> g.code() >= 0xe680 && g.code() <= 0xe683)
                .sorted(Comparator.comparingDouble(Glyph::x)).toList();
        var expected = List.of(0xe680, 0xe681, 0xe682, 0xe683, 0xe680, 0xe681, 0xe682, 0xe680);
        if (!pedals.stream().map(Glyph::code).toList().equals(expected))
            throw new AssertionError("Harp order or divider " + pedals);
        for (int i = 0; i < pedals.size(); i++) {
            if (Math.abs(pedals.get(i).x() - pedals.get(0).x() - i) > .001 || pedals.get(i).y() != pedals.get(0).y())
                throw new AssertionError("Harp pedals should form one continuous diagram");
        }
    }

    static void run() throws Exception {
        nativeTextGlyphs();
        nativeMusicalSize();
        nativeMixedTextGlyphs();
        nativeTextSpecialtyGlyphs();
        nativeTextPhysicalGlyphs();
        freeSymbols();
        attachedFreeSymbols();
        denseSymbols();
        instrumentChangeAppearance();
        nativeInstrumentChangeFontScope();
        analyticalAndConductorSymbols();
        componentSymbols();
        var scene = Layout.engrave(ScoreFiles.read(Path.of("examples/instrument-directions.musicxml")), 145);
        harp(scene);
        tunings(scene);
        var marks = glyphs(scene);
        var codes = marks.stream().map(Glyph::code).toList();
        if (!codes.containsAll(List.of(0xe638, 0xe639, 0xec62, 0xe616, 0xe617, 0xe860, 0xe861, 0xe8c6))
                || codes.stream().filter(i -> i == 0xe863).count() != 2 || codes.stream().filter(i -> i == 0xe8ca).count() != 4)
            throw new AssertionError("Instrument directions " + codes);
        double top = scene.anchors().get(0).top();
        for (Glyph g : marks) {
            if ((g.code() == 0xe639 || g.code() == 0xe617 || g.code() == 0xe8c6) && g.y() <= top + 4)
                throw new AssertionError("Above/below instrument placement " + g);
        }
        if (scene.ink().stream().noneMatch(i -> i instanceof Label l && l.value().equals("mute")))
            throw new AssertionError("Other direction text");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <StaffText><text><sym>miscEyeglasses</sym></text></StaffText>
                <StaffText><text><sym>stringsMuteOn</sym></text></StaffText>
                <Symbol><name>stringsMuteOff</name><visible>0</visible></Symbol>
                <Symbol><name>accdnRH3RanksClarinet</name></Symbol>
                <StaffText><text><sym>accdnLH3RanksTuttiSquare</sym></text></StaffText>
                <StaffText><text><sym>stringsHarmonic</sym></text></StaffText>
                <StaffText><text>con <sym>stringsMuteOn</sym></text></StaffText>
                <StaffText><text><b><sym>pictSnareDrum</sym></b> + <sym>pictTriangle</sym></text></StaffText>
                <StaffText><text>pictTriangle</text></StaffText>
                <StaffText><text>plain <sym>unknownSymbol</sym>cue</text></StaffText>
                <StaffText><visible>0</visible><text>hide <sym>stringsMuteOff</sym></text></StaffText>
                <HarpPedalDiagram><pedalState>
                <string name="2">2</string><string name="1">1</string><string name="0">0</string>
                <string name="3">0</string><string name="4">1</string><string name="5">2</string>
                <string name="6">0</string></pedalState></HarpPedalDiagram>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>""";
        var nativeRoot = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        Scene imported = Layout.engrave(MuseScore.read(nativeRoot, null), 85);
        harp(imported);
        var nativeCodes = glyphs(imported).stream().map(Glyph::code).toList();
        if (!nativeCodes.containsAll(List.of(0xec62, 0xe616, 0xe8a1, 0xe8c5, 0xe614)) || nativeCodes.contains(0xe617))
            throw new AssertionError("Native staff symbols and visibility " + nativeCodes);
        var cues = Scene.leaves(imported.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.WORDS).map(Label::value).toList();
        if (cues.size() != 4 || !cues.containsAll(List.of("con \ue616", "\ue6d1 + \ue700", "pictTriangle", "plain cue")))
            throw new AssertionError("Mixed and literal staff text " + cues);
        if (!Metronome.MUSIC.matcher("\ue6d1\ue700").matches()
                || !Metronome.unicode("\ue6d1").equals("snare drum")
                || !Metronome.unicode("\ue700").equals("triangle")
                || Metronome.ascent("\ue700") < 2.3 || InstrumentDirection.extraWidth("\ue700", 2) < 1)
            throw new AssertionError("Inline glyph font, text equivalent or bounds");
        writtenPedals();
        nativeHarpTypography();
        nativeSticking();
        for (int code = 0xe8a0; code <= 0xe8c5; code++) {
            String sign = Character.toString(code);
            if (!Metronome.contains(sign) || !Metronome.MUSIC.matcher(sign).matches()
                    || !Metronome.unicode(sign).startsWith("accordion "))
                throw new AssertionError("Accordion rank " + Integer.toHexString(code));
        }
    }

    private static void analyticalAndConductorSymbols() throws Exception {
        String[] names = {
                "analyticsTheme", "analyticsThemeRetrograde", "analyticsThemeRetrogradeInversion", "analyticsThemeInversion",
                "analyticsTheme1", "analyticsInversion1", "analyticsChoralmelodie", "analyticsHauptrhythmus",
                "conductorStrongBeat", "conductorLeftBeat", "conductorRightBeat", "conductorWeakBeat",
                "conductorBeat2Simple", "conductorBeat3Simple", "conductorBeat4Simple", "conductorBeat2Compound",
                "conductorBeat3Compound", "conductorBeat4Compound", "conductorUnconducted", "pictEmptyTrap",
                "pictBeaterBox"};
        int[] codes = {
                0xe864, 0xe865, 0xe866, 0xe867, 0xe868, 0xe869, 0xe86a, 0xe86b,
                0xe890, 0xe891, 0xe892, 0xe893, 0xe894, 0xe895, 0xe896, 0xe897,
                0xe898, 0xe899, 0xe89a, 0xe6a9, 0xe7eb};
        var score = new StringBuilder();
        var expected = new java.util.HashSet<Integer>();
        for (int i = 0; i < names.length; i++) {
            var symbol = InstrumentDirection.find(names[i]);
            if (symbol == null || symbol.code() != codes[i] || symbol.width() <= 0 || symbol.height() <= 0
                    || !Metronome.contains(Character.toString(codes[i])))
                throw new AssertionError("SMuFL direction " + names[i]);
            expected.add(codes[i]);
            score.append("<measure><direction><direction-type><other-direction smufl='")
                    .append(names[i]).append("'/></direction-type></direction><note><pitch><step>G</step><octave>4</octave>")
                    .append("</pitch><duration>1</duration><type>quarter</type></note></measure>");
        }
        var scene = Layout.engrave(TestScores.parse(score.toString()), 120);
        var found = glyphs(scene).stream().map(Glyph::code).collect(java.util.stream.Collectors.toSet());
        if (!found.containsAll(expected)) throw new AssertionError("Missing explicit SMuFL direction cues");
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <Symbol><name>analyticsThemeRetrograde</name></Symbol>
                <StaffText><text><sym>conductorUnconducted</sym></text></StaffText>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var nativeCodes = glyphs(Layout.engrave(nativeScore, 100)).stream().map(Glyph::code).toList();
        if (!nativeCodes.containsAll(List.of(0xe865, 0xe89a)))
            throw new AssertionError("Imported native cue symbols " + nativeCodes);
    }

    private static void componentSymbols() throws Exception {
        String[] glyphs = {
                "arpeggiatoUp", "arpeggiatoDown", "arpeggiato", "harpPedalRaised",
                "harpPedalCentered", "harpPedalLowered", "harpPedalDivider", "harpTuningKeyHandle",
                "harpTuningKeyShank", "pictBeaterCombiningParentheses", "pictBeaterCombiningDashedCircle", "fretboard3String",
                "fretboard3StringNut", "fretboard4String", "fretboard4StringNut", "fretboard5String",
                "fretboard5StringNut", "fretboard6String", "fretboard6StringNut", "fretboardFilledCircle",
                "fretboardX", "fretboardO", "accdnCombRH3RanksEmpty", "accdnCombRH4RanksEmpty",
                "accdnCombLH2RanksEmpty", "accdnCombLH3RanksEmptySquare", "accdnCombDot",
                "keyboardPedalPed", "keyboardPedalP", "keyboardPedalE", "keyboardPedalD",
                "keyboardPedalDot", "keyboardPedalUp", "keyboardPedalHalf", "keyboardPedalUpNotch",
                "keyboardPedalHyphen", "keyboardPedalSost", "keyboardPedalS", "keyboardPedalHalf2",
                "keyboardPedalHalf3", "keyboardPedalUpSpecial", "keyboardPedalHookStart", "keyboardPedalHookEnd",
                "keyboardPedalParensLeft", "keyboardPedalParensRight", "csymDiminished", "csymHalfDiminished",
                "csymAugmented", "csymMajorSeventh", "csymMinor", "csymParensLeftTall",
                "csymParensRightTall", "csymBracketLeftTall", "csymBracketRightTall", "csymParensLeftVeryTall",
                "csymParensRightVeryTall", "csymAlteredBassSlash", "csymDiagonalArrangementSlash", "tuplet0",
                "tuplet1", "tuplet2", "tuplet3", "tuplet4",
                "tuplet5", "tuplet6", "tuplet7", "tuplet8",
                "tuplet9", "tupletColon", "csymAccidentalFlat", "csymAccidentalNatural",
                "csymAccidentalSharp", "csymAccidentalDoubleSharp", "csymAccidentalDoubleFlat", "csymAccidentalTripleSharp",
                "csymAccidentalTripleFlat"};
        for (String name : glyphs) {
            var symbol = InstrumentDirection.find(name);
            if (symbol == null || symbol.width() <= 0 || symbol.height() <= 0
                    || NotationComponents.caption(symbol.code()) == null)
                throw new AssertionError("Missing SMuFL notation component " + name);
        }
        String xml = """
                <measure><direction placement="below"><direction-type><other-direction smufl="keyboardPedalPed"/></direction-type></direction>
                <direction><direction-type><other-direction smufl="csymMajorSeventh"/></direction-type></direction>
                <direction><direction-type><other-direction smufl="tuplet5"/></direction-type></direction>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note></measure>
                """;
        var scene = Layout.engrave(TestScores.parse(xml), 90);
        if (!glyphs(scene).stream().map(Glyph::code).toList().containsAll(List.of(0xe650, 0xe873, 0xe885)))
            throw new AssertionError("Explicit pedal, chord and tuplet music glyphs");
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <StaffText><text>Hold <sym>keyboardPedalPed</sym> until <sym>keyboardPedalUp</sym></text></StaffText>
                <StaffText><text>C<sym>csymHalfDiminished</sym>7</text></StaffText>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var cues = Scene.leaves(Layout.engrave(nativeScore, 100).ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .map(Label::value).toList();
        if (!cues.containsAll(List.of("Hold \ue650 until \ue655", "C\ue8717"))
                || !Metronome.unicode("\ue650").equals("Ped.") || !Metronome.unicode("\ue871").equals("\u00f8")
                || !Metronome.unicode("\ue885").equals("5"))
            throw new AssertionError("Inline notation component import or PDF text");
    }

    private static void tunings(Scene scene) throws Exception {
        var arrows = glyphs(scene).stream().filter(g -> g.code() >= 0xe00b && g.code() <= 0xe00d).toList();
        TestScores.check(arrows.size() == 3 && arrows.stream().map(Glyph::code).distinct().count() == 3,
                "all staff division arrows");
        TestScores.check(scene.ink().stream().anyMatch(i -> i instanceof Label l &&
                l.value().equals("\ue834 = E5   \ue835 = B\u266d4   \ue836 = F\u266f4")), "spelled string tunings");
        var partial = TestScores.parse("""
                <measure><direction placement="below"><direction-type><scordatura>
                  <accord><tuning-step>G</tuning-step><tuning-alter>-0.333</tuning-alter>
                    <tuning-octave>3</tuning-octave></accord>
                  <accord string="12"><tuning-step>D</tuning-step><tuning-octave>2</tuning-octave></accord>
                </scordatura></direction-type></direction></measure>
                """);
        var cue = partial.staves().get(0).get(0).directions().get(0);
        TestScores.check(cue.below() && cue.value().equals("G3 (-33.3\u00a2)   \ue84c = D2"),
                "preserve fractional and unnumbered tunings");
    }

    private static void nativeSticking() throws Exception {
        for (int dependent : new int[] {0, 1}) {
            String xml = """
                    <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                    <stickingFontSize>16</stickingFontSize>
                    <stickingFontSpatiumDependent>%1$d</stickingFontSpatiumDependent>
                    <stickingColor r="255" g="0" b="0" a="255"/>
                    </Style><Staff><Measure><voice>
                    <Sticking><text>R</text></Sticking>
                    <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                    <StaffText><style>sticking</style><text>L</text></StaffText>
                    <Chord><durationType>quarter</durationType><Note><pitch>69</pitch></Note></Chord>
                    <Sticking><sizeIsSpatiumDependent>%2$d</sizeIsSpatiumDependent>
                    <placement>above</placement><text>RL</text></Sticking>
                    <Chord><durationType>quarter</durationType><Note><pitch>72</pitch></Note></Chord>
                    <Sticking><offset x="0.8" y="3.2"/><autoplace>0</autoplace><text>L</text></Sticking>
                    <Chord><durationType>quarter</durationType><Note><pitch>72</pitch></Note></Chord>
                    </voice></Measure></Staff></Score></museScore>
                    """.formatted(dependent, 1 - dependent);
            var score = TestScores.nativeScore(xml);
            var cues = score.staves().get(0).get(0).directions();
            if (cues.size() != 4 || cues.get(0).mark() != Score.Mark.STICKING || !cues.get(0).below()
                    || cues.get(1).mark() != Score.Mark.WORDS || cues.get(1).below()
                    || cues.get(2).mark() != Score.Mark.STICKING || cues.get(2).below()
                    || cues.get(3).mark() != Score.Mark.STICKING || !cues.get(3).below())
                throw new AssertionError("Native sticking marks " + cues);
            for (int i = 0; i < cues.size(); i++) {
                var cue = cues.get(i);
                boolean fixed = i == 2 ? dependent != 0 : dependent == 0;
                var local = NativeTextSizing.atStaff(cue, .7, 1.25);
                double expected = 3.2 * (fixed ? TextMetrics.nativePhysicalScale(1.25, .7) : 1);
                if (cue.style().argb() != 0xffff0000 || Math.abs(local.style().size() - expected) > 1e-9
                        || cue.placement().align() != Align.CENTER)
                    throw new AssertionError("Native sticking source style dep=" + dependent + " i=" + i + " cue=" + cue + " local=" + local + " expected=" + expected);
            }
            var scene = Layout.engrave(score, 100);
            var labels = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                    .filter(l -> l.mark() == Score.Mark.STICKING).toList();
            if (labels.size() != 3) throw new AssertionError("Native sticking layout count");
            int[] note = {0, 2, 3};
            for (int i = 0; i < labels.size(); i++) {
                var label = labels.get(i);
                var anchor = scene.anchors().get(note[i]);
                double width = label.content().width(label.style().size(), TextMetrics::instrumentEms);
                if (Math.abs(label.x() + width / 2 - anchor.headX() - (i == 2 ? .8 : 0)) > 1e-6)
                    throw new AssertionError("Native sticking center");
            }
            var first = labels.get(0);
            var last = labels.get(2);
            double rise = TextMetrics.inkBounds(first.content(), first.style().size()).rise();
            if (Math.abs(first.y() - scene.anchors().get(0).top() - rise - 6) > 1e-6
                    || Math.abs(last.y() - scene.anchors().get(3).top() - 7.2) > 1e-6)
                throw new AssertionError("Native sticking automatic clearance or authored baseline");
        }
    }

    private static void nativeHarpTypography() throws Exception {
        for (int dependent : new int[] {0, 1}) {
            String xml = """
                    <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                    <harpPedalDiagramFontSize>20</harpPedalDiagramFontSize>
                    <harpPedalTextDiagramFontSize>16</harpPedalTextDiagramFontSize>
                    <harpPedalDiagramFontSpatiumDependent>%1$d</harpPedalDiagramFontSpatiumDependent>
                    <harpPedalTextDiagramFontSpatiumDependent>%1$d</harpPedalTextDiagramFontSpatiumDependent>
                    <harpPedalDiagramColor r="255" g="0" b="0" a="255"/>
                    <harpPedalTextDiagramColor r="0" g="0" b="255" a="255"/>
                    </Style><Staff><Measure><voice>
                    <HarpPedalDiagram><sizeIsSpatiumDependent>%2$d</sizeIsSpatiumDependent><pedalState>
                    <string name="0">0</string><string name="1">1</string><string name="2">2</string>
                    <string name="3">0</string><string name="4">1</string><string name="5">2</string>
                    <string name="6">0</string></pedalState></HarpPedalDiagram>
                    <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                    <HarpPedalDiagram><isDiagram>0</isDiagram><sizeIsSpatiumDependent>%2$d</sizeIsSpatiumDependent>
                    <text>E<sym>csymAccidentalFlat</sym> F<sym>csymAccidentalNatural</sym> G<sym>csymAccidentalSharp</sym></text>
                    </HarpPedalDiagram>
                    <Chord><durationType>quarter</durationType><Note><pitch>69</pitch></Note></Chord>
                    </voice></Measure></Staff></Score></museScore>
                    """.formatted(dependent, 1 - dependent);
            var cues = TestScores.nativeScore(xml).staves().get(0).get(0).directions();
            if (cues.size() != 2 || cues.get(0).below() || !cues.get(1).below()
                    || cues.get(0).style().argb() != 0xffff0000 || cues.get(1).style().argb() != 0xff0000ff
                    || cues.get(0).style().size() != 1.8 || cues.get(1).style().size() != 3.2
                    || !cues.get(1).value().equals("E\ued60 F\ued61 G\ued62"))
                throw new AssertionError("Native harp typography " + cues);
            for (double[] size : new double[][] {{1, 1.25}, {1, 2.5}, {.7, 1.75}}) {
                double ratio = dependent != 0 ? 1 : TextMetrics.nativePhysicalScale(size[1], size[0]);
                var diagram = NativeTextSizing.atStaff(cues.get(0), size[0], size[1]);
                var text = NativeTextSizing.atStaff(cues.get(1), size[0], size[1]);
                if (Math.abs(MarkAppearance.symbolScale(diagram) - ratio) > 1e-9
                        || Math.abs(text.style().size() - 3.2 * ratio) > 1e-9
                        || Math.abs(text.content().musicScale() - .8 * ratio) > 1e-9)
                    throw new AssertionError("Native harp size scopes");
                double[] widths = {.487, .417, .587};
                for (int i = 0; i < 3; i++) {
                    var glyph = text.content().inline(0xed60 + i);
                    if (Math.abs(glyph.width() - widths[i] * ratio) > .005 * ratio)
                        throw new AssertionError("Native harp accidental ink");
                }
            }
        }
    }

    private static void writtenPedals() throws Exception {
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <HarpPedalDiagram><isDiagram>0</isDiagram>
                <text>E<sym>csymAccidentalFlat</sym> F<sym>csymAccidentalNatural</sym> <br/>D<sym>csymAccidentalSharp</sym></text>
                </HarpPedalDiagram>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                <HarpPedalDiagram><isDiagram>0</isDiagram><placement>above</placement>
                <pedalState><string name="0">1</string><string name="1">1</string></pedalState>
                <text>D<sym>csymAccidentalNatural</sym></text></HarpPedalDiagram>
                <Chord><durationType>quarter</durationType><Note><pitch>69</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>""";
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        Score score = MuseScore.read(root, null);
        var cues = score.staves().get(0).get(0).directions();
        if (cues.size() != 2 || !cues.get(0).below() || cues.get(1).below()
                || !cues.get(0).value().equals("E\u266d F\u266e\nD\u266f") || !cues.get(1).value().equals("D\u266e"))
            throw new AssertionError("Written harp changes " + cues);
        var scene = Layout.engrave(score, 85);
        if (glyphs(scene).stream().anyMatch(g -> g.code() >= 0xe680 && g.code() <= 0xe683))
            throw new AssertionError("Unexpected pedal diagram for written changes");
    }

    private static void denseSymbols() {
        for (boolean below : new boolean[]{false, true}) {
            var expressions = new Expressions();
            var ink = new java.util.ArrayList<Ink>();
            for (int i = 0; i < 20; i++)
                expressions.add(new Score.Direction(Score.Time.ZERO, Score.Mark.INSTRUMENT_SYMBOL,
                        "pictXyl", below), 8 + i * 2.8);
            expressions.add(new Score.Direction(Score.Time.ZERO, Score.Mark.WORDS, "cue", below), 9);
            expressions.finish(ink, 0, 0, 78, 20, 4, 85);
            var signs = ink.stream().filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
            if (signs.size() != 20 || signs.stream().map(Glyph::y).distinct().count() != 2)
                throw new AssertionError("Dense instrument cues should alternate rows " + signs);
            double inner = signs.get(0).y(), outer = signs.get(1).y();
            if (below ? inner < 26 || outer < inner + 2.9 : inner > 19.6 || outer > inner - 2.9)
                throw new AssertionError("Instrument cue clearance");
            var cue = ink.stream().filter(Label.class::isInstance).map(Label.class::cast).findFirst().orElseThrow();
            if (below ? cue.y() <= outer + 1 : cue.y() >= outer - 2.5)
                throw new AssertionError("Text must still clear instrument signs");
        }
    }
}

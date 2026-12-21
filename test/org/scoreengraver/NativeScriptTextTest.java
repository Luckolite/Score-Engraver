package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.TestScores.check;
import static org.scoreengraver.Scene.*;

final class NativeScriptTextTest {
    static void run() throws Exception {
        var node = Xml.parse(new ByteArrayInputStream("<text>2<sup>2</sup>2<sub>2</sub>2</text>".getBytes(StandardCharsets.UTF_8)));
        var style = new Score.TextStyle(false, false, 10);
        var text = NativeText.credit(node, style);
        check(text.hasScript() && text.runs().size() == 5 && text.value().equals("22222"), "native script markup retains five source runs");
        var superscript = text.runs().get(1).style();
        var subscript = text.runs().get(3).style();
        near(superscript.printedSize(), 6, "superscript actual size");
        near(subscript.printedSize(), 6, "subscript actual size");
        near(superscript.baselineShift(), -4.25, "superscript native baseline");
        near(subscript.baselineShift(), 2.27, "subscript native baseline");
        near(text.width(10), TextMetrics.ems("2") * 42, "script width reserves actual printed size");
        var bounds = TextMetrics.inkBounds(text, 10);
        check(bounds.rise() > TextMetrics.inkBounds(new StyledText("2"), 10).rise(), "superscript expands optical rise");
        check(bounds.drop() > TextMetrics.inkBounds(new StyledText("2"), 10).drop(), "subscript expands optical drop");
        var scaled = text.scaled(.5);
        near(scaled.runs().get(1).style().baselineShift(), superscript.baselineShift() * .5, "native script baseline follows text physical scale");
        check(text.slice(1, 2).runs().get(0).style().script() == Score.TextStyle.Script.SUPERSCRIPT, "script style survives row slicing");
        var music = Xml.parse(new ByteArrayInputStream("<text><sup><sym>gClef</sym></sup></text>".getBytes(StandardCharsets.UTF_8)));
        var glyph = NativeText.credit(music, style, 20);
        near(glyph.inlineAt(0).fontSize(), 16, "native musical script preserves dedicated full glyph size");
        near(TextMetrics.inkBounds(glyph, 10).rise(), NativeTextSymbol.nativePageInline(glyph.value().charAt(0), 20).rise() + 8.26,
                "native musical script shifts by dedicated musical size");
        scriptOutline(text);
        nativeStaffGlyphs();
        nativePedalScripts();
    }
    private static void scriptOutline(StyledText text) {
        var attributed = new java.text.AttributedString(text.value());
        int offset = 0;
        for (var run : text.runs()) {
            PdfDrawing.assignFamilies(attributed, offset, run);
            offset += run.text().length();
        }
        var context = new java.awt.font.FontRenderContext(new java.awt.geom.AffineTransform(), true, true);
        var layout = PdfDrawing.scriptLayout(text, attributed, context, 1000);
        var first = layout.getBlackBoxBounds(0, 1).getBounds2D();
        var superscript = layout.getBlackBoxBounds(1, 2).getBounds2D();
        var normal = layout.getBlackBoxBounds(2, 3).getBounds2D();
        var subscript = layout.getBlackBoxBounds(3, 4).getBounds2D();
        var last = layout.getBlackBoxBounds(4, 5).getBounds2D();
        check(Math.abs(superscript.getHeight() / first.getHeight() - .6) < .015
                && Math.abs(subscript.getHeight() / first.getHeight() - .6) < .015, "desktop shaped scripts retain the printed size ratio");
        near(first.getMaxY(), normal.getMaxY(), "script does not alter following ordinary baseline");
        near(first.getMaxY(), last.getMaxY(), "subscript does not alter following ordinary baseline");
        var scene = new Scene(100, 100, java.util.List.of(new Caption(Credits.Role.TITLE, text, 20, 20, 10, Align.LEFT)), java.util.List.of());
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("font:6.0px") && svg.contains("baseline-shift='4.25'") && svg.contains("baseline-shift='-2.27'"),
                "SVG script font and baseline match the shared geometry");
    }

    private static void nativeStaffGlyphs() throws Exception {
        int[] sizes = {6, 10, 18};
        String[] tags = {"", "sup", "sub"};
        // Staff-space bottom bearings from independently printed native controls.
        double[][] automatic = {{-.6056, -1.1045, -.5597}, {-.5618, -1.1746, -.5618}, {-.5575, -1.3139, -.5575}};
        double[][] manual = {{-.6056, -1.1045, -.3284}, {-.3416, -1.1746, .1213}, {.1829, -1.3139, 1.0144}};
        for (int i = 0; i < sizes.length; i++) for (int j = 0; j < tags.length; j++) for (boolean auto : new boolean[]{false, true}) {
            String mark = tags[j].isEmpty() ? "<sym>gClef</sym>" : "<" + tags[j] + "><sym>gClef</sym></" + tags[j] + ">";
            String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                    + "<staffTextMusicalSymbolSize>" + sizes[i] + "</staffTextMusicalSymbolSize><spatium>1.75</spatium></Style>"
                    + "<Part><Staff id='1'><StaffType group='pitched'/></Staff></Part><Staff id='1'><Measure><voice>"
                    + "<StaffText><autoplace>" + (auto ? 1 : 0) + "</autoplace><text>" + mark + "</text></StaffText>"
                    + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                    + "</voice></Measure></Staff></Score></museScore>";
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var symbol = Scene.leaves(scene.ink(), false).filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast)
                    .filter(m -> m.role() == SymbolRole.STAFF_TEXT).findFirst().orElseThrow();
            double bottom = symbol.bottom() - scene.anchors().get(0).top();
            double expected = (auto ? automatic : manual)[i][j];
            check(Math.abs(bottom - expected) < .03, "native scripted glyph maintains dedicated size and reference baseline " + sizes[i] + "/" + tags[j] + "/" + auto);
        }
    }

    private static void nativePedalScripts() throws Exception {
        var normal = pedalParts("Ped &lt;sym&gt;keyboardPedalPed&lt;/sym&gt;");
        var raised = pedalParts("Ped &lt;sup&gt;&lt;sym&gt;keyboardPedalPed&lt;/sym&gt;&lt;/sup&gt;");
        near(pedalGlyphOffset(raised) - pedalGlyphOffset(normal), -1.652, "native pedal script follows dedicated full musical symbol size");
        var words = pedalParts("Ped&lt;sup&gt;2&lt;/sup&gt;");
        var script = words.stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.content().hasScript()).findFirst().orElseThrow();
        near(script.content().runs().get(0).style().printedSize(), script.style().size() * .6,
                "ordinary scripted pedal caption retains its typed run through line layout");
    }

    private static java.util.List<Ink> pedalParts(String beginText) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score>"
                + "<Part><Staff id='1'><StaffType group='pitched'/></Staff></Part><Staff id='1'><Measure><voice>"
                + "<Spanner type='Pedal'><Pedal><beginText>" + beginText + "</beginText><beginHookType>0</beginHookType>"
                + "</Pedal><next><location><fractions>1/1</fractions></location></next></Spanner>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                + "<Spanner type='Pedal'><prev><location><fractions>-1/1</fractions></location></prev></Spanner>"
                + "</voice></Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        return Scene.leaves(scene.ink(), false).filter(ExtensionFragment.class::isInstance).map(ExtensionFragment.class::cast)
                .filter(f -> f.kind().family() == Score.Extension.Kind.PEDAL).findFirst().orElseThrow().parts();
    }

    private static double pedalGlyphOffset(java.util.List<Ink> parts) {
        var label = parts.stream().filter(Label.class::isInstance).map(Label.class::cast).findFirst().orElseThrow();
        var glyph = parts.stream().filter(Glyph.class::isInstance).map(Glyph.class::cast).findFirst().orElseThrow();
        return glyph.y() - label.y();
    }

    private static void near(double a,double b,String message) { check(Math.abs(a-b)<1e-8,message+" "+a+" vs "+b); }
    public static void main(String[] args) throws Exception { run(); }
}

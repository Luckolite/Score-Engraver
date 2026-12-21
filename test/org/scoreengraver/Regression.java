package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

public final class Regression {
    public static void main(String[] files) throws Exception {
        JavaCompatTest.run();
        PageLayoutTest.run();
        FinalEnsembleTurnTest.run();
        NativeBraceSpreadTest.run();
        HorizontalFrameTest.run();
        NativeHorizontalTextTest.run();
        NativeHorizontalEnclosureTest.run();
        NativeItalicContourTest.run();
        NativePlainExpressionTest.run();
        NativeTempoAnchorTest.run();
        NativeTempoNumericTextTest.run();
        NativeStaffTextAdvanceTest.run();
        NativeStaffTextOverhangTest.run();
        NativeFrameTest.run();
        NativeTitleEnclosureTest.run();
        StaffLayoutTest.run();
        ReducedStaffBarlineTest.run();
        SystemSpacingTest.run();
        CurveLayoutTest.run();
        HorizontalClipTest.run();
        VoiceLayoutTest.run();
        NotationMarksTest.run();
        RhythmLayoutTest.run();
        SignatureLayoutTest.run();
        EndingTest.run();
        MultiRestTest.run();
        TextLayoutTest.run();
        UserTextStyleTest.run();
        Formats.run();
        RunningFrameTest.run();
        CreditSymbolTest.run();
        NativePageSymbolTest.run();
        NativeScriptTextTest.run();
        NativeLinkedSpanTest.run();
        DrumMapTest.main(new String[0]);
        HarmonyTest.main(new String[0]);
        SystemDirectionTest.verify();
        DivisionsTest.main(new String[0]);
        FiguredBassTest.main(new String[0]);
        MeasureRepeatTest.run();
        SlashTest.run();
        CueTest.run();
        HeadParenthesesTest.run();
        BeamShapeTest.run();
        BeamedRestTest.run();
        MeterLabelTest.run();
        MeterDisplayTest.run();
        KeySignatureTest.run();
        ClefDisplayTest.run();
        NotePrintTest.run();
        StringTechniqueTest.run();
        OrnamentTest.run();
        ChordLineTest.run();
        InstrumentDirectionTest.run();
        SmuflFallbackTest.run();
        PercussionTest.run();
        basicEngraving();
        for (String file : files) {
            verify(ScoreFiles.read(Path.of(file)));
        }
        System.out.println("Passed");
    }

    private static void basicEngraving() throws Exception {
        String pitch = "<pitch><step>C</step><octave>4</octave></pitch>";
        String note = "<note>" + pitch + "<duration>1</duration><type>16th</type></note>";
        String attributes = "<attributes><divisions>4</divisions></attributes>";
        String bar = "<measure>" + attributes + note.repeat(8) + "</measure>";
        var restScore = parse("<measure><note><rest measure='yes'/><duration>4</duration></note></measure>");
        var rest = Layout.engrave(restScore, 60).anchors().get(0);
        check(rest.headX() > rest.x(), "center whole measure rest independently of beat");
        String row = bar.replace("<measure>", "<measure><print new-system='yes'/>");
        var forced = Layout.pages(parse(bar + row + row.replace("new-system", "new-page")), 114, 160);
        check(forced.get(1).scene().ink().stream().anyMatch(op -> op instanceof Scene.Caption c
                && c.role() == Credits.Role.PAGE && c.text().equals("2") && c.align() == Scene.Align.LEFT),
                "verso page number");
        check(forced.size() == 2 && forced.get(0).end() == 2, "explicit page break");
        var balanced = Layout.pages(parse(row.repeat(5)), 114, 48);
        check(balanced.size() == 2 && balanced.get(0).end() == 3, "avoid orphan system");
        var score = parse(bar);
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        check(scene.ink().stream().filter(Scene.Beam.class::isInstance).count() == 4, "beat groups");
        check(scene.equals(Layout.engrave(score, Layout.DEFAULT_WIDTH)), "stable drawing");
        String second = note.replace("<note>", "<note><chord/>").replace("<step>C", "<step>D");
        for (String stem : java.util.List.of("up", "down")) {
            var chord = parse("<measure>" + attributes + note.replace("</note>", "<stem>" + stem
                    + "</stem></note>") + second + "</measure>");
            var heads = Layout.engrave(chord, 100).anchors();
            check(heads.get(0).x() == heads.get(1).x(), "retain shared time");
            check(Math.abs(heads.get(0).headX() - heads.get(1).headX()) > 1, "separate seconds");
        }
        String shortEnd = note.replace("16th", "32nd");
        String pulse = attributes.replace(">4<", ">8<") + note.replace(">1<", ">2<").repeat(2);
        var mixed = Layout.engrave(parse("<measure>" + pulse + shortEnd + "</measure>"), 100);
        check(mixed.ink().stream().filter(Scene.Beam.class::isInstance).count() == 4, "secondary break");
        String start = note.replace("</note>", "<notations><slur type='start' placement='above'/>"
                + "<tied type='start'/></notations></note>");
        String stop = start.replace("'start'", "'stop'");
        var split = Layout.engrave(parse("<measure>" + attributes + start + "</measure>"
                + "<measure><print new-system='yes'/>" + stop + "</measure>"), 100);
        check(split.ink().stream().filter(Scene.Curve.class::isInstance).count() == 4, "split spans");
        String grace = "<note><grace slash='yes'/>" + pitch + "<type>eighth</type></note>";
        var ornament = Layout.engrave(parse("<measure>" + attributes + grace + grace + note + "</measure>"), 90);
        var graceAnchors = ornament.anchors();
        check(Math.abs(graceAnchors.get(1).x() - graceAnchors.get(0).x() - 1.25) < .001,
                "consecutive beamed grace notes share a compact spacing");
        check(graceAnchors.get(2).x() - graceAnchors.get(1).x() >= 2,
                "last grace note clears the main attack");
        String sharpGrace = grace.replace("<octave>", "<alter>1</alter><octave>")
                .replace("</note>", "<accidental>sharp</accidental></note>");
        var chromaticGrace = Layout.engrave(parse("<measure>" + attributes + grace + sharpGrace + note + "</measure>"), 90).anchors();
        check(chromaticGrace.get(1).x() - chromaticGrace.get(0).x() > 1.5,
                "internal grace spacing retains accidentals");
        String isolatedGrace = "<score-partwise><identification><encoding><supports element='beam' type='yes'/>"
                + "</encoding></identification><part><measure>" + attributes + grace + grace + note
                + "</measure></part></score-partwise>";
        var separateGraces = Layout.engrave(MusicXml.read(new ByteArrayInputStream(
                isolatedGrace.getBytes(StandardCharsets.UTF_8))), 90).anchors();
        check(separateGraces.get(1).x() - separateGraces.get(0).x() >= 2,
                "isolated grace flags keep their spacing");
        for (String lyric : List.of("", "<lyric><text>ah</text></lyric>")) {
            String beat = "<note>" + pitch + "<duration>1</duration><type>quarter</type></note>";
            var pickup = parse("<measure>" + beat + grace + beat.repeat(2)
                    + beat.replace("</note>", lyric + "</note>") + "</measure>").withLastSystemFillLimit(0);
            var wide = Layout.engrave(pickup, 82).anchors();
            check(Math.abs(2 * wide.get(2).x() - wide.get(0).x() - wide.get(3).x()) < .001,
                    "grace note preserves the pulse");
            var narrow = Layout.engrave(pickup, 32).anchors();
            check(narrow.get(1).x() - narrow.get(0).x() >= 1.45 && narrow.get(4).x() < 32,
                    "grace note clears preceding attack on a tight line");
        }
        var interrupted = Layout.engrave(parse("<measure>" + attributes + note + grace + note + "</measure>"), 90);
        check(interrupted.ink().stream().filter(Scene.Beam.class::isInstance).count() == 2, "beam through grace");
        check(interrupted.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .anyMatch(l -> l.x() != l.endX() && l.y() != l.endY()), "grace slash");
        String declared = "<score-partwise><identification><encoding><supports element='beam' type='yes'/>"
                + "</encoding></identification><part>" + bar + "</part></score-partwise>";
        var flagged = Layout.engrave(MusicXml.read(new ByteArrayInputStream(
                declared.getBytes(StandardCharsets.UTF_8))), 90);
        check(flagged.ink().stream().noneMatch(Scene.Beam.class::isInstance), "declared beam support");
        var compact = Layout.engrave(parse(bar.repeat(3)), 100);
        check(compact.anchors().stream().map(Scene.Anchor::y).distinct().count() == 1, "avoid orphan bar");
        var poly = parse("<measure>" + attributes + "<note><grace/>" + pitch + "<type>eighth</type></note>"
                + note + note.replace("<note>", "<note><chord/>")
                + "<backup><duration>1</duration></backup>"
                + note.replace("<note>", "<note><voice>2</voice>") + note + "</measure>");
        var events = poly.staves().get(0).get(0).events();
        check(events.get(4).onset().equals(new Time(1, 4)), "voice cursor");
        var anchors = Layout.engrave(poly, Layout.DEFAULT_WIDTH).anchors();
        check(anchors.get(0).x() < anchors.get(1).x(), "grace spacing");
        check(anchors.get(1).x() == anchors.get(2).x() && anchors.get(2).x() == anchors.get(3).x(),
                "chord and voice alignment");
        check(new Time(1, 3).plus(new Time(1, 6)).equals(new Time(1, 2)), "exact tuplets");
    }

    // Expand the notehead ellipse by the Bravura dot radius. Both glyph
    // origins are on their left edge, so compare centres in staff spaces.
    private static void verifyDot(Scene.Glyph dot, java.util.List<Scene.Ink> system) {
        double r = .2 * dot.scale();
        for (var op : system) {
            if (!(op instanceof Scene.Glyph head)) continue;
            double radius = Notehead.radius(head.code()) * head.scale();
            if (radius == 0) continue;
            double dx = (head.x() + radius - dot.x() - r) / (radius + r);
            double dy = (head.y() - dot.y()) / (.5 * head.scale() + r);
            check(dx * dx + dy * dy >= 1, "augmentation dot overlaps notehead");
        }
    }

    static int verifyPages(Score score) {
        var prepared = Layout.prepare(score, score.paper());
        for (var box : prepared.boxes()) {
            check(Double.isFinite(box.minimumGap()) && box.minimumGap() <= 3.00001, "invalid system clearance");
            double top = prepared.scene().anchors().subList(box.firstAnchor(), box.endAnchor()).stream()
                    .mapToDouble(Scene.Anchor::top).min().orElse(box.bottom());
            var system = prepared.scene().ink().subList(box.firstInk(), box.endInk());
            for (var op : system) {
                if (op instanceof Scene.Glyph g && g.code() == 0xe1e7) verifyDot(g, system);
                if (op instanceof Scene.Caption c && switch (c.role()) {
                    case TITLE, SUBTITLE, COMPOSER, LYRICIST, ARRANGER -> true;
                    default -> false;
                }) check(c.y() + c.size() * .25 < top, "heading touches music");
            }
        }
        var continuous = prepared.scene();
        var pages = prepared.pages();
        int expected = score.staves().stream().flatMap(java.util.List::stream)
                .mapToInt(b -> b.events().size()).sum();
        check(expected == continuous.anchors().size(), "missing events before pagination");
        int bar = 0, anchor = 0, ink = 0;
        int physical = 0;
        for (var page : pages) {
            boolean explicitBlank = page.first() == page.end() && score.numbering().pageNumbers().blankBefore(page.first()) > 0;
            Paper area = explicitBlank ? score.paper() : score.paper().localPages().getOrDefault(page.first(), score.paper());
            Paper sheet = area.side(score.numbering().pageNumbers().side(physical++));
            boolean framePage = page.end() == bar && prepared.boxes().stream()
                    .anyMatch(box -> box.first() == page.first() && box.frameOnly());
            check(page.first() == bar && (page.end() > bar || framePage || explicitBlank), "non-contiguous pages");
            for (var staff : score.staves())
                for (int i = bar + 1; i < page.end(); i++)
                    check(staff.get(i).before() != Break.PAGE, "missed page break");
            var scene = page.scene();
            long displayPage = score.numbering().pageNumbers().offset() + (long) physical;
            var running = score.numbering().nativePageClearance(sheet, physical, pages.size(), Long.toString(displayPage));
            for (var a : scene.anchors()) {
                var source = continuous.anchors().get(anchor++);
                check(a.bar() >= bar && a.bar() < page.end() && a.bar() == source.bar()
                        && a.staff() == source.staff() && a.index() == source.index(), "wrong page anchor");
                check(a.y() > 0 && a.y() < scene.height() && Math.abs(a.x() - source.x() - sheet.left() + area.left()) < 1e-7
                        && a.x() > 0 && a.x() < scene.width()
                        && Math.abs((a.y() - a.top()) - (source.y() - source.top())) < 1e-7,
                        "page anchor position");
            }
            var lyricEnds = new java.util.HashMap<Double, Double>();
            for (var op : scene.ink()) {
                if (op instanceof Scene.PageFrame frame) {
                    if (frame.role() == Credits.Role.PAGE || frame.role() == Credits.Role.FOOTER) {
                        boolean footer = frame.role() == Credits.Role.FOOTER;
                        Double clearance = footer ? running.footer() : running.header();
                        check(clearance != null, "running frame requires native band");
                        verifyNativeBounds(frame.left(), frame.right(), frame.top(), frame.bottom(), sheet, clearance, footer, scene, score);
                        continue;
                    }
                    check(frame.left() >= -1e-7 && frame.right() <= scene.width() + 1e-7
                            && frame.top() >= -1e-7 && frame.bottom() <= scene.height() + 1e-7, "title text frame outside page");
                }
                if (op instanceof Scene.Caption c) {
                    if (c.role() == Credits.Role.LYRIC) {
                        double half = c.halfWidth();
                        check(c.x() - half >= lyricEnds.getOrDefault(c.y(), 0.0)
                                && c.x() + half <= scene.width(), "overlapping lyric");
                        lyricEnds.put(c.y(), c.x() + half);
                    }
                    check(c.y() > 0 && c.y() < scene.height(), "caption outside page");
                    if (c.role() == Credits.Role.PAGE) {
                        if (running.header() == null) check(c.y() + c.size() * .3 < sheet.top(), "header outside margin");
                        else verifyNativeBand(c, sheet, running.header(), false, scene, score);
                        continue;
                    }
                    if (c.role() == Credits.Role.FOOTER) {
                        if (running.footer() == null) check(c.y() - c.size() > sheet.height() - sheet.bottom(), "footer outside margin");
                        else verifyNativeBand(c, sheet, running.footer(), true, scene, score);
                        continue;
                    }
                    if (c.role() == Credits.Role.TITLE) check(bar == 0 || score.systemLayout().frames().entrySet().stream()
                            .anyMatch(entry -> entry.getKey() >= page.first() && entry.getKey() <= page.end()
                                    && entry.getValue().stream().flatMap(frame -> frame.entries().stream())
                                    .anyMatch(credit -> credit.role() == Credits.Role.TITLE)),
                            "title outside first page without an authored frame");
                }
                if (op instanceof Scene.Raster image) {
                    check(image.x() >= 0 && image.y() >= 0 && image.x() + image.width() <= scene.width()
                            && image.y() + image.height() <= scene.height(), "image outside page");
                    if (image.pageCredit()) continue;
                }
                if (op instanceof Scene.Diagram d) {
                    var extent = d.frame().reach(d.name(), d.stacks());
                    check(d.x() >= extent.left() && d.x() + extent.right() <= scene.width() && d.top() >= 0
                            && d.top() + d.frame().height(d.name(), d.stacks()) <= scene.height(),
                            "diagram outside page");
                }
                if (op instanceof Scene.Arpeggio a)
                    check(a.x() > 0 && a.x() < scene.width() && a.top() >= 0 && a.bottom() <= scene.height()
                            && a.top() < a.bottom(), "arpeggio bounds");
                if (op instanceof Scene.Slide s)
                    check(s.x() > 0 && s.endX() <= scene.width() && s.x() < s.endX()
                            && Math.min(s.y(), s.endY()) >= 0 && Math.max(s.y(), s.endY()) <= scene.height(),
                            "slide bounds");
                check(op.getClass() == continuous.ink().get(ink++).getClass(), "page primitive");
            }
            bar = page.end();
        }
        check(bar == score.staves().get(0).size() && anchor == continuous.anchors().size()
                && ink == continuous.ink().size(), "lost page content");
        return pages.size();
    }

    private static void verifyNativeBand(Scene.Caption caption, Paper paper, double clearance,
                                         boolean footer, Scene scene, Score score) {
        var bounds = TextMetrics.inkBounds(caption.content(), caption.size());
        double top = caption.y() - bounds.rise(), bottom = caption.y() + bounds.drop();
        double width = caption.content().width(caption.size());
        double left = switch (caption.align()) {
            case LEFT -> caption.x();
            case CENTER -> caption.x() - width / 2;
            case RIGHT -> caption.x() - width;
        };
        verifyNativeBounds(left, left + width, top, bottom, paper, clearance, footer, scene, score);
    }

    private static void verifyNativeBounds(double left, double right, double top, double bottom,
                                           Paper paper, double clearance, boolean footer, Scene scene, Score score) {
        double tolerance = 1e-7;
        check(left >= -tolerance && right <= paper.width() + tolerance
                && top >= -tolerance && bottom <= paper.height() + tolerance, "native running text outside page");
        double staffEdge = footer ? paper.height() - paper.bottom() : paper.top();
        check(footer ? top >= staffEdge - clearance - tolerance : bottom <= staffEdge + clearance + tolerance,
                "native running text outside declared clearance");
        for (var anchor : scene.anchors()) {
            var bar = score.staves().get(anchor.staff()).get(anchor.bar());
            double height = bar.heightAt(bar.printTime(bar.events().get(anchor.index())));
            double edge = footer ? anchor.top() + height * anchor.staffScale() : anchor.top();
            check(footer ? top >= edge - tolerance : bottom <= edge + tolerance,
                    "native running text touches staff rules");
        }
    }

    static int verify(Score score) {
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        for (var op : scene.ink()) {
            if (op instanceof Scene.Label l)
                check(l.x() >= 0 && l.x() < scene.width() && l.y() >= 2 && l.y() + .6 <= scene.height(),
                        "label outside");
            if (op instanceof Scene.Hairpin h)
                check(h.x() < h.endX() && Math.min(h.y(), h.endY()) > .6 && Math.max(h.y(), h.endY()) + .6 < scene.height(), "hairpin outside");
        }
        var ids = new HashSet<String>();
        var columns = new java.util.HashMap<String, Double>();
        int count = 0;
        for (var staff : score.staves()) for (var bar : staff) count += bar.events().size();
        for (var a : scene.anchors()) {
            check(ids.add(a.staff() + "/" + a.bar() + "/" + a.index()), "duplicate anchor");
            check(a.x() > 0 && a.x() < scene.width() && a.y() > 0 && a.y() < scene.height(), "outside");
            var e = score.staves().get(a.staff()).get(a.bar()).events().get(a.index());
            String key = a.bar() + "/" + e.onset() + "/" + e.graceIndex();
            Double previous = columns.put(key, a.x());
            check(previous == null || previous == a.x(), "misaligned onset");
        }
        check(ids.size() == count, "missing anchor");
        return count;
    }
}

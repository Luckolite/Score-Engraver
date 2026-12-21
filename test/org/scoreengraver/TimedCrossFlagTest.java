package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.TestScores.*;

final class TimedCrossFlagTest {
    private static final String START = "<measure><attributes><divisions>4</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><staves>2</staves></attributes>";
    private static final String DOTTED = "<note><pitch><step>C</step><octave>3</octave></pitch><stem>up</stem>"
            + "<duration>3</duration><voice>1</voice><type>eighth</type><dot/><staff>2</staff>";
    private static final String UPPER = "<note><pitch><step>C</step><octave>4</octave></pitch>"
            + "<duration>1</duration><voice>1</voice><type>16th</type><staff>1</staff>";
    private static final String LAST = "<note><pitch><step>C</step><octave>3</octave></pitch>"
            + "<duration>4</duration><voice>1</voice><type>quarter</type><staff>2</staff></note>";

    static void run() throws Exception {
        for (String space : List.of("yes","no")) {
            String hide = "<attributes><staff-details number='1' print-object='no' print-spacing='" + space + "'/></attributes>";
            String show = "<attributes><staff-details number='1' print-object='yes'/></attributes>";
            String fake = "<forward><duration>1</duration></forward>";
            verify(START + DOTTED + "<beam>begin</beam></note>" + hide + UPPER + "<beam>end</beam></note>" + LAST,
                    START + DOTTED + "</note>" + hide + fake + LAST, 3, 2);
            verify(START + hide + UPPER + "<beam>begin</beam></note>" + DOTTED + "<beam>end</beam></note>" + show + LAST,
                    START + hide + fake + DOTTED + "</note>" + show + LAST, 3, 2);
            String bothHide = hide.replace(" number='1'", "");
            String bothShow = show.replace(" number='1'", "");
            String upperPair = UPPER + "<beam>continue</beam></note>";
            verify(START + DOTTED + "<beam>begin</beam></note>" + bothHide + upperPair.repeat(2) + bothShow
                            + DOTTED + "<beam>end</beam></note>" + LAST,
                    START + DOTTED + "</note>" + bothHide + fake.repeat(2) + bothShow + DOTTED + "</note>" + LAST, 5, 3);
        }
        simultaneous();
        String beam = START + DOTTED + "<beam>begin</beam></note>" + UPPER + "<beam>end</beam></note>" + LAST;
        var score = parse(beam + "</measure>");
        var scene = Layout.engrave(score, 82);
        check(Scene.leaves(scene.ink()).anyMatch(Scene.Beam.class::isInstance)
                && Scene.leaves(scene.ink()).noneMatch(i -> i instanceof Scene.Glyph g && g.flag()),
                "fully printed cross beam keeps its authored grouping");
    }

    private static void simultaneous() throws Exception {
        for (boolean cross : List.of(true,false)) for (String octave : List.of("3","4")) {
            for (String pitch : List.of("C","D","E","F","G","A","B")) for (String stem : List.of("up","down")) {
                String other = "<backup><duration>8</duration></backup><note><pitch><step>" + pitch
                        + "</step><octave>" + octave + "</octave></pitch><stem>" + stem + "</stem>"
                        + "<duration>4</duration><voice>2</voice><type>quarter</type><staff>2</staff></note>";
                String scope = cross ? " number='1'" : " number='2'";
                String hide = "<attributes><staff-details" + scope + " print-object='no'/></attributes>";
                String show = "<attributes><staff-details" + scope + " print-object='yes'/></attributes>";
                String second = cross ? UPPER : UPPER.replace("<staff>1</staff>", "<staff>2</staff>");
                String start = START.replace("</attributes>", "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>");
                Score score = parse(start + DOTTED + "<beam>begin</beam></note>" + hide
                        + second + "<beam>end</beam></note>" + show + LAST + other + "</measure>");
                Scene scene = Layout.engrave(score, 82);
                var flag = Scene.leaves(scene.ink()).filter(i -> i instanceof Scene.Glyph glyph && glyph.flag())
                        .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
                var anchor = scene.anchors().stream().filter(a -> score.staves().get(a.staff()).get(a.bar())
                        .events().get(a.index()).voice().equals("2")).findFirst().orElseThrow();
                var event = score.staves().get(anchor.staff()).get(anchor.bar()).events().get(anchor.index());
                double radius = event.inkHeadRadius() * event.headScale();
                boolean clash = VoiceClearance.flagOverlap(flag, anchor.y(), .55 * event.headScale())
                        && flag.x() < anchor.headX() + radius && VoiceClearance.flagRight(flag) > anchor.headX() - radius;
                check(!clash, "newly isolated flag clears simultaneous printed voice head");
            }
        }
    }

    private static void verify(String bridge, String ordinary, int bridgeCount, int ordinaryCount) throws Exception {
        var crossScore = parse(bridge + "</measure>");
        var ordinaryScore = parse(ordinary + "</measure>");
        var scene = Layout.engrave(crossScore, 82);
        var control = Layout.engrave(ordinaryScore, 82);
        check(scene.anchors().size() == bridgeCount && control.anchors().size() == ordinaryCount,
                "suppressed bridge members retain playback anchors");
        List<Double> crossOffsets = offsets(crossScore, scene);
        List<Double> controlOffsets = offsets(ordinaryScore, control);
        check(crossOffsets.size() == controlOffsets.size(), "visible singleton flags have the same attack count");
        for (int i = 0; i < crossOffsets.size(); i++)
            check(Math.abs(crossOffsets.get(i) - controlOffsets.get(i)) < 1e-7,
                    "cross-beam singleton reuses ordinary flag dot clearance");
    }

    private static List<Double> offsets(Score score, Scene scene) {
        var anchors = scene.anchors().stream().filter(anchor -> score.staves().get(anchor.staff())
                .get(anchor.bar()).events().get(anchor.index()).printedDots() > 0).toList();
        var dots = Scene.leaves(scene.ink()).filter(i -> i instanceof Scene.Glyph glyph && glyph.code() == 0xe1e7)
                .map(Scene.Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Glyph::x)).toList();
        var flags = Scene.leaves(scene.ink()).filter(i -> i instanceof Scene.Glyph glyph && glyph.flag())
                .map(Scene.Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Glyph::x)).toList();
        check(anchors.size() == dots.size() && dots.size() == flags.size(), "each visible dotted singleton has one flag");
        var result = new java.util.ArrayList<Double>();
        for (int i = 0; i < dots.size(); i++) {
            check(dots.get(i).x() > VoiceClearance.flagRight(flags.get(i)) + .2, "cross singleton flag clears dot");
            result.add(dots.get(i).x() - anchors.get(i).headX());
        }
        return List.copyOf(result);
    }
}

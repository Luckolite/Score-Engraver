package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class TimedRepeatSizeTest {
    private static final String OPEN = "<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>";
    private static final String NOTE = "<note><pitch><step>G</step><octave>4</octave></pitch>"
            + "<duration>1</duration><type>quarter</type></note>";
    private static final String REST = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note>";
    private static final String SIZE = "<attributes><staff-details><staff-size>60</staff-size></staff-details></attributes>";
    private static final String CLOSE = "</measure>";
    private static String repeat(int count) { return "<attributes><measure-style><measure-repeat type='start'>" + count
            + "</measure-repeat></measure-style></attributes>"; }
    private static String multi(int count) { return "<attributes><measure-style><multiple-rest>" + count
            + "</multiple-rest></measure-style></attributes>"; }

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        singleRepeat();
        doubleRepeat();
        inheritedMultirest();
        changedMultirest();
    }

    private static Glyph repeatGlyph(Scene scene, int code) {
        return ScaledObstacles.collect(scene.ink()).stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(glyph -> glyph.code() == code).findFirst().orElseThrow();
    }

    private static void singleRepeat() throws Exception {
        var score = parse(OPEN + NOTE.repeat(4) + CLOSE + "<measure>" + repeat(1) + NOTE.repeat(2) + SIZE + NOTE.repeat(2) + CLOSE);
        var scene = Layout.engrave(score, 120);
        var sign = repeatGlyph(scene, 0xe500);
        var hidden = scene.anchors().stream().filter(anchor -> anchor.bar() == 1).toList();
        check(hidden.size() == 4 && scene.anchors().size() == 8 && sign.scale() == .6,
                "single measure repeat prints at center's effective size without discarding hidden playback anchors");
        for (int i = 0; i < hidden.size(); i++)
            check(hidden.get(i).staffScale() == (i < 2 ? 1 : .6), "each repeated hidden attack retains local source magnification");
    }

    private static void doubleRepeat() throws Exception {
        String ordinary = "<measure>" + NOTE.repeat(4) + CLOSE;
        var score = parse(OPEN + NOTE.repeat(4) + CLOSE + ordinary + "<measure>" + repeat(2) + NOTE.repeat(4) + SIZE + CLOSE + ordinary);
        var scene = Layout.engrave(score, 120);
        var sign = repeatGlyph(scene, 0xe501);
        check(scene.anchors().size() == 16 && sign.scale() == 1 && repeatGlyph(scene, 0xe082).scale() == .8,
                "double measure repeat symbol uses strict outgoing staff size at shared boundary");
        check(scene.anchors().stream().filter(anchor -> anchor.bar() == 3).allMatch(anchor -> anchor.staffScale() == .6),
                "second repeated measure inherits closing size without changing anchor count");
    }

    private record PhysicalRest(MultiRest rest, double scale, double translationY) {}

    private static void multirests(List<Ink> ink, double scale, double y, List<PhysicalRest> result) {
        for (Ink item : ink) {
            if (item instanceof Scaled nested) multirests(nested.parts(), scale * nested.factor(), y + scale * nested.y(), result);
            else if (item instanceof MultiRest rest) result.add(new PhysicalRest(rest, scale, y));
        }
    }

    private static List<PhysicalRest> multirests(Scene scene) {
        var result = new ArrayList<PhysicalRest>();
        multirests(scene.ink(), 1, 0, result);
        return result;
    }

    private static void inheritedMultirest() throws Exception {
        var score = parse(OPEN + NOTE.repeat(2) + SIZE + NOTE.repeat(2) + CLOSE
                + "<measure>" + multi(2) + REST + CLOSE + "<measure>" + REST + CLOSE);
        var scene = Layout.engrave(score, 120);
        var rests = multirests(scene);
        var anchors = scene.anchors().stream().filter(anchor -> anchor.bar() >= 1).toList();
        check(rests.size() == 1 && rests.get(0).rest().count() == 2 && rests.get(0).scale() == .6 && anchors.size() == 2,
                "inherited local size is preserved for an actual two-measure rest group");
        var rest = rests.get(0);
        double center = rest.translationY() + rest.scale() * rest.rest().centerY();
        check(Math.abs(rest.scale() * rest.rest().style().thickness() - .42) < 1e-9
                && anchors.stream().allMatch(anchor -> anchor.staffScale() == .6 && Math.abs(anchor.y() - center) < 1e-9),
                "actual H-bar stroke and hidden rest anchors have inherited scale");
    }

    private static void changedMultirest() throws Exception {
        var score = parse(OPEN + multi(2) + REST + "<backup><duration>2</duration></backup>" + SIZE + CLOSE
                + "<measure>" + REST + CLOSE);
        var scene = Layout.engrave(score, 120);
        check(multirests(scene).isEmpty() && scene.anchors().size() == 2,
                "an authored size transition inside a multi-rest prevents compression but preserves both rests");
    }
}

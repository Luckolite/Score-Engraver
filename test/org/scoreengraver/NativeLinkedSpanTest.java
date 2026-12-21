package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Duplicate reciprocal endpoints and diagonal pedal changes at a system break. */
final class NativeLinkedSpanTest {
    private static final String OPEN = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score>"
            + "<Style><spatium>1.75</spatium><enableVerticalSpread>0</enableVerticalSpread></Style>"
            + "<Part><Staff id='1'><StaffType group='pitched'/></Staff></Part><Staff id='1'>";
    private static final String NOTE = "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
    private static final String CLOSE = "</Staff></Score></museScore>";

    static void run() throws Exception {
        hairpins(1, 2);
        hairpins(2, 2);
        pedal(1, false);
        pedal(1, true);
        pedal(2, false);
        pedal(2, true);
    }

    private static Score parse(String body) throws Exception {
        String xml = OPEN + body + CLOSE;
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }

    private static void hairpins(int openings, int closings) throws Exception {
        String start = "<Spanner type='HairPin'><HairPin><subtype>1</subtype></HairPin><next><location>"
                + "<fractions>1/1</fractions></location></next></Spanner>";
        String stop = "<Spanner type='HairPin'><prev><location><fractions>-1/1</fractions></location></prev></Spanner>";
        var score = parse("<Measure><voice>" + start.repeat(openings) + NOTE + stop.repeat(closings) + "</voice></Measure>");
        var begun = new HashSet<String>();
        var ended = new HashSet<String>();
        int ends = 0;
        for (Direction d : score.staves().get(0).get(0).directions()) {
            if (d.mark() == Mark.CRESCENDO || d.mark() == Mark.DIMINUENDO) begun.add(d.value());
            if (d.mark() == Mark.STOP) { ended.add(d.value()); ends++; }
        }
        check(begun.size() == openings && begun.equals(ended) && ends == openings,
                "duplicate reciprocal direction ends are suppressed, but coincident authored openings stay independent");
    }

    private static void pedal(int endHook, boolean successor) throws Exception {
        String opening = "<Spanner type='Pedal'><Pedal><beginHookType>1</beginHookType><endHookType>" + endHook
                + "</endHookType></Pedal><next><location><measures>1</measures></location></next></Spanner>";
        String close = "<Spanner type='Pedal'><prev><location><measures>-1</measures></location></prev></Spanner>";
        String next = successor ? "<Spanner type='Pedal'><Pedal><beginHookType>" + endHook
                + "</beginHookType><endHookType>1</endHookType></Pedal><next><location><fractions>1/1</fractions>"
                + "</location></next></Spanner>" : "";
        String nextEnd = successor ? "<Spanner type='Pedal'><prev><location><fractions>-1/1</fractions></location></prev></Spanner>" : "";
        var score = parse("<Measure><voice>" + opening + NOTE + "</voice><LayoutBreak><subtype>page</subtype></LayoutBreak></Measure>"
                + "<Measure><voice>" + close + next + NOTE + nextEnd + "</voice></Measure>");
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 2, "pedal continuation source has an authored page turn");
        var first = lines(pages.get(0).scene());
        var second = lines(pages.get(1).scene());
        boolean linked = endHook == 2 && successor;
        check(first.size() == 1 && first.get(0).end() != linked, "only a linked diagonal change carries the end into the next system");
        if (linked) {
            check(second.size() == 1 && !second.get(0).start() && second.get(0).changes().size() == 1,
                    "incoming diagonal continuation and successor join at the first downbeat");
            check(second.get(0).changes().get(0) > 0, "incoming pedal stub has positive printed length");
        } else check(second.size() == (successor ? 1 : 0), "isolated and vertical hook closures end on the prior system");
        check(SpanAudit.timedOmissions(score) == 0, "pedal source span audit counts each joined printed fragment");
    }

    private static List<ExtensionLine> lines(Scene scene) {
        return Scene.leaves(scene.ink(), false).filter(ExtensionFragment.class::isInstance).map(ExtensionFragment.class::cast)
                .filter(f -> f.kind().family() == Extension.Kind.PEDAL).flatMap(f -> f.parts().stream())
                .filter(ExtensionLine.class::isInstance).map(ExtensionLine.class::cast).toList();
    }
    public static void main(String[] args) throws Exception { run(); }
}

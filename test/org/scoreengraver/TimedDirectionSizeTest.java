package org.scoreengraver;

import java.util.List;
import java.util.Comparator;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Mark;
import static org.scoreengraver.TestScores.*;

final class TimedDirectionSizeTest {
    private static final String OPEN = "<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>";
    private static final String NOTE = "<note><pitch><step>G</step><octave>4</octave></pitch>"
            + "<duration>1</duration><type>quarter</type></note>";
    private static final String REDUCE = "<attributes><staff-details><staff-size>60</staff-size></staff-details></attributes>";
    private static final double RATIO = .6;

    private static String direction(String placement, String type) {
        return "<direction placement='" + placement + "'><direction-type>" + type + "</direction-type></direction>";
    }
    private static Scene scene(String before, String after) throws Exception {
        return Layout.engrave(parse(OPEN + before + REDUCE + after + "</measure>"), 110);
    }
    private static <T extends Ink> List<T> find(Scene scene, Class<T> type) {
        return Scene.leaves(scene.ink()).filter(type::isInstance).map(type::cast).toList();
    }
    private static void ratio(String mark, double before, double after, boolean audit) {
        if (audit) System.out.printf("%s %.5f -> %.5f ratio %.5f%n", mark, before, after, after / before);
        else check(Math.abs(after / before - RATIO) < 1e-8, mark + " follows local staff magnification");
    }

    static void run() throws Exception { main(); }

    public static void main(String... args) throws Exception {
        boolean audit = args.length > 0;
        words(audit);
        dynamics(audit);
        fermata(audit);
        wedge(audit);
        octave(audit);
        pedal(audit);
    }

    private static void words(boolean audit) throws Exception {
        String music = direction("above", "<words font-size='10'>dolce</words>") + NOTE.repeat(2);
        var labels = find(scene(music, music), Label.class).stream().filter(label -> label.mark() == Mark.WORDS)
                .sorted(Comparator.comparingDouble(Label::x)).toList();
        check(labels.size() == 2, "two staff words remain printed");
        ratio("staff-word style", labels.get(0).style().size(), labels.get(1).style().size(), audit);
        ratio("staff-word text run", labels.get(0).content().height(labels.get(0).style().size()),
                labels.get(1).content().height(labels.get(1).style().size()), audit);
    }

    private static void dynamics(boolean audit) throws Exception {
        String music = direction("below", "<dynamics><p/></dynamics>") + NOTE.repeat(2);
        var labels = find(scene(music, music), Label.class).stream().filter(label -> label.mark() == Mark.DYNAMIC)
                .sorted(Comparator.comparingDouble(Label::x)).toList();
        check(labels.size() == 2, "two dynamics remain printed");
        ratio("dynamic size", DynamicGlyph.scale(labels.get(0).style()), DynamicGlyph.scale(labels.get(1).style()), audit);
    }

    private static void fermata(boolean audit) throws Exception {
        String music = NOTE.replace("</note>", "<notations><fermata type='upright'/></notations></note>") + NOTE;
        var signs = find(scene(music, music), Glyph.class).stream().filter(glyph -> glyph.code() == 0xe4c0)
                .sorted(Comparator.comparingDouble(Glyph::x)).toList();
        check(signs.size() == 2, "two fermata signs remain printed");
        ratio("fermata glyph", signs.get(0).scale(), signs.get(1).scale(), audit);
    }

    private static void wedge(boolean audit) throws Exception {
        String music = direction("below", "<wedge type='crescendo' number='1' spread='12'/>") + NOTE
                + direction("below", "<wedge type='stop' number='1' spread='12'/>") + NOTE;
        var signs = find(scene(music, music), Hairpin.class).stream().sorted(Comparator.comparingDouble(Hairpin::x)).toList();
        check(signs.size() == 2, "two hairpins remain printed");
        ratio("hairpin stroke", signs.get(0).width(), signs.get(1).width(), audit);
        ratio("hairpin opening", Math.max(signs.get(0).leftGap(), signs.get(0).rightGap()),
                Math.max(signs.get(1).leftGap(), signs.get(1).rightGap()), audit);
    }

    private static void octave(boolean audit) throws Exception {
        String music = direction("above", "<octave-shift type='down' number='1' size='8'/>") + NOTE
                + direction("above", "<octave-shift type='stop' number='1' size='8'/>") + NOTE;
        var signs = find(scene(music, music), Ottava.class).stream().sorted(Comparator.comparingDouble(Ottava::x)).toList();
        check(signs.size() == 2, "two octave lines remain printed");
        ratio("octave glyph", signs.get(0).style().glyphScale(), signs.get(1).style().glyphScale(), audit);
        ratio("octave stroke", signs.get(0).style().line().width(), signs.get(1).style().line().width(), audit);
    }

    private static void pedal(boolean audit) throws Exception {
        String music = direction("below", "<pedal type='start' line='yes' sign='no' number='1'/>") + NOTE
                + direction("below", "<pedal type='stop' line='yes' sign='no' number='1'/>") + NOTE;
        var signs = find(scene(music, music), ExtensionLine.class).stream().sorted(Comparator.comparingDouble(ExtensionLine::x)).toList();
        check(signs.size() == 2, "two pedal spans remain printed");
        ratio("pedal stroke", signs.get(0).line().width(), signs.get(1).line().width(), audit);
    }
}

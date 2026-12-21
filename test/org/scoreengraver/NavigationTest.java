package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Mark.*;

final class NavigationTest {
    private static List<Glyph> signs(Scene scene) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() >= 0xe047 && g.code() <= 0xe04b).toList();
    }

    private static List<Label> jumps(Scene scene) {
        return scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == JUMP).toList();
    }

    private static Scene render(Path file, String input) throws Exception {
        Files.writeString(file, input);
        return Layout.engrave(ScoreFiles.read(file), 100);
    }

    static void run(Path file) throws Exception {
        var xml = render(file, """
                <score-partwise><part><measure>
                  <barline location="left"><segno/></barline>
                  <direction><direction-type><segno/></direction-type></direction>
                  <direction placement="below"><direction-type><coda smufl="codaSquare"/></direction-type></direction>
                  <direction><direction-type><coda print-object="no"/></direction-type></direction>
                  <note><rest/><duration>4</duration><type>whole</type></note>
                  <direction><direction-type><words>D.S. al Coda</words></direction-type><sound dalsegno="1"/></direction>
                  <barline location="right"><coda/></barline>
                </measure></part></score-partwise>
                """);
        var literal = xml.ink().stream().filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast)
                .filter(mark -> mark.role() == SymbolRole.STAFF_TEXT).toList();
        var boundary = xml.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(mark -> Navigation.nativeMark(mark.mark())).toList();
        var jump = xml.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(mark -> mark.mark() == NAVIGATION_WORDS && mark.value().equals("D.S. al Coda")).findFirst().orElseThrow();
        double top = xml.anchors().get(0).top();
        if (literal.size() != 2 || boundary.size() != 2 || literal.get(0).glyph().code() != 0xe047
                || literal.get(1).glyph().code() != 0xe049 || literal.get(0).bottom() >= top
                || literal.get(1).top() <= top + 4 || boundary.get(0).mark() != REPEAT_OPEN_MARKER
                || jump.y() >= top)
            throw new AssertionError("Barline signs, beat signs, placement and hidden marker");

        var nativeScore = render(file, """
                <museScore><Score><Staff><Measure>
                  <Marker><label>segno</label></Marker>
                  <Jump><jumpTo>segno</jumpTo><playUntil>coda</playUntil></Jump>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>tocoda</label><text>To <sym>coda</sym></text></Marker>
                  <voice><StaffText><text><sym>coda</sym></text></StaffText>
                    <Rest><durationType>whole</durationType></Rest>
                    <Marker><visible>0</visible><label>fine</label></Marker></voice>
                </Measure><Measure>
                  <voice><Rest><durationType>whole</durationType></Rest>
                    <Jump><jumpTo>start</jumpTo><playUntil>fine</playUntil></Jump></voice>
                </Measure><Measure>
                  <voice><Rest><durationType>whole</durationType></Rest><StaffText><text>Fine</text></StaffText></voice>
                </Measure></Staff></Score></museScore>
                """);
        var marks = signs(nativeScore);
        var words = jumps(nativeScore);
        if (!words.stream().map(Label::value).toList().equals(List.of("D.S. al Coda", "To ", "D.C. al Fine", "Fine"))
                || marks.size() != 3 || marks.get(0).code() != 0xe047 || marks.get(1).code() != 0xe048
                || marks.get(2).x() <= words.get(1).x() || nativeScore.anchors().size() != 4)
            throw new AssertionError("Native markers, mixed sign and text, or written measure order");
        if (Math.abs(marks.get(1).y() - words.get(0).y()) < 2)
            throw new AssertionError("Coda collides with return instruction");
        modern(file);
        literal(file);
        grouped(file);
        placement(file);
        legacyVersion(file);
        explicitMarkerType(file);
        xmlStyle(file);
    }

    private static void modern(Path file) throws Exception {
        Scene scene = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                  <repeatLeftFontSize>10</repeatLeftFontSize><repeatLeftColor r="255" g="0" b="0" a="255"/>
                  <repeatRightFontSize>16</repeatRightFontSize><repeatRightColor r="0" g="0" b="255" a="255"/>
                  <repeatLeftMusicalSymbolSize>36</repeatLeftMusicalSymbolSize>
                </Style><Staff><Measure>
                  <Marker><label>segno</label><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>tocoda</label><text>To <sym>coda</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><style>repeat_right</style><label>fine</label><text>Fine</text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Jump><jumpTo>segno</jumpTo><playUntil>coda</playUntil><text>D.S. al Coda</text></Jump>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).toList();
        if (labels.size() != 4 || labels.get(0).mark() != REPEAT_MARKER || labels.get(3).mark() != REPEAT_JUMP
                || labels.get(0).style().argb() != 0xffff0000 || labels.get(2).style().argb() != 0xff0000ff
                || labels.get(2).style().size() != labels.get(3).style().size())
            throw new AssertionError("Native repeat styles or marker/JUMP role: " + labels);
        var segno = labels.get(0).content().inline(0xe047);
        var coda = labels.get(1).content().inline(0xe048);
        if (segno == null || coda == null || Math.abs(segno.verticalScale() - .725) > .001
                || Math.abs(coda.verticalScale() - .725) > .001 || Navigation.pathCount(labels.get(1).content()) != 2)
            throw new AssertionError("Native navigation glyph optical size, mixed text, or path count");
        double top = scene.anchors().get(0).top();
        if (labels.stream().anyMatch(l -> l.y() >= top)) throw new AssertionError("Native navigation above staff");
    }

    private static void literal(Path file) throws Exception {
        Scene scene = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                  <repeatLeftFontSize>16</repeatLeftFontSize>
                </Style><Staff><Measure>
                  <Marker><label>custom</label><text><sym>gClef</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>custom</label><text>Play <sym>accidentalSharp</sym> and <sym>dynamicForte</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).toList();
        if (labels.size() != 2 || Navigation.pathCount(labels.get(1).content()) != 4)
            throw new AssertionError("Repeat instructions must preserve custom literal music glyphs and text");
        var clef = labels.get(0).content().inline(0xe050);
        var sharp = labels.get(1).content().inline(0xe262);
        var forte = labels.get(1).content().inline(0xe522);
        if (clef == null || sharp == null || forte == null || Math.abs(clef.scale() - .725) > .002
                || Math.abs(sharp.verticalScale() - .694) > .002 || Math.abs(forte.scale() - 1.617) > .003
                || Math.abs(sharp.baselineShift() + 1.404) > .025)
            throw new AssertionError("Custom navigation symbol appearance or repeat-text baseline");
    }

    private static void grouped(Path file) throws Exception {
        Scene scene = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                  <repeatLeftFontSize>10</repeatLeftFontSize>
                </Style><Staff><Measure>
                  <Marker><label>custom</label><text><sym>segno</sym> <sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>custom</label><text><font size="8"/><sym>segno</sym> <font size="22"/><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>custom</label><text><font size="16"/>To <font size="8"/><sym>coda</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).toList();
        if (labels.size() != 3 || labels.get(0).value().length() != 2 || labels.get(1).value().length() != 2
                || Navigation.pathCount(labels.get(0).content()) != 1 || Navigation.pathCount(labels.get(1).content()) != 2
                || Navigation.pathCount(labels.get(2).content()) != 2)
            throw new AssertionError("Grouped music spans or intervening repeat-sign whitespace");
        double regular = labels.get(0).content().inline(0xe047).baselineShift();
        double formatted = labels.get(1).content().inline(0xe047).baselineShift();
        double mixed = labels.get(2).content().inline(0xe048).baselineShift();
        if (Math.abs(regular - .332) > .001 || Math.abs(formatted - .199) > .002 || Math.abs(mixed + .103) > .002)
            throw new AssertionError("Music signs must use shared repeat music baselines independent of inline glyph size");
        Scene repeated = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Staff><Measure>
                  <Marker><label>custom</label><text>To <sym>coda</sym><font size="16"/> now <sym>coda</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var label = repeated.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).findFirst().orElseThrow();
        int first = label.value().indexOf(0xe048), last = label.value().lastIndexOf(0xe048);
        if (first == last || Math.abs(label.content().inlineAt(first).baselineShift() - .332) > .002
                || Math.abs(label.content().inlineAt(last).baselineShift() + .103) > .002)
            throw new AssertionError("Repeated signs must follow the preceding ordinary text format independently");
    }

    private static void placement(Path file) throws Exception {
        Scene scene = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                  <repeatLeftOffset x="1.25" y="-5"/><repeatLeftAlign>right,baseline</repeatLeftAlign>
                  <user1FontSize>10</user1FontSize><user1MusicalSymbolSize>20</user1MusicalSymbolSize>
                  <user1Offset x="1.25" y="-2.5"/><user1Align>right,baseline</user1Align>
                </Style><Staff><Measure>
                  <Marker><label>segno</label><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>segno</label><offset x="1.25" y="-2.5"/><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>segno</label><minDistance>2</minDistance><offset x="0" y="1.5"/><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><style>user_1</style><label>segno</label><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).toList();
        double top = scene.anchors().get(0).top();
        if (labels.size() != 4 || Math.abs(labels.get(0).y() - top + 2) > .002
                || Math.abs(labels.get(1).y() - top + 2.5) > .002 || Math.abs(labels.get(3).y() - top + 2.5) > .002)
            throw new AssertionError("Repeat style offsets vs authored absolute local offsets");
        double bottom = labels.get(2).y() + labels.get(2).content().inline(0xe047).drop();
        double authoredScale = labels.get(3).content().inline(0xe047).verticalScale();
        if (Math.abs(bottom - top + 2.055) > .005 || Math.abs(authoredScale - .725 * 20 / 18) > .002)
            throw new AssertionError("Repeat local minimum distance or named music-font size");
    }

    private static void legacyVersion(Path file) throws Exception {
        String source = """
                <museScore version="%s"><programVersion>%s</programVersion><Score><Staff><Measure>
                  <Marker><label>segno</label><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>coda</label><text><sym>coda</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>tocoda</label><text>To <sym>coda</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>fine</label><text>Fine</text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """;
        for (String version : List.of("3.02", "4.50", "4.60")) {
            boolean old = !version.equals("4.60");
            var scene = render(file, source.formatted(version, version));
            var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                    .filter(l -> Navigation.nativeMark(l.mark())).toList();
            if (labels.size() != 4 || labels.get(0).mark() != (old ? REPEAT_OPEN_MARKER : REPEAT_MARKER)
                    || labels.get(1).mark() != REPEAT_MARKER || labels.get(2).mark() != (old ? REPEAT_OPEN_MARKER : REPEAT_MARKER)
                    || labels.get(3).mark() != REPEAT_MARKER)
                throw new AssertionError("Native repeat style migration at 4.60: " + version);
            double first = labels.get(0).x() + labels.get(0).content().inline(0xe047).advance() / 2;
            double left = scene.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                    .filter(line -> line.role() == LineRole.STAFF).mapToDouble(Line::x).min().orElseThrow();
            if (old && Math.abs(first - left) > .1 || !old && first < left + 5)
                throw new AssertionError("Legacy opening marker should anchor to system start: " + version + " first=" + first + " left=" + left);
        }
    }

    private static void xmlStyle(Path file) throws Exception {
        Scene scene = render(file, """
                <score-partwise version="4.0"><part><measure>
                  <direction placement="above"><direction-type><segno color="#FF0000" font-size="20"/></direction-type></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure><measure>
                  <direction placement="below"><direction-type><coda smufl="codaSquare" color="#0000FF"/></direction-type></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure><measure>
                  <direction><direction-type><words color="#0000FF" font-size="20">D.S. al Coda</words></direction-type><sound dalsegno="1"/></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure><measure>
                  <direction placement="above"><direction-type><segno default-y="30"/></direction-type></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """);
        var symbols = scene.ink().stream().filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast)
                .filter(mark -> mark.role() == SymbolRole.STAFF_TEXT).toList();
        var words = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(mark -> mark.mark() == NAVIGATION_WORDS).findFirst().orElseThrow();
        double top = scene.anchors().get(0).top();
        if (symbols.size() != 3 || symbols.get(0).glyph().argb() != 0xffff0000
                || symbols.get(1).glyph().argb() != 0xff0000ff || symbols.get(1).glyph().code() != 0xe049
                || Math.abs(symbols.get(0).glyph().scale() - .404) > .001
                || Math.abs(symbols.get(1).top() - top - 6.5) > .05 || symbols.get(2).bottom() > top - 2.9
                || words.style().argb() != 0xff0000ff || Math.abs(words.style().size() - 4) > .005)
            throw new AssertionError("MusicXML return sign and instruction appearance, staff placement, or size");
        double note = scene.anchors().stream().filter(a -> a.bar() == 2).findFirst().orElseThrow().headX();
        if (Math.abs(words.x() - note) > 1.5) throw new AssertionError("Sound-linked words must stay at their written beat");
    }


    private static void explicitMarkerType(Path file) throws Exception {
        Scene scene = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                  <user1FontSize>10</user1FontSize>
                </Style><Staff><Measure>
                  <Marker><markerType>segno</markerType><style>user_1</style><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><style>user_1</style><text><sym>segno</sym></text><markerType>segno</markerType></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>coda</label><markerType>coda</markerType></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><markerType>segno</markerType><text/></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>segno</label></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Jump><jumpTo>start</jumpTo><playUntil>fine</playUntil></Jump>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).toList();
        if (labels.size() != 3 || labels.get(0).mark() != REPEAT_OPEN_MARKER || labels.get(1).mark() != REPEAT_OPEN_MARKER
                || labels.get(2).mark() != REPEAT_MARKER || !labels.get(2).value().equals("To Coda"))
            throw new AssertionError("Explicit native marker types, canonical defaults and empty playback marks");
        double named = labels.get(0).content().inline(0xe047).verticalScale();
        double canonical = labels.get(1).content().inline(0xe047).verticalScale();
        if (Math.abs(named - .725 * 10 / 18) > .002 || Math.abs(canonical - .725) > .002)
            throw new AssertionError("Native marker type resets its earlier text style but preserves a following style");
    }
}

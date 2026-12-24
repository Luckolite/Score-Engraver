package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.Glyph;

/** Written shape notes share a pitch and duration model with ordinary notes. */
final class NoteheadTest {
    private NoteheadTest() {}

    private static Scene render(String part) throws Exception {
        var score = MusicXml.read(new ByteArrayInputStream(part.getBytes(StandardCharsets.UTF_8)));
        if (!score.staves().get(0).get(0).events().get(1).onset().equals(new Score.Time(1, 1)))
            throw new AssertionError("Unexpected attack time");
        return Layout.engrave(score, 90);
    }

    static void run() throws Exception {
        outlineWeight();
        namedHeads();
        wideLabels();
        shapeSchemes();
        smuflHeads();
        contourClearance();
        protrudingTieHeads();
        specialHeadStemAnchors();
        exceptionalVoiceSeparation();
        exceptionalChordSides();
        explicitSmuflVariants();
        headTypes();
        longValues();
        relativePositions();
        absoluteStemTips();
        doubleStems();
        NoteColorTest.run();
        String[] names = {"do", "re", "mi", "fa", "fa up", "so", "la", "ti", "circle dot", "circled",
                "arrow up", "arrow down", "left triangle"};
        int[] filled = {0xe1bb, 0xe1bd, 0xe1b9, 0xe1b5, 0xe1b7, 0xe1b1, 0xe1b3, 0xe1bf, 0xe115, 0xe0e4,
                0xe0f0, 0xe0f4, 0xe0c0};
        for (int i = 0; i < names.length; i++) {
            Notehead head = Notehead.musicXml(names[i]);
            if (head.glyph(4) != filled[i] || Notehead.radius(head.glyph(2)) <= 0
                    || Notehead.radius(head.glyph(1)) <= 0) throw new AssertionError(names[i]);
        }
        if (Notehead.parse("sol") != Notehead.SOL || Notehead.parse("diamond-old").glyph(4) != 0xe0e2)
            throw new AssertionError("Native shape aliases");

        String part = """
                <score-partwise><part><measure>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>
                  <type>quarter</type><notehead>%s</notehead></note>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                </measure></part></score-partwise>
                """;
        Scene visible = render(part.formatted("normal"));
        Scene hidden = render(part.formatted("none"));
        if (!visible.anchors().equals(hidden.anchors()) || hidden.anchors().size() != 2
                || hidden.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem()).count() != 2
                || hidden.ink().stream().filter(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0).count() != 1)
            throw new AssertionError("Omitting a notehead must preserve stems and attack positions");

        String chord = """
                <Chord><durationType>quarter</durationType><StemDirection>%s</StemDirection>
                <Note><head>fa</head><pitch>67</pitch></Note></Chord>
                """;
        String xml = "<museScore><Score><Staff><Measure><voice>" + chord.formatted("up")
                + chord.formatted("down") + "</voice></Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var codes = Layout.engrave(score, 90).ink().stream().filter(Glyph.class::isInstance)
                .map(Glyph.class::cast).map(Glyph::code).filter(c -> Notehead.radius(c) > 0).toList();
        if (!codes.equals(List.of(0xe1b7, 0xe1b5))) throw new AssertionError("Stem-dependent fa: " + codes);
    }

    private static void wideLabels() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>16th</type><stem>up</stem><notehead-text><display-text>unknown</display-text></notehead-text>"
                + "%s</note>";
        var score = TestScores.parse("<measure>" + note.formatted("").repeat(4) + "</measure>");
        var events = score.staves().get(0).get(0).events();
        if (events.stream().anyMatch(e -> e.headWidthFactor() < 2))
            throw new AssertionError("Long custom text should widen the notehead");
        var scene = Layout.engrave(score, 40);
        var heads = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.headLabel() != null)
                .map(Glyph.class::cast).toList();
        var stems = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).toList();
        for (int i = 0; i < heads.size(); i++) {
            Glyph head = heads.get(i);
            double width = 2 * Notehead.radius(head.code()) * head.scale();
            if (head.scale() < 2 * head.verticalScale() || Math.abs(head.verticalScale() - 1.08) > 1e-6)
                throw new AssertionError("Label widened or distorted the wrong dimension");
            if (Math.abs(stems.get(i).x() - head.x() - width + Chord.STEM_WIDTH / 2) > 1e-6)
                throw new AssertionError("A widened head must touch its shaft");
            if (i + 1 < heads.size() && head.x() + width >= heads.get(i + 1).x())
                throw new AssertionError("Adjacent custom heads must clear each other");
        }
        String tied = note.formatted("<notations><tied type='start'/></notations>").replace("<type>16th</type>", "<type>quarter</type>")
                + note.formatted("<notations><tied type='stop'/></notations>").replace("<type>16th</type>", "<type>quarter</type>");
        var tieScene = Layout.engrave(TestScores.parse("<measure>" + tied + "</measure>"), 70);
        var tieHeads = Scene.leaves(tieScene.ink()).filter(op -> op instanceof Glyph g && g.headLabel() != null)
                .map(Glyph.class::cast).toList();
        var tie = Scene.leaves(tieScene.ink()).filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                .findFirst().orElseThrow();
        double firstRight = tieHeads.get(0).x() + 2 * Notehead.radius(tieHeads.get(0).code()) * tieHeads.get(0).scale();
        if (tie.x() < firstRight - .01 || tie.endX() > tieHeads.get(1).x() + .01)
            throw new AssertionError("Tie must clear the widened label");
        String parens = note.formatted("").replace("<type>16th</type>", "<type>quarter</type><dot/>")
                .replace("<notehead-text>", "<notehead parentheses='yes'>normal</notehead><notehead-text>");
        var enclosed = Layout.engrave(TestScores.parse("<measure>" + parens + "</measure>"), 60);
        var head = Scene.leaves(enclosed.ink()).filter(op -> op instanceof Glyph g && g.headLabel() != null)
                .map(Glyph.class::cast).findFirst().orElseThrow();
        var glyphs = Scene.leaves(enclosed.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        double right = head.x() + 2 * Notehead.radius(head.code()) * head.scale();
        if (glyphs.stream().noneMatch(g -> g.code() == HeadParentheses.OPEN && g.x() < head.x())
                || glyphs.stream().noneMatch(g -> g.code() == HeadParentheses.CLOSE && g.x() > right)
                || glyphs.stream().noneMatch(g -> g.code() == 0xe1e7 && g.x() > right))
            throw new AssertionError("Parentheses and dots clear a wide custom notehead");
        String longVoice = note.formatted("").replace("<type>16th</type>", "<voice>1</voice><type>quarter</type>");
        String shortVoice = note.formatted("").replace("unknown", "other").replace("<type>16th</type>",
                "<voice>2</voice><type>quarter</type>").replace("<stem>up", "<stem>down");
        var simultaneous = Layout.engrave(TestScores.parse("<measure>" + longVoice + "<backup><duration>1</duration></backup>"
                + shortVoice + "</measure>"), 70);
        var pair = Scene.leaves(simultaneous.ink()).filter(op -> op instanceof Glyph g && g.headLabel() != null)
                .map(Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(Glyph::x)).toList();
        if (pair.get(0).x() + 2 * Notehead.radius(pair.get(0).code()) * pair.get(0).scale() >= pair.get(1).x())
            throw new AssertionError("Simultaneous wide labels must clear each other");
        String third = note.formatted("").replace("<note>", "<note><chord/>").replace("<step>G</step>", "<step>E</step>")
                .replace("unknown", "longer name");
        var stacked = Layout.engrave(TestScores.parse("<measure>" + note.formatted("") + third + "</measure>"), 70);
        if (Scene.leaves(stacked.ink()).filter(op -> op instanceof Glyph g && g.headLabel() != null
                && g.verticalScale() < 1).count() != 2)
            throw new AssertionError("Aligned thirds with wide labels need the normal optical clearance");

    }

    private static void outlineWeight() {
        double filled = Notehead.outlineWeight(0xe0a4);
        double open = Notehead.outlineWeight(0xe0a3);
        if (!(0 < open && open < filled && filled < .05))
            throw new AssertionError("Open heads need a lighter outline than filled heads");
        var ink = new java.util.ArrayList<Scene.Ink>();
        var column = new java.util.ArrayList<Integer>();
        for (int y : List.of(3, 4))
            ink.add(Notehead.stack(ink, column, new Glyph(0xe0a4, 2, y, 1.08)));
        for (var item : ink)
            if (((Glyph) item).verticalScale() * (1 + filled) >= 1)
                throw new AssertionError("Stacked thirds need clearance including the outline");
        ink.add(new Glyph(0xe0a3, 5, 3, 1));
        ink.add(new Glyph(0xe262, 7, 3, 1));
        String svg = Svg.render(new Scene(10, 8, ink, List.of()), new byte[0]);
        if (svg.split("stroke='currentColor'", -1).length != 4)
            throw new AssertionError("Only the three heads should have outlines");
    }

    private static void namedHeads() throws Exception {
        String[] blocks = {"Do Re Mi Fa So La Ti Si", "Ab A A# Bb B B# Cb C C# Db D D# Eb E E# Fb F F# Gb G G# H H#",
                "Di Ri Ra Me Fi Se Li Le Te"};
        int[] starts = {0xe150, 0xe168, 0xeee0};
        String note = "<note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type>%s<notehead-text><display-text>%s</display-text>%s</notehead-text></note>";
        for (int block = 0; block < blocks.length; block++) {
            String[] labels = blocks[block].split(" ");
            for (int i = 0; i < labels.length; i++) {
                var score = TestScores.parse("<measure>" + note.formatted("", labels[i], "") + "</measure>");
                var head = score.staves().get(0).get(0).events().get(0).style().head();
                for (int j = 0; j < 3; j++) {
                    int code = head.glyph(1 << j);
                    if (code != starts[block] + j * labels.length + i || Notehead.radius(code) <= 0
                            || Notehead.backing(code) != 0xe1ad + j)
                        throw new AssertionError("Named head " + labels[i] + " duration " + (1 << j));
                }
            }
        }
        var naturals = TestScores.parse("<measure>" + note.formatted("", "C", "<accidental-text>natural</accidental-text>")
                + note.formatted("", "B\u266e", "") + "</measure>");
        if (!naturals.staves().get(0).get(0).events().stream().map(e -> e.style().head()).toList()
                .equals(List.of(Notehead.NAME_C, Notehead.NAME_B)))
            throw new AssertionError("Explicit natural named heads");
        var control = TestScores.parse("<measure>" + note.formatted("", "B", "<accidental-text>flat</accidental-text>")
                + note.formatted("<notehead>none</notehead>", "C", "") + note.formatted("<notehead>do</notehead>", "Re", "")
                + note.formatted("", "unknown", "") + "</measure>");
        var heads = control.staves().get(0).get(0).events().stream().map(e -> e.style().head()).toList();
        if (!heads.equals(List.of(Notehead.NAME_B_FLAT, Notehead.NONE, Notehead.DO, Notehead.NORMAL)))
            throw new AssertionError("Named and shaped heads " + heads);
        var scene = Layout.engrave(control, 90);
        var svg = Svg.render(scene, new byte[0]);
        if (svg.split("aria-hidden='true'").length != 2 || svg.split("data-head-radius=").length != 4)
            throw new AssertionError("The backing must not duplicate a note");
        var unknown = scene.ink().stream().filter(e -> e instanceof Glyph g && g.headLabel() != null)
                .map(Glyph.class::cast).findFirst().orElseThrow();
        if (!unknown.headLabel().content().value().equals("unknown") || !svg.contains(">unknown</tspan>"))
            throw new AssertionError("Arbitrary MusicXML notehead label was lost");
        String custom = note.formatted("", "XYZ", "<accidental-text color='#008000'>double-sharp</accidental-text>");
        var customScore = TestScores.parse("<measure>" + custom + "</measure>");
        var customLabel = customScore.staves().get(0).get(0).events().get(0).style().headLabel();
        if (!customLabel.content().value().equals("XYZ\u266f\u266f")
                || customLabel.content().runs().get(1).style().argb() != 0xff008000)
            throw new AssertionError("Custom label mixed text and accidental style");
        var unisons = Layout.engrave(TestScores.parse("<measure>" + note.formatted("", "XYZ", "")
                + note.formatted("", "123", "").replace("<note>", "<note><chord/>") + "</measure>"), 90);
        if (Math.abs(unisons.anchors().get(0).headX() - unisons.anchors().get(1).headX()) < 1)
            throw new AssertionError("Distinct custom labels on a shared pitch overlap");
        var polyphonic = Layout.engrave(TestScores.parse("<measure>"
                + note.formatted("", "XYZ", "").replace("<type>quarter</type>", "<voice>1</voice><type>quarter</type><stem>up</stem>")
                + "<backup><duration>1</duration></backup>"
                + note.formatted("", "123", "").replace("<type>quarter</type>", "<voice>2</voice><type>quarter</type><stem>down</stem>")
                + "</measure>"), 90);
        if (Math.abs(polyphonic.anchors().get(0).headX() - polyphonic.anchors().get(1).headX()) < 1)
            throw new AssertionError("Distinct custom labels across voices overlap");
        String unison = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>";
        var distinctHeads = Layout.engrave(TestScores.parse("<measure>" + unison + "</note>"
                + unison.replace("<note>", "<note><chord/>") + "<notehead>x</notehead></note></measure>"), 90);
        if (Math.abs(distinctHeads.anchors().get(0).headX() - distinctHeads.anchors().get(1).headX()) < 1)
            throw new AssertionError("Different shapes at the same chromatic pitch must print separately");
        var distinctColors = Layout.engrave(TestScores.parse("<measure>" + unison + "</note>"
                + unison.replace("<note>", "<note color='#FF0000'><chord/>") + "</note></measure>"), 90);
        if (Math.abs(distinctColors.anchors().get(0).headX() - distinctColors.anchors().get(1).headX()) < 1)
            throw new AssertionError("Different authored notehead colors must print separately");



        String lower = note.formatted("", "B", "");
        String upper = lower.replace("<note>", "<note><chord/>").replace(">B<", ">D<").replace(">4<", ">5<");
        var thirds = Layout.engrave(TestScores.parse("<measure>" + lower + upper + "</measure>"), 90);
        if (thirds.ink().stream().filter(e -> e instanceof Glyph g && Notehead.backing(g.code()) != 0
                && g.verticalScale() < .9).count() != 2) throw new AssertionError("Named chord clearance");

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>70</pitch><tpc>12</tpc>"
                + "<headScheme>%s</headScheme></Note></Chord>";
        var nativeScore = TestScores.nativeScore("<museScore><Score><Staff><Measure><voice>"
                + chord.formatted("name-pitch") + chord.formatted("name-pitch-german") + chord.formatted("solfege-fixed")
                + chord.formatted("solfege-movable") + "</voice></Measure><Measure><voice>"
                + "<KeySig><accidental>1</accidental></KeySig>" + chord.formatted("solfege-movable")
                + "</voice></Measure></Staff></Score></museScore>");
        var nativeHeads = nativeScore.staves().get(0).stream().flatMap(bar -> bar.events().stream())
                .map(e -> e.style().head()).toList();
        if (!nativeHeads.equals(List.of(Notehead.NAME_B_FLAT, Notehead.NAME_B, Notehead.NAME_SI,
                Notehead.NAME_TE, Notehead.NAME_ME))) throw new AssertionError("Native spelling " + nativeHeads);
    }

    private static void headTypes() throws Exception {
        String bar = """
                <measure><attributes><time><beats>4</beats><beat-type>2</beat-type></time></attributes>
                <note><pitch><step>C</step><octave>5</octave></pitch><duration>8</duration>
                  <type>breve</type><notehead>diamond</notehead></note></measure>
                <measure><note><rest/><duration>8</duration><type>breve</type></note></measure>
                <measure><note><pitch><step>G</step><octave>4</octave></pitch><duration>8</duration></note></measure>
                <measure>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>2</duration><type>half</type>
                  <notehead filled="yes">normal</notehead></note>
                <note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notehead filled="no">normal</notehead></note>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notehead filled="no">triangle</notehead></note></measure>
                """;
        var score = TestScores.parse(bar);
        var scene = Layout.engrave(score, 130);
        var glyphs = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.rest() || Notehead.radius(g.code()) > 0).map(Glyph::code).toList();
        if (!glyphs.equals(List.of(0xe0d7, 0xe4e2, 0xe0a0, 0xe0a4, 0xe0a3, 0xe0bc)))
            throw new AssertionError("Double-whole or fill override " + glyphs);
        if (Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem()).count() != 3
                || !score.staves().get(0).get(3).events().get(1).onset().equals(new Score.Time(2, 1)))
            throw new AssertionError("Visual overrides changed stems or onset");
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch>"
                + "<headType>%s</headType></Note></Chord>";
        var mscx = TestScores.nativeScore("<museScore><Score><Staff><Measure><voice>" + note.formatted("breve")
                + note.formatted("whole") + note.formatted("half") + note.formatted("quarter")
                + "</voice></Measure><Measure><voice><Chord><durationType>breve</durationType><dots>1</dots>"
                + "<Note><pitch>67</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>");
        var painted = Layout.engrave(mscx, 130);
        var printed = Scene.leaves(painted.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> Notehead.radius(g.code()) > 0).map(Glyph::code).toList();
        if (!printed.equals(List.of(0xe0a0, 0xe0a2, 0xe0a3, 0xe0a4, 0xe0a0))
                || !mscx.staves().get(0).get(1).events().get(0).duration().equals(new Score.Time(12, 1))
                || Scene.leaves(painted.ink()).filter(op -> op instanceof Scene.Line l && l.stem()).count() != 4)
            throw new AssertionError("Native head types " + printed);
    }

    private static void smuflHeads() throws Exception {
        String[] names = {"noteheadXBlack", "noteheadPlusBlack", "noteheadCircleX",
                "noteheadSquareBlack", "noteheadTriangleUpBlack", "noteheadTriangleDownBlack",
                "noteheadTriangleLeftBlack", "noteheadTriangleRightBlack", "noteheadTriangleUpRightBlack",
                "noteheadTriangleRoundDownBlack", "noteheadDiamondBlack", "noteheadDiamondBlackOld",
                "noteheadCircledBlack", "noteheadLargeArrowUpBlack", "noteheadLargeArrowDownBlack",
                "noteheadSlashedBlack1", "noteheadSlashedBlack2", "noteheadSlashHorizontalEnds",
                "noteheadRoundWhiteWithDot", "noteheadHeavyX", "noteheadCircleSlash", "noteheadRoundBlack",
                "noteheadRoundBlackLarge", "noteheadMoonBlack",
                "noteheadXOrnateEllipse", "noteheadDoubleWholeWithX", "noteheadWholeWithX", "noteheadHalfWithX",
                "noteheadVoidWithX", "noteheadDiamondHalfWide", "noteheadDiamondBlackWide", "noteheadDiamondWhiteWide",
                "noteheadCircledBlackLarge", "noteheadCircledHalfLarge", "noteheadCircledWholeLarge",
                "noteheadCircledDoubleWholeLarge", "noteheadCircledXLarge", "noteheadSlashVerticalEnds",
                "noteheadSlashDiamondWhite", "noteheadSlashVerticalEndsSmall", "noteheadSlashVerticalEndsMuted",
                "noteheadSlashHorizontalEndsMuted", "noteheadSlashWhiteMuted", "noteheadRoundWhiteWithDotLarge",
                "noteheadRoundBlackSlashedLarge", "noteheadRoundWhiteSlashedLarge", "noteheadRoundBlackSlashed",
                "noteheadRoundWhiteSlashed", "noteheadSquareBlackLarge", "noteheadSquareBlackWhite",
                "noteheadRoundBlackDoubleSlashed", "noteheadRoundWhiteDoubleSlashed"};
        int[] codes = {0xe0a9, 0xe0af, 0xe0b3, 0xe0b9, 0xe0be, 0xe0c7, 0xe0c0,
                0xe0c2, 0xe0c9, 0xe0cd, 0xe0db, 0xe0e2, 0xe0e4, 0xe0f0, 0xe0f4,
                0xe0cf, 0xe0d0, 0xe101, 0xe115, 0xe0f8, 0xe0f7, 0xe113, 0xe110, 0xe0cb,
                0xe0ab, 0xe0b4, 0xe0b5, 0xe0b6, 0xe0b7, 0xe0da, 0xe0dc, 0xe0de,
                0xe0e8, 0xe0e9, 0xe0ea, 0xe0eb, 0xe0ec, 0xe100, 0xe104, 0xe105, 0xe107,
                0xe108, 0xe109, 0xe112, 0xe116, 0xe117, 0xe118, 0xe119, 0xe11a, 0xe11b, 0xe11c, 0xe11d};
        var note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><notehead smufl='%s'>other</notehead></note>";
        for (int i = 0; i < names.length; i++) {
            var score = TestScores.parse("<measure>" + note.formatted(names[i]) + "</measure>");
            var glyphs = Scene.leaves(Layout.engrave(score, 90).ink()).filter(op -> op instanceof Glyph g
                    && Notehead.radius(g.code()) > 0).map(op -> ((Glyph) op).code()).toList();
            if (!glyphs.equals(List.of(codes[i]))) throw new AssertionError(names[i] + " " + glyphs);
            var event = score.staves().get(0).get(0).events().get(0);
            if (event.value() != 4 || !event.duration().equals(new Score.Time(1, 1)))
                throw new AssertionError("An exact head glyph changed rhythm");
        }
        var silentHead = TestScores.parse("<measure>" + note.formatted("noteheadNull") + "</measure>");
        if (Scene.leaves(Layout.engrave(silentHead, 90).ink()).anyMatch(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0))
            throw new AssertionError("The explicit null head must omit notehead ink");
        if (Notehead.ROUND_SLASH.inkRadius(4) < 1.8 || Notehead.verticalReach(0xe118, -1) < 1.8)
            throw new AssertionError("Tall slash contour must extend beyond its round head");
    }

    private static void contourClearance() throws Exception {
        for (String shape : List.of("noteheadRoundBlackSlashed", "noteheadRoundWhiteSlashed",
                "noteheadRoundBlackSlashedLarge", "noteheadRoundWhiteSlashedLarge",
                "noteheadSlashVerticalEnds", "noteheadSlashVerticalEndsMuted", "noteheadSlashHorizontalEndsMuted",
                "noteheadSlashWhiteMuted", "noteheadSquareBlackWhite")) {
            for (String side : List.of("above", "below")) {
                int sign = side.equals("above") ? -1 : 1;
                String stem = sign < 0 ? "down" : "up";
                String outer = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<type>quarter</type><stem>" + stem + "</stem>";
                String middle = "<note><pitch><step>C</step><octave>" + (sign < 0 ? "5" : "4") + "</octave></pitch>"
                        + "<duration>1</duration><type>quarter</type><stem>" + stem
                        + "</stem><notehead smufl='" + shape + "'>other</notehead>";
                var slurred = Layout.engrave(TestScores.parse("<measure>" + outer + "<notations><slur type='start' placement='"
                        + side + "'/></notations></note>" + middle + "</note>" + outer
                        + "<notations><slur type='stop'/></notations></note></measure>"), 90);
                var curve = Scene.leaves(slurred.ink()).filter(Scene.Curve.class::isInstance)
                        .map(Scene.Curve.class::cast).findFirst().orElseThrow();
                var head = Scene.leaves(slurred.ink()).filter(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0)
                        .map(Glyph.class::cast).toList().get(1);
                var contour = HeadContour.glyph(head.code());
                double center = head.x() + Notehead.radius(head.code()) * head.scale();
                double radius = Notehead.protrusionRadius(head.code()) * head.scale();
                double step = 2 * radius / HeadContour.BANDS;
                for (int band = 0; band < HeadContour.BANDS; band++) {
                    double x = center - radius + (band + .5) * step;
                    if (x < curve.x() || x > curve.endX()) continue;
                    if (sign * (curve.yAtX(x) - head.y()) < contour.reach(sign, band) * head.verticalScale() + .1)
                        throw new AssertionError("Slur intersects extended head band " + shape + " " + side);
                }
                for (String name : List.of("accent", "staccato", "tenuto")) {
                    var marked = Layout.engrave(TestScores.parse("<measure>" + middle + "<notations><articulations><"
                            + name + " placement='" + side + "'/></articulations></notations></note></measure>"), 90);
                    var glyphs = Scene.leaves(marked.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
                    head = glyphs.stream().filter(g -> Notehead.radius(g.code()) > 0).findFirst().orElseThrow();
                    var mark = glyphs.stream().filter(g -> Articulations.symbol(g.code()) != null).findFirst().orElseThrow();
                    var symbol = Articulations.symbol(mark.code());
                    center = head.x() + Notehead.radius(head.code()) * head.scale();
                    radius = Notehead.protrusionRadius(head.code()) * head.scale();
                    double from = (mark.x() - center) / radius, to = (mark.x() + symbol.width() * mark.scale() - center) / radius;
                    double depth = contour.reach(sign, from, to) * head.verticalScale();
                    double inward = (sign < 0 ? symbol.descent() : symbol.ascent()) * mark.scale();
                    if (sign * (mark.y() - head.y()) - inward < depth + .05)
                        throw new AssertionError("Mark intersects extended head " + shape + " " + side + " " + name);
                }
            }
        }
    }

    private static void protrudingTieHeads() throws Exception {
        for (String shape : List.of("noteheadCircledBlackLarge", "noteheadCircledHalfLarge")) {
            for (String side : List.of("above", "below")) {
                String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<type>quarter</type><notehead smufl='" + shape + "'>other</notehead>";
                var scene = Layout.engrave(TestScores.parse("<measure>" + note + "<notations><tied type='start' placement='"
                        + side + "'/></notations></note>" + note + "<notations><tied type='stop'/></notations></note></measure>"), 90);
                var tie = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                        .findFirst().orElseThrow();
                var heads = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0)
                        .map(Glyph.class::cast).toList();
                Glyph first = heads.get(0), second = heads.get(1);
                double left = first.x() + (Notehead.radius(first.code()) + Notehead.tieRadius(first.code())) * first.scale();
                double right = second.x() + (Notehead.radius(second.code()) - Notehead.tieRadius(second.code())) * second.scale();
                if (tie.x() < left + .05 || tie.endX() > right - .05)
                    throw new AssertionError("Tie tip intersects circled-head overhang " + shape + " " + side);
            }
        }
    }

    private static void specialHeadStemAnchors() throws Exception {
        String[] names = {"noteheadTriangleUpRightWhite", "noteheadTriangleRoundDownBlack",
                "noteheadSlashHorizontalEndsMuted", "noteheadSlashWhiteMuted", "noteheadSquareBlackWhite"};
        double[] up = {-.43, -.312, -.93, -.93, -.93};
        double[] down = {-.5, -.312, .93, .93, .93};
        for (int i = 0; i < names.length; i++) {
            for (String direction : List.of("up", "down")) {
                var score = TestScores.parse("<measure><note><pitch><step>A</step><octave>4</octave></pitch>"
                        + "<duration>1</duration><type>quarter</type><stem>" + direction + "</stem><notehead smufl='"
                        + names[i] + "'>other</notehead></note></measure>");
                var scene = Layout.engrave(score, 90);
                var shaft = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                        .map(Scene.Line.class::cast).findFirst().orElseThrow();
                double expected = direction.equals("up") ? up[i] : down[i];
                if (Math.abs(shaft.y() - scene.anchors().get(0).y() - expected) > 1e-9)
                    throw new AssertionError("Stem attachment " + names[i] + " " + direction);
            }
        }
    }

    private static void exceptionalVoiceSeparation() throws Exception {
        for (String shape : List.of("noteheadRoundBlackSlashed", "noteheadRoundWhiteSlashedLarge",
                "noteheadSquareBlackWhite", "noteheadCircledBlackLarge")) {
            for (String pitch : List.of("E", "F", "G", "A")) {
                String first = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<voice>1</voice><type>quarter</type><stem>up</stem><notehead smufl='" + shape + "'>other</notehead></note>";
                String second = "<note><pitch><step>" + pitch + "</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<voice>2</voice><type>quarter</type><stem>down</stem></note>";
                var scene = Layout.engrave(TestScores.parse("<measure>" + first + "<backup><duration>1</duration></backup>"
                        + second + "</measure>"), 90);
                var heads = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0)
                        .map(Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(g ->
                                g.x() + Notehead.radius(g.code()) * g.scale())).toList();
                var fixed = heads.get(0);
                var moving = heads.get(1);
                double separation = moving.x() + Notehead.radius(moving.code()) * moving.scale()
                        - fixed.x() - Notehead.radius(fixed.code()) * fixed.scale();
                double depth = HeadContour.separation(moving.code(), moving.scale(), fixed.code(), fixed.scale(),
                        moving.y() - fixed.y());
                if (separation + 1e-8 < depth)
                    throw new AssertionError("Exceptional head overlap in simultaneous voices " + shape + " " + pitch);
            }
        }
    }

    private static void exceptionalChordSides() throws Exception {
        for (String shape : List.of("noteheadRoundBlackSlashed", "noteheadRoundWhiteSlashedLarge",
                "noteheadCircledHalfLarge", "noteheadSquareBlackWhite")) {
            for (String direction : List.of("up", "down")) {
                String first = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<type>quarter</type><stem>" + direction + "</stem><notehead smufl='" + shape + "'>other</notehead></note>";
                String second = "<note><chord/><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<type>quarter</type><stem>" + direction + "</stem></note>";
                var scene = Layout.engrave(TestScores.parse("<measure>" + first + second + "</measure>"), 90);
                var heads = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0)
                        .map(Glyph.class::cast).toList();
                var shaft = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                        .map(Scene.Line.class::cast).findFirst().orElseThrow();
                double a = heads.get(0).x() + Notehead.radius(heads.get(0).code()) * heads.get(0).scale();
                double b = heads.get(1).x() + Notehead.radius(heads.get(1).code()) * heads.get(1).scale();
                if ((a - shaft.x()) * (b - shaft.x()) >= 0)
                    throw new AssertionError("Exceptional heads should share opposite sides of a shaft " + shape);
            }
        }
        var authored = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType><StemDirection>up</StemDirection>
                <Note><pitch>67</pitch><head>noteheadRoundBlackSlashed</head><mirror>left</mirror></Note>
                <Note><pitch>67</pitch><mirror>left</mirror></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var fixed = Layout.engrave(authored, 90);
        var shaft = Scene.leaves(fixed.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).findFirst().orElseThrow();
        if (Scene.leaves(fixed.ink()).filter(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0)
                .map(Glyph.class::cast).anyMatch(g -> g.x() + Notehead.radius(g.code()) * g.scale() >= shaft.x()))
            throw new AssertionError("Authored head side should prevail");
    }

    private static void explicitSmuflVariants() throws Exception {
        String[] heads = {"<notehead smufl='noteheadDiamondHalf'>normal</notehead>",
                "<notehead smufl='noteheadBlack'>diamond</notehead>",
                "<notehead smufl='noteheadClusterQuarter3rd'>cluster</notehead>",
                "<notehead smufl='noteheadRectangularClusterWhiteMiddle'>rectangle</notehead>",
                "<notehead smufl='noteheadClusterDoubleWholeTop'>cluster</notehead>",
                "<notehead>cluster</notehead>", "<notehead>rectangle</notehead>",
                "<notehead smufl='unknown'>diamond</notehead>"};
        int[] expected = {0xe0d9, 0xe0a4, 0xe12b, 0xe146, 0xe12c, 0xe12b, 0xe143, 0xe0db};
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type>%s</note>";
        for (int i = 0; i < heads.length; i++) {
            var score = TestScores.parse("<measure>" + note.formatted(heads[i]) + "</measure>");
            var event = score.staves().get(0).get(0).events().get(0);
            if (event.value() != 4 || !event.duration().equals(new Score.Time(1, 1)))
                throw new AssertionError("A glyph variant must not change rhythmic value");
            var glyphs = Scene.leaves(Layout.engrave(score, 90).ink()).filter(op -> op instanceof Glyph g
                    && Notehead.radius(g.code()) > 0).map(op -> ((Glyph) op).code()).toList();
            if (!glyphs.equals(List.of(expected[i]))) throw new AssertionError(heads[i] + " " + glyphs);
        }
    }

    private static void shapeSchemes() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch>%s</Note></Chord>";
        var inherited = TestScores.nativeScore("<museScore><Score><Part><Staff id='1'><StaffType group='pitched'>"
                + "<noteheadScheme>shape-7-funk</noteheadScheme></StaffType></Staff></Part><Staff id='1'><Measure><voice>"
                + chord.formatted("") + chord.formatted("<head>diamond</head><headScheme>auto</headScheme>")
                + chord.formatted("<head>diamond</head><headScheme>normal</headScheme>")
                + chord.formatted("<headScheme>name-pitch</headScheme>") + "</voice></Measure></Staff></Score></museScore>");
        var heads = inherited.staves().get(0).get(0).events().stream().map(e -> e.style().head()).toList();
        if (!heads.equals(List.of(Notehead.MOON_LEFT, Notehead.MOON_LEFT, Notehead.DIAMOND, Notehead.NAME_C)))
            throw new AssertionError("Staff scheme and overrides " + heads);

        String[] names = {"shape-4", "shape-7-aikin", "shape-7-funk", "shape-7-walker"};
        int[][] expected = {
                {0xe1b5, 0xe1b1, 0xe1b3, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1b9},
                {0xe1bb, 0xe1bd, 0xe1b9, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1bf},
                {0xe1c7, 0xe1c5, 0xe1b9, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1cb},
                {0xe1c1, 0xe1c3, 0xe1b9, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1c9}
        };
        // G major with a lowered third. Written degree still controls the shape.
        int[] pitches = {67, 69, 70, 72, 74, 76, 78}, tpc = {15, 17, 12, 14, 16, 18, 20};
        for (int i = 0; i < names.length; i++) {
            var xml = new StringBuilder("<museScore><Score><Staff><Measure><voice><KeySig><accidental>1</accidental></KeySig>");
            for (int j = 0; j < pitches.length; j++) {
                xml.append("<Chord><durationType>eighth</durationType><Note><pitch>").append(pitches[j])
                        .append("</pitch><tpc>").append(tpc[j]).append("</tpc><headScheme>").append(names[i])
                        .append("</headScheme></Note></Chord>");
            }
            var score = TestScores.nativeScore(xml.append("</voice></Measure></Staff></Score></museScore>").toString());
            var events = score.staves().get(0).get(0).events();
            for (int j = 0; j < pitches.length; j++) {
                var head = events.get(j).style().head();
                if (head.glyph(4) != expected[i][j] || head.glyph(2) != expected[i][j] - 1
                        || Notehead.radius(head.glyph(2)) <= 0 || Notehead.radius(head.glyph(4)) <= 0)
                    throw new AssertionError(names[i] + " degree " + (j + 1));
            }
        }
    }

    private static void doubleStems() throws Exception {
        String note = "<note><pitch><step>%s</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>%s</type><stem color='#204080'>double</stem>%s</note>";
        var scene = Layout.engrave(TestScores.parse("<measure>" + note.formatted("G", "quarter", "") + "</measure>"
                + "<measure>" + note.formatted("G", "eighth", "") + "</measure>"), 90);
        var stems = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).toList();
        long up = stems.stream().filter(l -> l.endY() < l.y()).count();
        long down = stems.stream().filter(l -> l.endY() > l.y()).count();
        if (stems.size() != 4 || up != 2 || down != 2 || scene.anchors().size() != 2
                || stems.stream().anyMatch(l -> l.argb() != 0xff204080))
            throw new AssertionError("Both colored shafts must share one written attack");
        var flags = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.flag())
                .map(Glyph.class::cast).map(Glyph::code).toList();
        if (!flags.containsAll(List.of(0xe240, 0xe241)) || flags.size() != 2)
            throw new AssertionError("Both eighth-note stems require a flag");
        String one = note.formatted("G", "eighth", "<beam>begin</beam>");
        String two = note.formatted("A", "eighth", "<beam>end</beam>");
        var beamed = Layout.engrave(TestScores.parse("<measure>" + one + two + "</measure>"), 90);
        if (beamed.anchors().size() != 2
                || beamed.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem()).count() != 4
                || beamed.ink().stream().filter(Scene.Beam.class::isInstance).count() != 1
                || beamed.ink().stream().filter(op -> op instanceof Glyph g && g.flag()).count() != 2)
            throw new AssertionError("Double-stem attack retains its written primary beam");
        var chord = Layout.engrave(TestScores.parse("<measure>" + note.formatted("G", "quarter", "").replace(">double<", ">up<")
                + note.formatted("E", "quarter", "").replace("<note>", "<note><chord/>")
                + note.formatted("C", "quarter", "").replace("<note>", "<note><chord/>").replace(">double<", ">up<")
                + "</measure>"), 90);
        stems = chord.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem()).map(Scene.Line.class::cast).toList();
        double high = chord.anchors().stream().mapToDouble(Scene.Anchor::y).min().orElseThrow();
        double low = chord.anchors().stream().mapToDouble(Scene.Anchor::y).max().orElseThrow();
        if (stems.size() != 2 || stems.stream().noneMatch(l -> l.endY() < l.y() && Math.abs(l.y() - low) < .3)
                || stems.stream().noneMatch(l -> l.endY() > l.y() && Math.abs(l.y() - high) < .3))
            throw new AssertionError("Double stems attach at opposite extremes of a chord");
    }

    private static void absoluteStemTips() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>%s</type><stem %s>%s</stem>%s</note>";
        var score = TestScores.parse("<measure>" + note.formatted("quarter", "default-y='-70' relative-y='5'", "down", "")
                + note.formatted("eighth", "default-y='10' relative-y='-5'", "up", "") + "</measure>");
        var scene = Layout.engrave(score, 90);
        var stems = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).toList();
        var top = scene.anchors().get(0).top();
        if (Math.abs(stems.get(0).endY() - top - 6.5) > 1e-6
                || Math.abs(stems.get(1).endY() - top + .5) > 1e-6)
            throw new AssertionError("Authored free stem ends " + stems);
        var flag = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.flag()).map(Glyph.class::cast)
                .findFirst().orElseThrow();
        if (Math.abs(flag.y() - stems.get(1).endY()) > 1e-6)
            throw new AssertionError("The flag must follow the authored stem end");

        String begin = note.formatted("16th", "default-y='15'", "up", "<beam>begin</beam>");
        String middle = note.formatted("16th", "", "up", "<beam>continue</beam>");
        String end = note.formatted("16th", "default-y='5'", "up", "<beam>end</beam>");
        scene = Layout.engrave(TestScores.parse("<measure>" + begin + middle + end + "</measure>"), 90);
        stems = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).toList();
        top = scene.anchors().get(0).top();
        if (Math.abs(stems.get(0).endY() - top + 1.5) > 1e-6
                || Math.abs(stems.get(2).endY() - top + .5) > 1e-6)
            throw new AssertionError("Beam follows authored stem tips " + stems);
        var beam = Scene.leaves(scene.ink()).filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast)
                .findFirst().orElseThrow();
        for (var stem : stems)
            if (Math.abs(beam.yAt(stem.x()) + beam.thickness() / 2 - stem.endY()) > 1e-6)
                throw new AssertionError("Authored beam junction is disconnected");

        String root = note.formatted("quarter", "", "up", "");
        String inner = note.formatted("quarter", "default-y='10'", "up", "").replace("<note>", "<note><chord/>")
                .replace("<step>G</step>", "<step>E</step>");
        String bass = root.replace("<note>", "<note><chord/>").replace("<step>G</step>", "<step>C</step>");
        scene = Layout.engrave(TestScores.parse("<measure>" + root + inner + bass + "</measure>"), 90);
        top = scene.anchors().get(0).top();
        var chordStem = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).findFirst().orElseThrow();
        if (Math.abs(chordStem.endY() - top + 1) > 1e-6)
            throw new AssertionError("Authored chord-member stem tip must apply to its shared shaft");

        String cross = """
                <measure><attributes><divisions>2</divisions><staves>2</staves>
                  <clef number="1"><sign>G</sign><line>2</line></clef>
                  <clef number="2"><sign>F</sign><line>4</line></clef></attributes>
                  <note><pitch><step>C</step><octave>3</octave></pitch><duration>1</duration><voice>1</voice>
                    <type>eighth</type><stem default-y="40">up</stem><staff>2</staff><beam>begin</beam></note>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice>
                    <type>eighth</type><stem default-y="-125">down</stem><staff>1</staff><beam>end</beam></note>
                </measure>
                """;
        scene = Layout.engrave(TestScores.parse(cross), 100);
        stems = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).toList();
        double upper = scene.anchors().stream().filter(a -> a.staff() == 0).findFirst().orElseThrow().top();
        double lower = scene.anchors().stream().filter(a -> a.staff() == 1).findFirst().orElseThrow().top();
        if (Math.abs(stems.get(0).endY() - lower + 4) > 1e-6
                || Math.abs(stems.get(1).endY() - upper - 12.5) > 1e-6)
            throw new AssertionError("Cross-staff beam must resolve each authored tip in its own staff coordinate system");
    }

    private static void relativePositions() throws Exception {
        String note = """
                <measure><attributes><divisions>4</divisions></attributes>
                <note %s><pitch><step>G</step><octave>4</octave></pitch><duration>7</duration>
                <type>quarter</type><dot/><dot %s/><stem %s>down</stem></note>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>16th</type></note>
                </measure>
                """;
        var plain = TestScores.parse(note.formatted("", "", ""));
        var placed = TestScores.parse(note.formatted("relative-x='12' relative-y='3'",
                "relative-x='4' relative-y='6'", "relative-y='-10'"));
        var event = placed.staves().get(0).get(0).events().get(0);
        var placement = event.style().placement();
        if (!placement.chord().equals(new Score.Offset(1.2, -.3))
                || !placement.head().equals(Score.Offset.ZERO)
                || placement.stemExtension() != 1
                || !placement.dot(0).equals(Score.Offset.ZERO)
                || !placement.dot(1).equals(new Score.Offset(.4, -.6)))
            throw new AssertionError("Relative note positions " + placement);
        var a = Layout.engrave(plain, 90);
        var b = Layout.engrave(placed, 90);
        // Authored positions never alter the onset time or the head's written staff step.
        if (!event.onset().equals(Score.Time.ZERO)
                || !event.duration().equals(new Score.Time(7, 4))
                || event.step() != 32)
            throw new AssertionError("Relative position altered timing or pitch");
        var rest = TestScores.parse("<measure><note relative-x='12' relative-y='3'><rest measure='yes'/>"
                + "<duration>4</duration><type>whole</type></note></measure>");
        var restPlacement = rest.staves().get(0).get(0).events().get(0).style().placement();
        if (!restPlacement.chord().equals(Score.Offset.ZERO)
                || !restPlacement.head().equals(new Score.Offset(1.2, -.3)))
            throw new AssertionError("Measure rest offset");
        var chord = TestScores.parse("<measure><note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note><note relative-x='12' relative-y='3'>"
                + "<chord/><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>"
                + "</note></measure>");
        var member = chord.staves().get(0).get(0).events().get(1).style().placement();
        if (!member.chord().equals(Score.Offset.ZERO) || !member.head().equals(new Score.Offset(1.2, -.3)))
            throw new AssertionError("Chord-member offset");
        var first = a.anchors().get(0);
        var shifted = b.anchors().get(0);
        if (Math.abs(shifted.y() - shifted.top() - (first.y() - first.top()) + .3) > 1e-6)
            throw new AssertionError("Relative pitch-plane displacement");
        var aStem = Scene.leaves(a.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).findFirst().orElseThrow();
        var bStem = Scene.leaves(b.ink()).filter(op -> op instanceof Scene.Line l && l.stem())
                .map(Scene.Line.class::cast).findFirst().orElseThrow();
        // The authored stem end lengthens the free down-stem.
        if (Math.abs(Math.abs(bStem.endY() - bStem.y()) - Math.abs(aStem.endY() - aStem.y()) - 1) > .2)
            throw new AssertionError("Relative stem extension");
        var dots = Scene.leaves(b.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xe1e7)
                .map(Glyph.class::cast).toList();
        if (dots.size() != 2 || Math.abs(dots.get(1).y() - dots.get(0).y() + .6) > 1e-6)
            throw new AssertionError("Second dot relative displacement " + dots);
    }

    private static void longValues() throws Exception {
        String pitch = "<pitch><step>B</step><octave>4</octave></pitch>";
        for (String type : List.of("long", "maxima")) {
            boolean maxima = type.equals("maxima");
            int length = maxima ? 32 : 16;
            String bar = "<measure><attributes><time><beats>" + length / 4 + "</beats><beat-type>1</beat-type>"
                    + "</time></attributes><note>%s<duration>" + length + "</duration><type>" + type + "</type></note></measure>";
            var score = TestScores.parse(bar.formatted(pitch) + bar.formatted("<rest/>")
                    + bar.formatted(pitch).replace("<type>" + type + "</type>", ""));
            int head = maxima ? 0xe933 : 0xe0a0;
            var ink = Layout.engrave(score, 110).ink();
            var glyphs = Scene.leaves(ink).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.rest() || Notehead.radius(g.code()) > 0).map(Glyph::code).toList();
            if (!glyphs.equals(List.of(head, maxima ? 0xe4e0 : 0xe4e1, head))
                    || Scene.leaves(ink).filter(e -> e instanceof Scene.Line l && l.stem()).count() != 2)
                throw new AssertionError(type + " note and rest " + glyphs);
        }
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                  <Chord><durationType>long</durationType><dots>1</dots><Note><pitch>71</pitch></Note></Chord>
                  <Rest><durationType>long</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """);
        var notes = nativeScore.staves().get(0).get(0).events();
        if (!notes.get(1).onset().equals(new Score.Time(24, 1)) || !notes.get(1).duration().equals(new Score.Time(16, 1)))
            throw new AssertionError("Native dotted longa timing");
    }
}

package org.scoreengraver;

import org.scoreengraver.Score.Mark;
import org.scoreengraver.StyledText.NativeScale.Scope;

/** Native named text styles share their source font, frame and size scope across text roles. */
final class UserTextStyleTest {
    static void run() throws Exception {
        for (int id = 1; id <= 12; id++)
            check(id, "StaffText", Mark.WORDS, Scope.STAFF);
        check(1, "SystemText", Mark.SYSTEM_TEXT, Scope.SCORE);
        check(1, "Expression", Mark.EXPRESSION, Scope.STAFF);
        check(1, "PlayTechAnnotation", Mark.PLAY_TECHNIQUE, Scope.STAFF);
    }

    private static void check(int id, String tag, Mark mark, Scope dependent) throws Exception {
        for (int flag : new int[] {0, 1}) {
            String xml = """
                    <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                    <user%1$dFontSize>16</user%1$dFontSize>
                    <user%1$dFontStyle>1</user%1$dFontStyle>
                    <user%1$dColor r="255" g="0" b="0" a="255"/>
                    <user%1$dFontSpatiumDependent>%2$d</user%1$dFontSpatiumDependent>
                    <user%1$dFrameType>1</user%1$dFrameType>
                    <user%1$dFramePadding>0.4</user%1$dFramePadding>
                    <user%1$dFrameWidth>0.2</user%1$dFrameWidth>
                    </Style><Staff><Measure><voice>
                    <%3$s><style>user_%1$d</style><text>abc</text></%3$s>
                    <Chord><durationType>whole</durationType><Note><pitch>72</pitch></Note></Chord>
                    </voice></Measure></Staff></Score></museScore>
                    """.formatted(id, flag, tag);
            var score = TestScores.nativeScore(xml);
            var direction = score.staves().get(0).get(0).directions().get(0);
            var style = direction.style();
            var scope = flag == 0 ? Scope.PHYSICAL : dependent;
            if (direction.mark() != mark || !style.bold() || style.italic() || style.argb() != 0xffff0000
                    || Math.abs(style.size() - 3.2) > 1e-9 || direction.content().nativeScale().scope() != scope
                    || !style.enclosure().equals(new Enclosure(Enclosure.Shape.RECTANGLE, .4, .2, 0).withNativeGeometry()))
                throw new AssertionError("Named native text style " + tag + " #" + id + ": " + direction);
            var resolved = NativeTextSizing.atStaff(direction, .7, 1.25);
            double factor = direction.content().nativeScale().ratio(.7, 1.25);
            if (Math.abs(resolved.style().size() - 3.2 * factor) > 1e-9)
                throw new AssertionError("Named native text style size scope");
        }
    }
}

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
        namedAliases();
        legacyAliases();
    }

    private static void legacyAliases() throws Exception {
        String[][] controls = {
                {"Title", "title"}, {"Subtitle", "subTitle"}, {"Lyricist", "lyricist"},
                {"Page Number", "pageNumber"}, {"Instrument Name (Long)", "longInstrument"},
                {"LH Guitar Fingering", "lhGuitarFingering"}, {"RH Guitar Fingering", "rhGuitarFingering"},
                {"String Number", "stringNumber"}, {"Text Line", "textLine"}, {"Measure Number", "measureNumber"},
                {"User 1", "default"}, {"USER_1", "default"}, {"SubTitle", "default"}
        };
        for (var control : controls) {
            var score = TestScores.nativeScore("""
                    <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                    <%1$sFontSize>16</%1$sFontSize><%1$sColor r="255" g="0" b="0" a="255"/>
                    </Style><Staff><Measure><voice><StaffText><style>%2$s</style><text>X</text></StaffText>
                    <Chord><durationType>whole</durationType><Note><pitch>72</pitch></Note></Chord>
                    </voice></Measure></Staff></Score></museScore>
                    """.formatted(control[1], control[0]));
            var d = score.staves().get(0).get(0).directions().get(0);
            if (d.style().argb() != 0xffff0000 || Math.abs(d.style().size() - 3.2) > 1e-9)
                throw new AssertionError("Native accepted legacy style alias " + control[0]);
        }
    }

    private static void namedAliases() throws Exception {
        String[][] aliases = {
            {"staff", "staffText"},
            {"system", "systemText"},
            {"default", "default"},
            {"title", "title"},
            {"subtitle", "subTitle"},
            {"composer", "composer"},
            {"poet", "lyricist"},
            {"translator", "translator"},
            {"copyright", "copyright"},
            {"header", "header"},
            {"footer", "footer"},
            {"page_number", "pageNumber"},
            {"instrument_long", "longInstrument"},
            {"instrument_short", "shortInstrument"},
            {"instrument_excerpt", "partInstrument"},
            {"lyrics_odd", "lyricsOdd"},
            {"lyrics_even", "lyricsEven"},
            {"fingering", "fingering"},
            {"guitar_fingering_lh", "lhGuitarFingering"},
            {"guitar_fingering_rh", "rhGuitarFingering"},
            {"hammer_on_pull_off", "hammerOnPullOffTapping"},
            {"string_number", "stringNumber"},
            {"harp_pedal_text_diagram", "harpPedalTextDiagram"},
            {"harp_pedal_diagram", "harpPedalDiagram"},
            {"expression", "expression"},
            {"tempo", "tempo"},
            {"metronome", "metronome"},
            {"measure_number", "measureNumber"},
            {"measure_number_alternate", "measureNumberAlternate"},
            {"mmrest_range", "mmRestRange"},
            {"rehearsal_mark", "rehearsalMark"},
            {"instrument_change", "instrumentChange"},
            {"repeat_left", "repeatLeft"},
            {"repeat_right", "repeatRight"},
            {"repeat_play_count", "repeatPlayCount"},
            {"textline", "textLine"},
            {"system_textline", "systemTextLine"},
            {"noteline", "noteLine"},
            {"hairpin", "hairpin"},
            {"ottava", "ottava"},
            {"pedal", "pedal"},
            {"volta", "volta"},
            {"let_ring", "letRing"},
            {"palm_mute", "palmMute"},
            {"whammy_bar", "whammyBar"},
            {"glissando", "glissando"},
            {"bend", "bend"},
            {"sticking", "sticking"},
            {"frame", "frame"},
            {"tuplet", "tuplet"},
            {"articulation", "articulation"},
            {"dynamics", "expression"},
            {"tab_fret_number", "tabFretNumber"},
            {"string_tunings", "staffText"}
        };
        for (int dependent : new int[] {0, 1}) {
            for (var alias : aliases) {
                String prefix = alias[1];
                var score = TestScores.nativeScore("""
                        <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                        <%1$sFontSize>16</%1$sFontSize><%1$sFontStyle>1</%1$sFontStyle>
                        <%1$sColor r="255" g="0" b="0" a="255"/>
                        <%1$sFontSpatiumDependent>%2$d</%1$sFontSpatiumDependent>
                        <%1$sFrameType>1</%1$sFrameType><%1$sFramePadding>0.4</%1$sFramePadding>
                        </Style><Staff><Measure><voice>
                        <StaffText><style>%3$s</style><text>X</text></StaffText>
                        <Chord><durationType>whole</durationType><Note><pitch>72</pitch></Note></Chord>
                        </voice></Measure></Staff></Score></museScore>
                        """.formatted(prefix, dependent, alias[0]));
                var direction = score.staves().get(0).get(0).directions().get(0);
                var expected = dependent == 0 && !alias[0].equals("default") ? Scope.PHYSICAL : Scope.STAFF;
                if (direction.mark() != Mark.WORDS || !direction.style().bold()
                        || direction.style().argb() != 0xffff0000 || Math.abs(direction.style().size() - 3.2) > 1e-9
                        || direction.content().nativeScale().scope() != expected
                        || direction.style().enclosure().shape() != Enclosure.Shape.RECTANGLE)
                    throw new AssertionError("Native explicit annotation style " + alias[0] + ": " + direction);
            }
        }
        var source = TestScores.nativeScore("""
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Staff><Measure><voice>
                <StaffText><style>title</style><text>X</text></StaffText>
                <StaffText><style>unrecognized_custom_style</style><text>X</text></StaffText>
                <StaffText><style>string_number</style><text>3</text></StaffText>
                <Chord><durationType>whole</durationType><Note><pitch>72</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """).staves().get(0).get(0).directions();
        if (Math.abs(source.get(0).style().size() - 4.4) > 1e-9 || source.get(0).content().nativeScale().scope() != Scope.PHYSICAL
                || source.get(1).style().size() != 2 || source.get(1).content().nativeScale().scope() != Scope.STAFF
                || source.get(2).style().enclosure().shape() != Enclosure.Shape.CIRCLE)
            throw new AssertionError("Native default explicit annotation style");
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

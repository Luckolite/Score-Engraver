package org.scoreengraver;

import org.scoreengraver.Score.TextStyle;
import org.scoreengraver.StyledText.NativeScale.Scope;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Native serialized text styles, whose typography can be selected independently of annotation type. */
record NativeAnnotationStyle(String prefix, int points, int flags, boolean fixed, Enclosure frame, boolean defaultStyle) {
    private static NativeAnnotationStyle standard(String prefix) { return style(prefix, 10, 0, false); }
    private static NativeAnnotationStyle style(String prefix, int points, int flags, boolean fixed) {
        return new NativeAnnotationStyle(prefix, points, flags, fixed, Enclosure.NONE, false);
    }
    private static NativeAnnotationStyle frame(String prefix, int points, int flags, boolean fixed, Enclosure frame) {
        return new NativeAnnotationStyle(prefix, points, flags, fixed, frame.withNativeGeometry(), false);
    }

    static NativeAnnotationStyle named(Element item) {
        String name = text(item, "style");
        if (name.isBlank()) return null;
        if (name.matches("user_(?:[1-9]|1[0-2])")) return standard("user" + name.substring(5));
        return switch (name) {
            case "staff", "Staff", "string_tunings" -> standard("staffText");
            case "system", "System" -> standard("systemText");
            case "title" -> style("title", 22, 0, true);
            case "subtitle" -> style("subTitle", 14, 0, true);
            case "composer" -> style("composer", 10, 0, true);
            case "poet" -> style("lyricist", 10, 0, true);
            case "translator" -> style("translator", 10, 0, true);
            case "copyright" -> style("copyright", 9, 0, true);
            case "header" -> style("header", 9, 0, true);
            case "footer" -> style("footer", 9, 0, true);
            case "page_number" -> style("pageNumber", 11, 1, true);
            case "instrument_long" -> standard("longInstrument");
            case "instrument_short" -> standard("shortInstrument");
            case "instrument_excerpt" -> style("partInstrument", 14, 0, true);
            case "lyrics_odd" -> standard("lyricsOdd");
            case "lyrics_even" -> standard("lyricsEven");
            case "fingering" -> style("fingering", 8, 0, false);
            case "guitar_fingering_lh" -> style("lhGuitarFingering", 8, 0, false);
            case "guitar_fingering_rh" -> style("rhGuitarFingering", 8, 2, false);
            case "hammer_on_pull_off" -> style("hammerOnPullOffTapping", 8, 0, false);
            case "string_number" -> frame("stringNumber", 8, 0, false, new Enclosure(Enclosure.Shape.CIRCLE, .2, .1, 0));
            case "harp_pedal_text_diagram" -> style("harpPedalTextDiagram", 8, 0, false);
            case "harp_pedal_diagram" -> standard("harpPedalDiagram");
            case "expression", "dynamics" -> style("expression", 10, 2, false);
            case "tempo" -> style("tempo", 12, 1, false);
            case "metronome" -> style("metronome", 12, 0, true);
            case "measure_number" -> style("measureNumber", 8, 2, true);
            case "measure_number_alternate" -> frame("measureNumberAlternate", 10, 3, true,
                    new Enclosure(Enclosure.Shape.RECTANGLE, .2, .1, 0));
            case "mmrest_range" -> style("mmRestRange", 8, 2, true);
            case "rehearsal_mark" -> frame("rehearsalMark", 14, 1, false, Enclosure.BOX);
            case "instrument_change" -> style("instrumentChange", 10, 1, false);
            case "repeat_left" -> standard("repeatLeft");
            case "repeat_right" -> standard("repeatRight");
            case "repeat_play_count" -> standard("repeatPlayCount");
            case "textline" -> standard("textLine");
            case "system_textline" -> standard("systemTextLine");
            case "noteline" -> standard("noteLine");
            case "hairpin" -> style("hairpin", 10, 2, false);
            case "ottava" -> standard("ottava");
            case "pedal" -> standard("pedal");
            case "volta" -> style("volta", 11, 1, false);
            case "let_ring" -> standard("letRing");
            case "palm_mute" -> standard("palmMute");
            case "whammy_bar" -> standard("whammyBar");
            case "glissando" -> style("glissando", 8, 2, false);
            case "bend" -> style("bend", 8, 0, false);
            case "sticking" -> standard("sticking");
            case "frame" -> style("frame", 10, 0, true);
            case "tuplet" -> style("tuplet", 9, 2, false);
            case "articulation" -> style("articulation", 8, 0, false);
            case "tab_fret_number" -> style("tabFretNumber", 9, 0, false);
            default -> new NativeAnnotationStyle("default", 10, 0, false, Enclosure.NONE, true);
        };
    }

    int musicPoints() {
        return switch (prefix) {
            case "tempo" -> 20;
            case "repeatLeft", "repeatRight" -> 18;
            default -> points;
        };
    }

    TextStyle appearance() {
        return new TextStyle((flags & 1) != 0, (flags & 2) != 0, TextMetrics.staffSize(Integer.toString(points), 2), frame);
    }

    Scope scope(Element styles, Scope dependent) {
        if (defaultStyle) return dependent;
        if (styles != null && has(styles, prefix + "FontSpatiumDependent"))
            return NativeTextSizing.scope(styles, prefix, dependent);
        return fixed ? Scope.PHYSICAL : dependent;
    }
}

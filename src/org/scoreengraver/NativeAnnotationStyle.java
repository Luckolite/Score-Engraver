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

    static String canonical(String name) {
        return switch (name) {
            case "Title" -> "title";
            case "Subtitle" -> "subtitle";
            case "Composer" -> "composer";
            case "Lyricist" -> "poet";
            case "Translator" -> "translator";
            case "Copyright" -> "copyright";
            case "Header" -> "header";
            case "Footer" -> "footer";
            case "Page Number" -> "page_number";
            case "Instrument Name (Long)" -> "instrument_long";
            case "Instrument Name (Short)" -> "instrument_short";
            case "Instrument Name (Part)" -> "instrument_excerpt";
            case "Staff" -> "staff";
            case "System" -> "system";
            case "Default" -> "default";
            case "Fingering" -> "fingering";
            case "String Number" -> "string_number";
            case "LH Guitar Fingering" -> "guitar_fingering_lh";
            case "RH Guitar Fingering" -> "guitar_fingering_rh";
            case "Tempo" -> "tempo";
            case "Rehearsal Mark" -> "rehearsal_mark";
            case "Expression" -> "expression";
            case "Dynamics" -> "dynamics";
            case "Text Line" -> "textline";
            case "Hairpin" -> "hairpin";
            case "Ottava" -> "ottava";
            case "Pedal" -> "pedal";
            case "Volta" -> "volta";
            case "Sticking" -> "sticking";
            case "Glissando" -> "glissando";
            case "Bend" -> "bend";
            case "Instrument Change" -> "instrument_change";
            case "Measure Number" -> "measure_number";
            default -> name;
        };
    }

    static NativeAnnotationStyle named(Element item) {
        String name = canonical(text(item, "style"));
        if (name.isBlank()) return null;
        if (name.matches("user_(?:[1-9]|1[0-2])")) return standard("user" + name.substring(5));
        return switch (name) {
            case "staff", "string_tunings" -> standard("staffText");
            case "system" -> standard("systemText");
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

    private enum OffsetSource { NONE, OFFSET, ABOVE, BOTH }

    /** Native fingering subclasses use text style placement relative to the left of their note. */
    record NotePosition(Scene.Align horizontal, String vertical, double y, OffsetSource source) {
        static NotePosition forStyle(String prefix) {
            Scene.Align horizontal = switch (prefix) {
                case "title", "subTitle", "copyright", "header", "footer", "pageNumber", "lyricsOdd", "lyricsEven",
                     "harpPedalDiagram", "metronome", "mmRestRange", "rehearsalMark", "sticking", "tuplet",
                     "articulation", "tabFretNumber" -> Scene.Align.CENTER;
                case "composer", "longInstrument", "shortInstrument", "repeatRight" -> Scene.Align.RIGHT;
                default -> Scene.Align.LEFT;
            };
            String vertical = switch (prefix) {
                case "default", "title", "subTitle", "translator", "header", "pageNumber", "partInstrument",
                     "metronome", "ottava", "glissando", "frame" -> "top";
                case "longInstrument", "shortInstrument", "harpPedalDiagram", "textLine", "systemTextLine", "noteLine",
                     "letRing", "palmMute", "whammyBar", "tuplet" -> "center";
                default -> prefix.startsWith("user") ? "top" : "baseline";
            };
            double y = switch (prefix) {
                case "subTitle" -> 10;
                case "lyricsOdd", "lyricsEven" -> 3;
                case "expression" -> 2.5;
                case "staffText" -> -1;
                case "systemText", "tempo", "rehearsalMark", "measureNumber", "repeatLeft", "repeatRight", "repeatPlayCount" -> -2;
                case "measureNumberAlternate" -> -4;
                case "mmRestRange" -> -3;
                default -> 0;
            };
            OffsetSource source = switch (prefix) {
                case "staffText", "systemText", "rehearsalMark", "measureNumber", "measureNumberAlternate",
                     "mmRestRange", "repeatPlayCount" -> OffsetSource.ABOVE;
                case "tempo" -> OffsetSource.BOTH;
                case "default", "title", "subTitle", "composer", "lyricist", "translator", "copyright",
                     "header", "footer", "pageNumber", "longInstrument", "shortInstrument", "partInstrument",
                     "harpPedalTextDiagram", "harpPedalDiagram", "expression", "metronome", "instrumentChange",
                     "noteLine", "glissando", "sticking", "frame", "tuplet", "articulation", "tabFretNumber" -> OffsetSource.OFFSET;
                default -> prefix.startsWith("user") ? OffsetSource.OFFSET : OffsetSource.NONE;
            };
            return new NotePosition(horizontal, vertical, y, source);
        }

        Element offset(Element styles, String prefix) {
            if (styles == null) return null;
            if (source == OffsetSource.ABOVE || source == OffsetSource.BOTH) {
                var above = children(styles, prefix + "PosAbove");
                if (!above.isEmpty()) return above.get(0);
            }
            if (source == OffsetSource.OFFSET || source == OffsetSource.BOTH)
                return children(styles, prefix + "Offset").stream().findFirst().orElse(null);
            return null;
        }
    }

    NotePosition notePosition() { return NotePosition.forStyle(prefix); }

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

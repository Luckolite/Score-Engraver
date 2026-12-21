package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.scoreengraver.InstrumentTrack.Interval;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Converts native chord and note properties into written pitch, style and placement. */
final class NativeNotes {
    private NativeNotes() {}

    record Pitch(int step, int alter, int tpc) {}
    private static final int[] NATURAL = {0, 2, 4, 5, 7, 9, 11};
    private static final int[] DEFAULT_TPC = {14, 21, 16, 11, 18, 13, 20, 15, 10, 17, 12, 19};

    static int defaultTpc(int midi) { return DEFAULT_TPC[Math.floorMod(midi, 12)]; }

    /** Native pitches are sounding MIDI. Written spelling uses the inverse instrument interval. */
    static Pitch pitch(Element note, Interval written, boolean concert) throws SAXException {
        int midi = number(note, "pitch", -1);
        if (midi < 0 || midi > 127) throw new SAXException("Invalid MIDI pitch");
        int tpc = number(note, "tpc", defaultTpc(midi));
        int inferred = tpc + written.fifths();
        int spelling = concert ? tpc : number(note, "tpc2", inferred);
        midi -= written.chromatic();
        return pitch(midi, spelling, spelling == inferred);
    }

    static Pitch pitch(int midi, int spelling, boolean strict) throws SAXException {
        int degree = Harmony.degree(spelling);
        int alter = Harmony.alteration(spelling);
        int c = midi - alter - NATURAL[degree];
        // A saved written spelling can survive moving an instrument change.
        // Keep that note on its written line, using MIDI only to choose the nearest octave.
        if (c % 12 != 0 && strict) throw new SAXException("Inconsistent tonal pitch class");
        return new Pitch(7 * (Math.floorDiv(c + 6, 12) - 1) + degree, alter, spelling);
    }

    static Offset offset(Element parent) {
        // Legacy MSCX stored the same staff-space displacement as pos.
        Element legacy = null;
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            if (child.getTagName().equals("offset")) return point(child, Offset.ZERO);
            if (child.getTagName().equals("pos")) legacy = child;
        }
        return legacy == null ? Offset.ZERO : point(legacy, Offset.ZERO);
    }

    static Offset offset(Element parent, String name, Offset fallback) {
        for (Element item : children(parent, name)) {
            try { return point(item, fallback); }
            catch (IllegalArgumentException ignored) { }
        }
        return fallback;
    }

    private static Offset point(Element item, Offset fallback) {
        double x = item.hasAttribute("x") ? Double.parseDouble(item.getAttribute("x")) : fallback.x();
        double y = item.hasAttribute("y") ? Double.parseDouble(item.getAttribute("y")) : fallback.y();
        return x == 0 && y == 0 ? Offset.ZERO : new Offset(x, y);
    }

    static Placement placement(Element chord, Placement defaults) {
        Offset group = offset(chord), stem = Offset.ZERO, roll = Offset.ZERO;
        double extension = 0;
        for (var node = chord.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            switch (child.getTagName()) {
                case "Stem" -> {
                    stem = offset(child);
                    extension = decimal(child, "userLen", 0);
                }
                case "Arpeggio" -> roll = offset(child);
            }
        }
        if (group == Offset.ZERO && stem == Offset.ZERO && roll == Offset.ZERO && extension == 0)
            return defaults;
        return new Placement(group, Offset.ZERO, stem, roll, List.of(), HeadSide.AUTO, DotSide.AUTO, extension)
                .withStemWidth(defaults.stemWidth()).withDotStyle(defaults.dotStyle())
                .withAccidentalSpacing(defaults.accidentalSpacing());
    }

    static Placement notePlacement(Element note, Placement placement, int dotCount) {
        Offset position = offset(note);
        List<Offset> dots = dotCount == 0 ? List.of()
                : children(note, "NoteDot").stream().limit(dotCount).map(NativeNotes::offset).collect(JavaCompat.immutableList());
        HeadSide side = switch (text(note, "mirror")) {
            case "left" -> HeadSide.LEFT;
            case "right" -> HeadSide.RIGHT;
            default -> HeadSide.AUTO;
        };
        DotSide dotSide = dotCount == 0 ? DotSide.AUTO : switch (text(note, "dotPosition")) {
            case "up" -> DotSide.ABOVE;
            case "down" -> DotSide.BELOW;
            default -> DotSide.AUTO;
        };
        return placement.note(position, dots, side, dotSide);
    }

    static BeamMode beamMode(Element chord) {
        return switch (text(chord, "BeamMode")) {
            case "begin" -> BeamMode.START;
            case "mid" -> BeamMode.JOIN;
            case "no" -> BeamMode.SINGLE;
            case "begin16" -> BeamMode.BREAK_SECONDARY;
            case "begin32" -> BeamMode.BREAK_TERTIARY;
            default -> BeamMode.AUTO;
        };
    }

    static Style style(Element chord, Element note, boolean first, DrumMap.Hit hit, Notehead scheme,
                               HeadType headType, HeadType writtenType, Placement placement, int dotCount, Tremolo tremolo,
                               List<Endpoint> endpoints, LyricFonts.Native lyricFonts, double cueScale,
                               HeadParentheses group, BeamShape beamShape, boolean afterGrace) throws SAXException {
        placement = notePlacement(note, placement, dotCount);
        Integer line = number(note, "fixed", 0) == 1 ? number(note, "fixedLine", 0) : null;
        placement = placement.withRhythm(number(chord, "noStem", 0) == 1, line);
        BeamMode mode = beamMode(chord);
        Roll roll = null;
        for (Element arpeggio : children(chord, "Arpeggio")) {
            if (visible(arpeggio)) {
                // Native spans count voice tracks inclusively, four tracks per staff.
                int tracks = Math.max(1, number(arpeggio, "span", 1));
                RollStyle shape = switch (text(arpeggio, "subtype")) {
                    case "1" -> RollStyle.UP;
                    case "2" -> RollStyle.DOWN;
                    case "3" -> RollStyle.BRACKET;
                    case "4" -> RollStyle.STRAIGHT_UP;
                    case "5" -> RollStyle.STRAIGHT_DOWN;
                    default -> RollStyle.NORMAL;
                };
                roll = new Roll(-1, 1, 1 + (tracks - 1) / 4, shape,
                        decimal(arpeggio, "userLen1", 0), decimal(arpeggio, "userLen2", 0),
                        NoteColors.nativeColor(arpeggio, NoteColors.BLACK), LabelPlacement.AUTO);
            }
        }
        int string = number(note, "string", -1), fret = number(note, "fret", -1);
        String name = headName(note);
        Notehead head = hit != null && (name.isEmpty() || name.equals("auto") || name.equals("custom")) ? hit.head() : Notehead.parse(name);
        // A named or shape scheme supersedes the base head. Explicit
        // headScheme=normal restores the per-note head for this event.
        if (hit == null && scheme != Notehead.NORMAL) head = scheme;
        boolean slash = has(chord, "acciaccatura") && children(chord, "StemSlash").stream().allMatch(NativeNotes::visible);
        return new Style(mode, slash, endpoints,
                string >= 0 && fret >= 0 ? new Fret(string + 1, fret) : null,
                first && visible(chord) && visible(note) ? Lyric.nativeScore(chord, lyricFonts) : List.of(),
                roll, null, head, hit != null, placement, tremolo, Bend.nativeNote(note),
                NoteSize.nativeSize(chord, note, cueScale), HeadParentheses.nativeNote(note, group), beamShape,
                NoteColors.nativeScore(chord, note), headType, writtenType, null, afterGrace);
    }

    // Native files can specify both properties. The later one determines
    // whether a pitched note is crossed or a fret is displayed as X.
    private static String headName(Element note) {
        for (var node = note.getLastChild(); node != null; node = node.getPreviousSibling()) {
            if (node instanceof Element item) {
                if (item.getTagName().equals("head")) return item.getTextContent().strip();
                if (item.getTagName().equals("dead")) return item.getTextContent().strip().equals("1") ? "cross" : "normal";
            }
        }
        return "";
    }

    static boolean visible(Element item) {
        return !"0".equals(text(item, "visible"));
    }

    static List<String> marks(Element chord, boolean tablature, MarkAppearance.NativeArticulation style,
                              TabStyle.Visibility visibility) {
        List<String> result = new ArrayList<>();
        for (Element item : children(chord, null)) {
            if (item.getTagName().equals("Note")) {
                if (visible(item) && has(item, "Symbol"))
                    for (Element symbol : children(item, "Symbol")) {
                        if (!visible(symbol) || NativeSymbol.literalAttached(symbol)) continue;
                        String side = text(symbol, "placement");
                        if (side.isBlank()) side = text(symbol, "direction");
                        String mark = Articulations.explicit(text(symbol, "name"), side);
                        if (mark != null) result.add(MarkAppearance.nativeMark(mark, symbol));
                    }
                continue;
            }
            if (item.getTagName().equals("ChordLine") && visible(item)) {
                String mark = ChordLine.nativeMark(item);
                if (mark != null) result.add(MarkAppearance.nativeMark(mark, item));
                continue;
            }
            if (!item.getTagName().equals("Articulation") && !item.getTagName().equals("Ornament")) continue;
            if (!visible(item) || !visibility.shows(item)) continue;
            String mark = Articulations.nativeMark(text(item, "subtype"));
            // Native TAB uses the direction to orient the glyph, while its
            // articulation row stays above the staff unless placed explicitly.
            String side = tablature ? text(item, "placement") : text(item, "direction");
            if (mark != null) result.add(MarkAppearance.nativeArticulation(Articulations.placed(mark, side), item, style));
        }
        return result;
    }
}

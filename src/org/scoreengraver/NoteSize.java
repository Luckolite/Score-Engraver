package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Scale relative to staff size. A small native note can sit inside a small chord. */
public record NoteSize(double chord, double head) {
    static final NoteSize NORMAL = new NoteSize(1, 1);
    static final double DEFAULT_CUE = .7;
    static final double GRACE_SCALE = .68;

    public NoteSize {
        if (!valid(chord) || !valid(head)) throw new IllegalArgumentException("Invalid note size");
    }

    private static boolean valid(double scale) {
        return scale > 0 && scale <= 4;
    }

    static NoteSize nativeSize(Element chord, Element note, double cue) {
        boolean small = number(chord, "small", 0) != 0;
        boolean inner = note != null && number(note, "small", 0) != 0;
        if (!small && !inner) return NORMAL;
        double scale = small ? cue : 1;
        return new NoteSize(scale, inner ? scale * cue : scale);
    }

    record Appearance(NoteSize cue, NoteSize large, double graceCue, Score.Placement placement,
                      BeamShape beam) {
        static Appearance read(Element root) {
            NoteSize cue = new NoteSize(DEFAULT_CUE, DEFAULT_CUE), large = NORMAL;
            double graceCue = 0;
            for (Element defaults : children(root, "defaults"))
                for (Element appearance : children(defaults, "appearance"))
                    for (Element item : children(appearance, "note-size")) {
                        double scale;
                        try {
                            scale = Double.parseDouble(item.getTextContent().strip()) / 100;
                        } catch (NumberFormatException ignored) {
                            continue;
                        }
                        if (!valid(scale)) continue;
                        switch (item.getAttribute("type")) {
                            case "cue" -> cue = new NoteSize(scale, scale);
                            case "large" -> large = new NoteSize(scale, scale);
                            case "grace-cue" -> graceCue = scale;
                        }
                    }
            return new Appearance(cue, large, graceCue > 0 ? graceCue : cue.chord() * DEFAULT_CUE,
                    Score.Placement.DEFAULT.withStemWidth(StemWidths.musicXml(root)), BeamShape.musicXmlDefaults(root));
        }

        double accidentalMagnification(String size) {
            return switch (size) {
                case "cue", "grace-cue" -> cue.chord;
                case "large" -> large.chord;
                default -> 1;
            };
        }

        NoteSize size(Element note) {
            // Grace notes already have their own reduction at layout time.
            if (has(note, "grace")) return NORMAL;
            if (has(note, "cue") && !has(note, "rest")) return cue;
            for (Element type : children(note, "type")) {
                return switch (type.getAttribute("size")) {
                    case "cue" -> cue;
                    case "large" -> large;
                    default -> NORMAL;
                };
            }
            return NORMAL;
        }
    }
}

package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** MusicXML relative positions in staff spaces. Absolute note positions are
 * left to the shared rhythmic grid and pitch mapping. */
final class NoteOffsets {
    private NoteOffsets() {}

    static Placement musicXml(Element note, DotSide side, Placement defaults) {
        Offset noteShift = relative(note), stem = Offset.ZERO;
        boolean individual = false;
        double extension = 0;
        Double stemTip = null;
        int dotIndex = 0;
        List<Offset> positions = null;
        for (var node = note.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element item)) continue;
            switch (item.getTagName()) {
                case "chord", "rest" -> individual = true;
                case "dot" -> {
                    Offset shift = relative(item);
                    if (shift != Offset.ZERO) {
                        if (positions == null) positions = new ArrayList<>();
                        while (positions.size() < dotIndex) positions.add(Offset.ZERO);
                        positions.add(shift);
                    }
                    dotIndex++;
                }
                case "stem" -> {
                    Offset shift = relative(item);
                    Double tip = tenths(item, "default-y");
                    String direction = item.getTextContent().strip();
                    if (direction.equals("up") || direction.equals("down")) {
                        if (tip == null) extension = direction.equals("up") ? -shift.y() : shift.y();
                        else stemTip = -tip + shift.y();
                        if (shift.x() != 0) stem = new Offset(shift.x(), 0);
                    }
                }
            }
        }
        Offset chord = individual ? Offset.ZERO : noteShift;
        Offset head = individual ? noteShift : Offset.ZERO;
        List<Offset> dots = positions == null ? List.of() : positions;
        if (chord == Offset.ZERO && stem == Offset.ZERO && extension == 0)
            return defaults.note(head, dots, HeadSide.AUTO, side).withStemTip(stemTip);
        return new Placement(chord, head, stem, Offset.ZERO, dots, HeadSide.AUTO, side, extension)
                .withStemWidth(defaults.stemWidth()).withDotStyle(defaults.dotStyle())
                .withAccidentalSpacing(defaults.accidentalSpacing()).withStemTip(stemTip);
    }

    static Offset relative(Element item) {
        Double x = tenths(item, "relative-x"), y = tenths(item, "relative-y");
        double dx = x == null ? 0 : x, dy = y == null ? 0 : -y;
        return dx == 0 && dy == 0 ? Offset.ZERO : new Offset(dx, dy);
    }

}

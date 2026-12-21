package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.InstrumentDirection.Symbol;

/** Literal native symbols attach to the staff or a particular note, independently of playback. */
final class NativeSymbol {
    private NativeSymbol() {}

    static void read(Element item, Time time, List<Direction> directions) {
        String name = Xml.text(item, "name");
        if (find(name) == null) return;
        var offset = NativeNotes.offset(item);
        var position = new LabelPlacement(null, 0.0, offset.x(), offset.y(), null,
                LabelPlacement.Vertical.BASELINE, false, false);
        var style = MarkAppearance.symbolStyle(item, Mark.FREE_SYMBOL, 1, true);
        directions.add(new Direction(time, Mark.FREE_SYMBOL, name, false, style).positioned(position));
    }

    static boolean literalAttached(Element item) {
        var root = item.getOwnerDocument().getDocumentElement();
        String version = root.getAttribute("version");
        return (version.startsWith("2.") || version.startsWith("3.") || version.startsWith("4."))
                && !Xml.text(root, "programVersion").isEmpty() && !legacyParenthesis(item)
                && find(Xml.text(item, "name")) != null;
    }

    static boolean legacyParenthesis(Element item) {
        String version = item.getOwnerDocument().getDocumentElement().getAttribute("version");
        String name = Xml.text(item, "name");
        return (version.startsWith("2.") || version.startsWith("3."))
                && (name.equals("noteheadParenthesisLeft") || name.equals("noteheadParenthesisRight"));
    }

    static double noteLeft(Bar bar, Event note, Anchor anchor) {
        double reach;
        if (bar.tab() && note.step() != null)
            reach = new TabNumber(0, 0, 0, false, bar.tabStyle(), false, note.headScale()).halfWidth();
        else if (note.step() == null) reach = Chord.restOrigin(note) * note.chordScale();
        else reach = note.printedHeadRadius() * note.headScale();
        return anchor.headX() - reach;
    }

    static Direction atNote(Direction d, Anchor a, double top) {
        var position = d.placement();
        return d.positioned(new LabelPlacement(null, a.y() - top, position.x(), position.y(), null,
                LabelPlacement.Vertical.BASELINE, false, false));
    }

    static SymbolMark place(Expressions.Located item, double staffTop) {
        var d = item.direction();
        var symbol = find(d.value());
        if (symbol == null) return null;
        var position = d.placement();
        double x = item.x() + position.x(), y = staffTop + (position.staffY() == null ? 0 : position.staffY()) + position.y();
        var glyph = new Glyph(symbol.code(), x, y, 1, d.style().argb());
        return new SymbolMark(glyph, x + symbol.left(), x + symbol.left() + symbol.width(),
                y + symbol.descent() - symbol.height(), y + symbol.descent());
    }

    private static Symbol bounds(int code, double left, double right, double top, double bottom) {
        return new Symbol(code, right - left, top - bottom, -bottom, left);
    }

    private static Symbol find(String name) {
        // The usual performance signs share their registry. Free signs additionally include
        // common notation glyphs, with actual outline bounds around the SMuFL baseline.
        return switch (name) {
            case "noteheadBlack" -> bounds(0xe0a4, 0, 1.18, .5, -.5);
            case "noteheadHalf" -> bounds(0xe0a3, 0, 1.18, .5, -.5);
            case "noteheadWhole" -> bounds(0xe0a2, 0, 1.688, .5, -.5);
            case "noteheadDoubleWhole" -> bounds(0xe0a0, 0, 2.396, .62, -.62);
            case "noteheadParenthesisLeft" -> bounds(0xe0f5, 0, .436, .724, -.724);
            case "noteheadParenthesisRight" -> bounds(0xe0f6, -.144, .292, .724, -.724);
            case "gClef" -> bounds(0xe050, 0, 2.684, 4.392, -2.632);
            case "fClef" -> bounds(0xe062, -.02, 2.736, 1.048, -2.54);
            case "cClef" -> bounds(0xe05c, 0, 2.796, 2.024, -2.024);
            case "restWhole" -> bounds(0xe4e3, 0, 1.128, .036, -.54);
            case "restHalf" -> bounds(0xe4e4, 0, 1.128, .568, -.008);
            case "restQuarter" -> bounds(0xe4e5, .004, 1.08, 1.492, -1.5);
            case "rest8th" -> bounds(0xe4e6, 0, .988, .696, -1.004);
            case "rest16th" -> bounds(0xe4e7, 0, 1.28, .716, -2);
            case "accidentalSharp" -> bounds(0xe262, 0, .996, 1.4, -1.392);
            case "accidentalFlat" -> bounds(0xe260, 0, .904, 1.756, -.7);
            case "accidentalNatural" -> bounds(0xe261, 0, .672, 1.364, -1.34);
            case "articStaccatoAbove" -> bounds(0xe4a2, 0, .336, .336, 0);
            case "articAccentAbove" -> bounds(0xe4a0, 0, 1.356, .98, .004);
            case "articTenutoAbove" -> bounds(0xe4a4, -.004, 1.352, .192, 0);
            case "articMarcatoAbove" -> bounds(0xe4ac, -.004, .94, 1.012, -.004);
            case "fermataAbove" -> bounds(0xe4c0, .012, 2.42, 1.316, -.012);
            case "segno" -> bounds(0xe047, .016, 2.2, 3.036, -.108);
            case "coda" -> bounds(0xe048, -.016, 3.82, 3.592, -.632);
            case "ornamentTrill" -> bounds(0xe566, 0, 2.084, 1.56, -.04);
            case "ornamentTurn" -> bounds(0xe567, 0, 1.84, .872, 0);
            case "ornamentMordent" -> bounds(0xe56d, .004, 2.916, 1.276, -.292);
            case "breathMarkComma" -> bounds(0xe4ce, .004, .608, 1.004, .008);
            case "caesura" -> bounds(0xe4d1, 0, 1.536, 2.128, -.004);
            case "analyticsEndStimme" -> bounds(0xe863, 0, 1.192, 3.004, 2);
            default -> other(name);
        };
    }

    private static Symbol other(String name) {
        var instrument = InstrumentDirection.find(name);
        if (instrument != null) return instrument;
        var mark = Articulations.nativeGlyph(name);
        return mark == null ? null : new Symbol(mark.code(), mark.width(), mark.ascent() + mark.descent(), mark.descent());
    }
}

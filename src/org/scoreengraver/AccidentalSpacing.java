package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;
import static org.scoreengraver.Score.*;

/** Distances between written accidental contours, noteheads and enclosures. */
public record AccidentalSpacing(boolean authored, double noteGap, double columnGap, double enclosureGap,
                                double ledgerGap, double barGap) {
    public AccidentalSpacing(boolean authored, double noteGap, double columnGap, double enclosureGap, double ledgerGap) {
        this(authored, noteGap, columnGap, enclosureGap, ledgerGap, .65);
    }

    static final AccidentalSpacing STANDARD = new AccidentalSpacing(false, .29, .18, .12, .49);
    private static final double NATIVE_NOTE = .25, NATIVE_COLUMN = .25, NATIVE_ENCLOSURE = .175;

    public AccidentalSpacing {
        if (!(noteGap >= 0 && columnGap >= 0 && enclosureGap >= 0 && ledgerGap >= 0 && barGap >= 0
                && Double.isFinite(noteGap + columnGap + enclosureGap + ledgerGap + barGap)))
            throw new IllegalArgumentException("Invalid accidental spacing");
    }

    static AccidentalSpacing nativeScore(Element styles, String version) {
        boolean authored = !version.isBlank();
        double note = NATIVE_NOTE, column = NATIVE_COLUMN, enclosure = NATIVE_ENCLOSURE, bar = .65;
        for (Element style : children(styles, "Style")) {
            authored |= has(style, "accidentalNoteDistance") || has(style, "accidentalDistance")
                    || has(style, "bracketedAccidentalPadding") || has(style, "barAccidentalDistance");
            note = distance(style, "accidentalNoteDistance", note);
            column = distance(style, "accidentalDistance", column);
            enclosure = distance(style, "bracketedAccidentalPadding", enclosure);
            bar = distance(style, "barAccidentalDistance", bar);
        }
        if (!authored) return STANDARD;
        double ledger = SystemLayout.StaffLines.nativeScore(styles, version.startsWith("2.")).extension();
        return new AccidentalSpacing(true, note, column, enclosure, ledger + .18, bar);
    }

    private static double distance(Element e, String tag, double fallback) {
        try {
            double v = decimal(e, tag, fallback);
            return Double.isFinite(v) && v >= 0 ? v : fallback;
        } catch (NumberFormatException ignored) { return fallback; }
    }

    static AccidentalSpacing of(Event note) { return note.style().placement().accidentalSpacing(); }
}

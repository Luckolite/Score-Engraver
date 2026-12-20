package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;

/** Keep the outer curl of an upward isolated flag off a neighboring ledger rule. */
final class FlagClearance {
    private FlagClearance() {}

    static void ledgerTails(List<Ink> ink, int first, List<Notation.Stem> stems) {
        for (var source : stems) {
            int shaftIndex = -1;
            int flagIndex = -1;
            for (int i = first; i < ink.size(); i++) {
                if (ink.get(i) instanceof Line line && line.stem() && Math.abs(line.x() - source.axis()) < .001
                        && Math.abs(line.y() - source.base()) < .001) shaftIndex = i;
                if (ink.get(i) instanceof Glyph glyph && glyph.flag() && (glyph.code() & 1) == 0
                        && Math.abs(glyph.x() - source.axis() + source.width() / 2) < .001) flagIndex = i;
            }
            if (shaftIndex < 0 || flagIndex < 0) continue;
            Line shaft = (Line) ink.get(shaftIndex);
            Glyph flag = (Glyph) ink.get(flagIndex);
            if (Math.abs(shaft.endY() - flag.y()) > .001) continue;
            double tail = flag.y() + flag.reach(1);
            double left = flag.x() + .77 * flag.scale();
            double right = VoiceClearance.flagRight(flag);
            double shift = 0;
            for (int i = first; i < ink.size(); i++) {
                if (!(ink.get(i) instanceof Line ledger) || ledger.role() != LineRole.LEDGER) continue;
                if (ledger.x() >= right || ledger.endX() <= left
                        || ledger.y() - ledger.thickness() / 2 >= tail
                        || ledger.y() + ledger.thickness() / 2 < tail - .55 * flag.verticalScale()) continue;
                shift = Math.min(shift, ledger.y() - ledger.thickness() / 2 - .06 - tail);
            }
            if (shift == 0) continue;
            ink.set(shaftIndex, new Line(shaft.x(), shaft.y(), shaft.endX(), shaft.endY() + shift,
                    shaft.thickness(), shaft.role(), shaft.stroke(), shaft.argb()));
            ink.set(flagIndex, flag.placed(flag.x(), flag.y() + shift, 1));
        }
    }
}

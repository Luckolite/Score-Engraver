package org.scoreengraver;

/** Silence on either side of a possible page turn, in written quarter notes. */
final class TurnWindows {
    static final TurnWindows NONE = new TurnWindows(new double[0]);
    private final double[] silence;

    private TurnWindows(double[] silence) { this.silence = silence; }

    double quarters(int boundary) { return silence.length == 0 ? 0 : silence[boundary]; }

    double reward(int boundary) {
        // Reward silence without charging for every turn. A per-turn fee
        // compresses pages even when no usable pause is available.
        return .15 * Math.min(1, quarters(boundary) / 2);
    }

    static TurnWindows measure(Score score) {
        int count = score.staves().get(0).size();
        double[] windows = new double[count + 1];
        for (int bar = 0; bar < count; bar++) {
            double first = Double.POSITIVE_INFINITY, last = 0, length = 0;
            for (var staff : score.staves()) {
                // A rest placeholder under a repeat sign does not free the player's hands.
                if (staff.get(bar).repeat() != null) {
                    first = last = length = 0;
                    break;
                }
                for (var event : staff.get(bar).events()) {
                    double onset = event.onset().quarters();
                    double end = onset + (event.grace() ? 0 : event.duration().quarters());
                    length = Math.max(length, end);
                    if (event.step() == null) continue;
                    // A held note still occupies the player, including a tie continuation.
                    first = Math.min(first, onset);
                    last = Math.max(last, end);
                }
            }
            // Use represented time only. A pickup need not fill the nominal meter.
            windows[bar] += Math.min(first, length);
            windows[bar + 1] = length - last;
        }
        return new TurnWindows(windows);
    }
}

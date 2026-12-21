package org.scoreengraver;

/** A written staff-line count and its per-line engraving overrides. */
public record StaffLineProfile(int lines, StaffRules rules) {
    public StaffLineProfile {
        if (lines < 0 || lines > 12 || rules == null) throw new IllegalArgumentException("Invalid staff line profile");
    }

    StaffLineProfile resolved(boolean tablature) {
        return lines > 0 ? this : new StaffLineProfile(tablature ? 6 : 5, rules);
    }
}

package org.scoreengraver;

import java.util.Objects;

/** Second display of an interchangeable time signature. The primary meter governs timing. */
public record AlternateMeter(Score.Meter meter, Relation relation) {
    public enum Relation { PARENTHESES, BRACKET, EQUALS, HYPHEN, SLASH, SPACE }

    public AlternateMeter {
        Objects.requireNonNull(meter);
        Objects.requireNonNull(relation);
        if (meter.hidden() || meter.alternate() != null)
            throw new IllegalArgumentException("Invalid secondary meter");
    }
}

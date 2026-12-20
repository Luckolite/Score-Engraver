package org.scoreengraver;

import java.math.BigDecimal;
import java.math.BigInteger;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.text;
import static org.scoreengraver.Score.Time;

/** MusicXML divisions are decimals. Keep exact fractions for time and use doubles only for drawing. */
final class Divisions {
    static final Divisions DEFAULT = new Divisions("1");

    private final long units;
    private final BigDecimal decimal;

    private Divisions(String raw) {
        if (integer(raw)) {
            units = Long.parseLong(raw);
            decimal = null;
            if (units <= 0) throw new IllegalArgumentException("Expected positive divisions");
        } else {
            units = 0;
            decimal = parse(raw);
            if (decimal.signum() <= 0) throw new IllegalArgumentException("Expected positive divisions");
        }
    }

    Divisions update(Element attributes) {
        String raw = text(attributes, "divisions", null);
        return raw == null ? this : new Divisions(raw);
    }

    double value() { return decimal == null ? units : decimal.doubleValue(); }

    Time duration(Element element, int sign) {
        String raw = text(element, "duration", null);
        if (raw == null) return Time.ZERO;
        Time span = quarters(raw);
        if (span.numerator() <= 0) throw new IllegalArgumentException("Expected positive duration");
        return sign < 0 ? new Time(-span.numerator(), span.denominator()) : span;
    }

    Time at(Element element, Time cursor) {
        String raw = text(element, "offset", null);
        return raw == null ? cursor : cursor.plus(quarters(raw));
    }

    private static boolean integer(String raw) {
        return raw.length() < 19 && raw.indexOf('.') < 0;
    }

    private static BigDecimal parse(String raw) {
        // Bound decimal work before computing powers of ten. XML decimals exclude exponents.
        if (raw.length() > 80 || raw.indexOf('e') >= 0 || raw.indexOf('E') >= 0)
            throw new IllegalArgumentException("Invalid MusicXML divisions value");
        return new BigDecimal(raw);
    }

    private Time quarters(String raw) {
        if (decimal == null && integer(raw)) return new Time(Long.parseLong(raw), units);
        BigDecimal value = parse(raw);
        BigDecimal base = decimal == null ? BigDecimal.valueOf(units) : decimal;
        int scale = Math.max(value.scale(), base.scale());
        BigInteger numerator = value.setScale(scale).unscaledValue();
        BigInteger denominator = base.setScale(scale).unscaledValue();
        return Time.reduced(numerator, denominator);
    }
}

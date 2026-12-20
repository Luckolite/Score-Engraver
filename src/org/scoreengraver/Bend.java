package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Successive string tensions in semitones. A nonzero first value is a pre-bend. */
public record Bend(List<Double> levels) {
    public Bend {
        levels = List.copyOf(levels);
        if (levels.isEmpty() || levels.stream().anyMatch(v -> !Double.isFinite(v) || v < 0)
                || levels.size() == 1 && levels.get(0) == 0)
            throw new IllegalArgumentException("Invalid bend levels");
    }

    static Bend musicXml(Element technical) {
        List<Double> values = new ArrayList<>();
        for (Element item : children(technical, "bend")) {
            if ("no".equals(item.getAttribute("print-object"))) continue;
            double signed = decimal(item, "bend-alter", 0);
            boolean release = has(item, "release"), preBend = has(item, "pre-bend");
            if (!Double.isFinite(signed) || signed == 0 || signed < 0 && !release && !preBend) continue;
            // MusicXML encodes pre-bends and releases as negative changes. Older
            // writers also use a positive magnitude with the explicit technique.
            double amount = Math.abs(signed);
            if (values.isEmpty()) values.add(release || preBend ? amount : 0);
            double previous = values.get(values.size() - 1);
            append(values, release ? Math.max(0, previous - amount) : amount);
        }
        return finish(values);
    }

    static Bend nativeNote(Element note) {
        for (Element item : children(note, "Bend")) {
            if ("0".equals(text(item, "visible"))) continue;
            List<Double> values = new ArrayList<>();
            for (Element point : children(item, "point")) {
                if (!point.hasAttribute("pitch")) continue;
                // Native pitch steps divide a whole tone into 100 units.
                double level = Double.parseDouble(point.getAttribute("pitch")) / 50;
                if (Double.isFinite(level) && level >= 0) append(values, level);
            }
            return finish(values);
        }
        return null;
    }

    private static void append(List<Double> values, double level) {
        if (values.isEmpty() || values.get(values.size() - 1) != level) values.add(level);
    }

    private static Bend finish(List<Double> values) {
        return values.isEmpty() || values.size() == 1 && values.get(0) == 0 ? null : new Bend(values);
    }

    static String label(double semitones, boolean compact) {
        if (semitones == 2) return compact ? "1" : "full";
        double quarters = semitones * 2;
        if (quarters != Math.rint(quarters)) return Double.toString(semitones / 2);
        int n = (int) quarters;
        String fraction = switch (n % 4) {
            case 1 -> "1/4";
            case 2 -> "1/2";
            case 3 -> "3/4";
            default -> "";
        };
        if (compact && n >= 4) return (n / 4) + switch (n % 4) {
            case 1 -> "¼";
            case 2 -> "½";
            case 3 -> "¾";
            default -> "";
        };
        return n < 4 ? fraction : (n / 4) + (fraction.isEmpty() ? "" : " " + fraction);
    }
}

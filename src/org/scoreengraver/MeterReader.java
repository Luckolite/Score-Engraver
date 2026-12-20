package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Keep the metrical fraction independent of its printed form. */
final class MeterReader {
    private MeterReader() {}

    static Meter musicXml(Element time, Meter prior) {
        MeterSeparator separator = switch (time.getAttribute("separator")) {
            case "horizontal" -> MeterSeparator.HORIZONTAL;
            case "diagonal" -> MeterSeparator.DIAGONAL;
            case "vertical" -> MeterSeparator.VERTICAL;
            case "adjacent" -> MeterSeparator.ADJACENT;
            default -> MeterSeparator.NONE;
        };
        var numerators = children(time, "beats");
        var denominators = children(time, "beat-type");
        if (numerators.size() > 1 && numerators.size() == denominators.size()) {
            var parts = new ArrayList<MeterPart>();
            int unit = 1;
            for (int i = 0; i < numerators.size(); i++) {
                int denominator = Integer.parseInt(denominators.get(i).getTextContent().strip());
                var part = new MeterPart(groups(numerators.get(i).getTextContent()), denominator);
                parts.add(part);
                unit = Math.multiplyExact(unit / gcd(unit, denominator), denominator);
            }
            var pulses = new ArrayList<Integer>();
            for (MeterPart part : parts)
                pulses.addAll(part.pulses(unit));
            return new Meter(pulses.stream().reduce(0, Math::addExact), unit, MeterSymbol.NUMERIC, pulses, parts, separator);
        }
        String numerator = text(time, "beats");
        int unit = number(time, "beat-type", prior.unit());
        if (numerator.isEmpty()) return prior;
        if (numerator.contains("+")) {
            List<Integer> groups = groups(numerator);
            int beats = groups.stream().reduce(0, Math::addExact);
            MeterSymbol form = symbol(beats, unit, time.getAttribute("symbol"));
            if (form == MeterSymbol.DOTTED_NOTE && groups.stream().anyMatch(n -> n % 3 != 0))
                form = MeterSymbol.NUMERIC;
            return new Meter(beats, unit, form, groups, List.of(), separator);
        }
        int beats = Integer.parseInt(numerator);
        return new Meter(beats, unit, symbol(beats, unit, time.getAttribute("symbol")),
                List.of(), List.of(), separator);
    }

    static Meter nativeScore(Element time, Meter prior) {
        int beats = number(time, "sigN", prior.beats());
        int unit = number(time, "sigD", prior.unit());
        String upper = row(time, "textN"), lower = row(time, "textD");
        if (upper.isEmpty() && lower.isEmpty()) return simple(beats, unit, text(time, "subtype"));
        String count = Integer.toString(beats), base = Integer.toString(unit);
        if (upper.isEmpty()) upper = count;
        MeterSymbol form = lower.isEmpty() ? MeterSymbol.SINGLE_NUMBER : MeterSymbol.NUMERIC;
        boolean compatible = lower.isEmpty() || lower.equals(base);
        if (upper.equals(count) && compatible) return new Meter(beats, unit, form, List.of());

        // A display can change either row independently. Only a compatible
        // additive numerator can also define the automatic beam groups.
        MeterLabel label;
        try {
            label = new MeterLabel(upper, lower);
        } catch (IllegalArgumentException ignored) {
            return simple(beats, unit, text(time, "subtype"));
        }
        List<Integer> pulses = List.of();
        if (compatible && upper.contains("+")) {
            try {
                var values = groups(upper);
                if (values.stream().mapToLong(Integer::longValue).sum() == beats) {
                    if (!upper.startsWith("0") && !upper.contains("+0"))
                        return new Meter(beats, unit, form, values);
                    pulses = values;
                }
            } catch (NumberFormatException ignored) {
                // A more complex expression can still be printed.
            }
        }
        return new Meter(beats, unit, form, pulses, List.of(), MeterSeparator.NONE, label);
    }

    private static String row(Element time, String name) {
        String row = text(time, name);
        return row.isEmpty() ? row : row.replaceAll("\\s+", "").replace('x', '×').replace('*', '×');
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int next = a % b;
            a = b;
            b = next;
        }
        return a;
    }

    private static List<Integer> groups(String numerator) {
        var result = new ArrayList<Integer>();
        for (String part : numerator.split("\\+", -1)) {
            int group = Integer.parseInt(part.strip());
            if (group <= 0) throw new NumberFormatException("Nonpositive beat group");
            result.add(group);
        }
        return result;
    }

    private static Meter simple(int beats, int unit, String name) {
        return new Meter(beats, unit, symbol(beats, unit, name), List.of());
    }

    private static MeterSymbol symbol(int beats, int unit, String name) {
        return switch (name) {
            case "common", "1" -> beats == 4 && unit == 4 ? MeterSymbol.COMMON : MeterSymbol.NUMERIC;
            case "cut", "2" -> beats == 2 && unit == 2 ? MeterSymbol.CUT : MeterSymbol.NUMERIC;
            case "single-number" -> MeterSymbol.SINGLE_NUMBER;
            case "note" -> Meter.noteUnit(unit) ? MeterSymbol.NOTE : MeterSymbol.NUMERIC;
            case "dotted-note" -> beats % 3 == 0 && unit >= 2 && unit % 2 == 0 && Meter.noteUnit(unit / 2)
                    ? MeterSymbol.DOTTED_NOTE : MeterSymbol.NUMERIC;
            default -> MeterSymbol.NUMERIC;
        };
    }

}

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
        boolean hidden = "no".equals(time.getAttribute("print-object"));
        if (has(time, "senza-misura")) {
            // The free-time sign replaces the displayed fraction. Keep the prior
            // duration as a fallback for rests without a stated measure length.
            String sign = text(time, "senza-misura");
            if (sign.isBlank()) return display(prior, true, null);
            return new Meter(prior.beats(), prior.unit(), MeterSymbol.SINGLE_NUMBER, prior.groups(),
                    List.of(), MeterSeparator.NONE, new MeterLabel(sign, "", true), hidden, null);
        }
        Meter primary = fraction(time, prior);
        var alternatives = children(time, "interchangeable");
        if (alternatives.isEmpty()) return hidden ? display(primary, true, null) : primary;
        Element item = alternatives.get(0);
        var relation = switch (text(item, "time-relation")) {
            case "bracket" -> AlternateMeter.Relation.BRACKET;
            case "equals" -> AlternateMeter.Relation.EQUALS;
            case "hyphen" -> AlternateMeter.Relation.HYPHEN;
            case "slash" -> AlternateMeter.Relation.SLASH;
            case "space" -> AlternateMeter.Relation.SPACE;
            default -> AlternateMeter.Relation.PARENTHESES;
        };
        return display(primary, hidden, new AlternateMeter(fraction(item, primary), relation));
    }

    private static Meter display(Meter m, boolean hidden, AlternateMeter alternate) {
        return new Meter(m.beats(), m.unit(), m.symbol(), m.groups(), m.parts(), m.separator(), m.label(), hidden, alternate);
    }

    private static Meter fraction(Element time, Meter prior) {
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
        Meter value = nativeFraction(time, prior);
        return "0".equals(text(time, "visible")) ? display(value, true, null) : value;
    }

    private static Meter nativeFraction(Element time, Meter prior) {
        int beats = number(time, "sigN", prior.beats());
        int unit = number(time, "sigD", prior.unit());
        String upper = row(time, "textN"), lower = row(time, "textD");
        if (upper.isEmpty() && lower.isEmpty()) {
            String subtype = text(time, "subtype");
            return switch (subtype) {
                case "3" -> new Meter(beats, unit, MeterSymbol.CUT_TWO, List.of());
                case "4" -> new Meter(beats, unit, MeterSymbol.CUT_THREE, List.of());
                default -> simple(beats, unit, subtype);
            };
        }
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

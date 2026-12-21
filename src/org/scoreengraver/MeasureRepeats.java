package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Replace the printed contents of complete groups only. Keep the source events for playback. */
final class MeasureRepeats {
    private MeasureRepeats() {}

    static void musicXml(List<Element> measures, List<Bar> bars, int staff) {
        int start = 0, length = 0;
        for (int i = 0; i < measures.size(); i++) {
            for (Element attributes : children(measures.get(i), "attributes"))
                for (Element style : children(attributes, "measure-style")) {
                    String target = style.getAttribute("number");
                    if (!target.isEmpty() && !target.equals(Integer.toString(staff))) continue;
                    for (Element mark : children(style, "measure-repeat")) {
                        start = i;
                        length = mark.getAttribute("type").equals("start") ? switch (mark.getTextContent().trim()) {
                            case "1" -> 1;
                            case "2" -> 2;
                            case "4" -> 4;
                            default -> 0;
                        } : 0;
                    }
                }
            if (length > 0 && i + 1 - start == length) {
                apply(bars, start, length);
                start = i + 1;
            }
        }
    }

    static void nativeStaff(Element staff, List<Bar> bars) {
        var measures = children(staff, "Measure").stream().filter(m -> !has(m, "multiMeasureRest")).collect(JavaCompat.immutableList());
        for (int i = 0; i < measures.size(); i++) {
            Element measure = measures.get(i);
            var mark = (Element) measure.getElementsByTagName("MeasureRepeat").item(0);
            if (mark == null) mark = (Element) measure.getElementsByTagName("RepeatMeasure").item(0);
            if (mark == null || text(mark, "visible").equals("0")) continue;
            int length = number(mark, "subtype", 1);
            if (length != 1 && length != 2 && length != 4) continue;
            // The four-bar symbol lives in the second measure of its group.
            int first = i - number(measure, "measureRepeatCount", Math.max(1, length / 2)) + 1;
            if (first < 0 || first + length > bars.size()) continue;
            boolean complete = true;
            for (int offset = 0; offset < length; offset++)
                if (number(measures.get(first + offset), "measureRepeatCount", 1) != offset + 1) complete = false;
            if (complete) apply(bars, first, length);
        }
    }

    private static void apply(List<Bar> bars, int first, int length) {
        for (int offset = 0; offset < length; offset++) {
            Bar b = bars.get(first + offset);
            bars.set(first + offset, new Bar(b.signatures(), b.before(), b.tabLines(), b.events(), b.directions(),
                    b.tuplets(), b.lines(), b.stretch(), b.courtesy(), new MeasureRepeat(length, offset), b.tabStyle(), b.pitchedSpacing(), b.lineProfiles()));
        }
    }

    static void draw(List<Ink> ink, List<Anchor> anchors, Bar bar, int staff, int index,
                     double top, double left, double width, double boundary) {
        Time durationTime = bar.opening().meter().duration();
        Time time = bar.repeat().length() == 1 ? durationTime.scaled(1, 2) : bar.priorTime(durationTime);
        double middle = bar.hasLineProfiles() ? top + bar.ruleInsetAt(time) + (bar.linesAt(time) - 1) * .5 * bar.ruleSpacing()
                : top + (bar.lines() - 1) * .5 * (bar.tab() ? 1 : bar.pitchedSpacing());
        double duration = durationTime.quarters();
        for (int j = 0; j < bar.events().size(); j++) {
            Event event = bar.events().get(j);
            double beat = Math.min(1, event.onset().quarters() / duration);
            double x = left + width * (.1 + .8 * beat);
            anchors.add(new Anchor(staff, index, j, x, middle, top, x, 0));
        }
        int length = bar.repeat().length();
        if (length == 1) {
            ink.add(new Glyph(0xe500, left + width / 2 - 1.064, middle, 1));
        } else if (bar.repeat().offset() + 1 == length / 2) {
            // Bravura repeat signs are left-aligned. Center the slashes over the shared barline.
            ink.add(new Glyph(length == 2 ? 0xe501 : 0xe502,
                    boundary - (length == 2 ? 1.524 : 2.464), middle, 1));
            ink.add(new Glyph(0xe080 + length, boundary - .72, Math.min(top - 1.25, middle - 2.45), .8));
        }
    }
}

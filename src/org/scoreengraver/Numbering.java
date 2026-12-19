package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed measure labels are independent of the event index, particularly in excerpts. */
public record Numbering(List<String> labels, boolean measures, boolean firstMeasure,
                        boolean pages, boolean firstPage, boolean alternating) {
    public Numbering { labels = List.copyOf(labels); }

    static Numbering defaults(List<String> labels) {
        return new Numbering(labels, true, false, true, false, true);
    }

    static Numbering musicXml(Element root) {
        List<String> labels = new ArrayList<>();
        boolean show = true;
        for (Element part : children(root, "part")) {
            for (Element measure : children(part, "measure")) {
                String label = measure.getAttribute("text");
                if (label.isEmpty()) label = measure.getAttribute("number");
                if ("yes".equals(measure.getAttribute("implicit"))) label = "";
                labels.add(label);
                if (labels.size() == 1)
                    for (Element print : children(measure, "print"))
                        show = !"none".equals(text(print, "measure-numbering"));
            }
            break;
        }
        return new Numbering(labels, show, false, true, false, true);
    }

    static Numbering nativeScore(Element score, Element styles) {
        List<String> labels = new ArrayList<>();
        int current = 0;
        for (Element staff : children(score, "Staff")) {
            for (Element measure : children(staff, "Measure")) {
                if (has(measure, "multiMeasureRest")) continue;
                current += number(measure, "noOffset", 0);
                boolean irregular = number(measure, "irregular", 0) != 0;
                labels.add(irregular ? "" : Integer.toString(++current));
            }
            break;
        }
        for (Element style : children(styles, "Style"))
            return new Numbering(labels, number(style, "showMeasureNumber", 1) != 0,
                    number(style, "showMeasureNumberOne", 0) != 0,
                    number(style, "showPageNumber", 1) != 0,
                    number(style, "showPageNumberOne", 0) != 0,
                    number(style, "pageNumberOddEven", 1) != 0);
        return defaults(labels);
    }

    String system(int index) {
        if (!measures) return "";
        String label = index < labels.size() ? labels.get(index) : Integer.toString(index + 1);
        if (index == 0 && !firstMeasure && label.equals("1")) return "";
        return label;
    }

    void page(List<Scene.Ink> ink, Paper paper, int page) {
        if (!pages || (page == 1 && !firstPage) || paper.top() < 3) return;
        boolean left = alternating && page % 2 == 0;
        double size = Math.min(2.2, paper.top() * .45);
        ink.add(new Scene.Caption(Credits.Role.PAGE, Integer.toString(page),
                left ? paper.left() : paper.width() - paper.right(), (paper.top() + size * .7) / 2,
                size, left ? Scene.Align.LEFT : Scene.Align.RIGHT));
    }
}

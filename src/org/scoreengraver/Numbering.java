package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed measure labels are independent of the event index, particularly in excerpts. */
public record Numbering(List<String> labels, boolean measures, boolean firstMeasure,
                        boolean pages, boolean firstPage, boolean alternating, PageText running) {
    public Numbering(List<String> labels, boolean measures, boolean firstMeasure,
                     boolean pages, boolean firstPage, boolean alternating) {
        this(labels, measures, firstMeasure, pages, firstPage, alternating, PageText.EMPTY);
    }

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
        return new Numbering(labels, show, false, true, false, true, PageText.musicXml(root));
    }

    static Numbering nativeScore(Element score, Element styles, Element document,
                                 java.util.Map<String, String> source) {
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
                    number(style, "pageNumberOddEven", 1) != 0, PageText.nativeScore(score, style, document, source));
        return defaults(labels);
    }

    String system(int index) {
        if (!measures) return "";
        String label = index < labels.size() ? labels.get(index) : Integer.toString(index + 1);
        if (index == 0 && !firstMeasure && label.equals("1")) return "";
        return label;
    }

    void page(List<Scene.Ink> ink, Paper paper, int page, int total) {
        Scene.Align automatic = alternating && page % 2 == 0 ? Scene.Align.LEFT : Scene.Align.RIGHT;
        running.draw(ink, paper, page, total, pages && (page != 1 || firstPage) ? automatic : null);
    }
}

package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed measure labels are independent of the event index, particularly in excerpts. */
public record Numbering(List<String> labels, boolean measures, boolean firstMeasure,
                        boolean pages, boolean firstPage, boolean alternating, PageText running, MeasureNumbers appearance, PageNumbers pageNumbers) {
    public Numbering(List<String> labels, boolean measures, boolean firstMeasure, boolean pages,
                     boolean firstPage, boolean alternating, PageText running, MeasureNumbers appearance) {
        this(labels, measures, firstMeasure, pages, firstPage, alternating, running, appearance, PageNumbers.NONE);
    }
    public Numbering(List<String> labels, boolean measures, boolean firstMeasure, boolean pages,
                     boolean firstPage, boolean alternating, PageText running) {
        this(labels, measures, firstMeasure, pages, firstPage, alternating, running, MeasureNumbers.DEFAULT);
    }
    public Numbering(List<String> labels, boolean measures, boolean firstMeasure,
                     boolean pages, boolean firstPage, boolean alternating) {
        this(labels, measures, firstMeasure, pages, firstPage, alternating, PageText.EMPTY);
    }

    public Numbering { labels = List.copyOf(labels); }

    static Numbering defaults(List<String> labels) {
        return new Numbering(labels, true, false, true, false, true);
    }

    static Numbering musicXml(Element root, RasterSources.Resolver images, List<Integer> partCounts) {
        var imported = MeasureNumbers.musicXml(root, partCounts);
        var pageNumbers = PageNumbers.musicXml(root);
        return new Numbering(imported.labels(), true, false, true, false, true,
                PageText.musicXml(root, images, pageNumbers.blankBefore(0) > 0), imported.numbers(), pageNumbers);
    }

    static Numbering nativeScore(Element score, Element styles, Element document,
                                 java.util.Map<String, String> source, SectionBreaks sections) {
        List<String> labels = new ArrayList<>();
        List<Element> nativeMeasures = new ArrayList<>();
        int current = 0;
        for (Element staff : children(score, "Staff")) {
            for (Element measure : children(staff, "Measure")) {
                if (has(measure, "multiMeasureRest")) continue;
                if (sections.resetNumbers(nativeMeasures.size())) current = 0;
                nativeMeasures.add(measure);
                current += number(measure, "noOffset", 0);
                boolean irregular = number(measure, "irregular", 0) != 0;
                if (irregular) labels.add(MeasureNumbers.nativeVisibility(measure) == MeasureNumbers.Visibility.SHOW
                        ? Integer.toString(current + 1) : "");
                else labels.add(Integer.toString(++current));
            }
            break;
        }
        for (Element style : children(styles, "Style"))
            return new Numbering(labels, number(style, "showMeasureNumber", 1) != 0,
                    number(style, "showMeasureNumberOne", 0) != 0,
                    number(style, "showPageNumber", 1) != 0,
                    number(style, "showPageNumberOne", 0) != 0,
                    number(style, "pageNumberOddEven", 1) != 0, PageText.nativeScore(score, style, document, source), MeasureNumbers.nativeScore(style, nativeMeasures, sections), PageNumbers.nativeScore(score));
        return new Numbering(labels, true, false, true, false, true, PageText.EMPTY,
                MeasureNumbers.nativeScore(null, nativeMeasures, sections), PageNumbers.nativeScore(score));
    }

    String system(int index) {
        return measure(index, true);
    }

    String measure(int index, boolean systemStart) {
        var selected = appearance.select(labels, index, systemStart, 0, measures, firstMeasure, null, null);
        return selected.isEmpty() ? "" : selected.get(0).label();
    }

    List<MeasureNumbers.Selection> marks(int index, boolean systemStart, int restCount, int staff, java.util.BitSet visible) {
        return appearance.select(labels, index, systemStart, restCount, measures, firstMeasure, staff, visible);
    }

    PageText.Clearance nativePageClearance(Paper paper, int page, int total, String label) {
        return running.nativeClearance(paper, page, total, label,
                pageNumbers.offset() + (long) total, pageNumbers.side(page - 1));
    }

    void page(List<Scene.Ink> ink, Paper paper, int page, int total) {
        page(ink, paper, page, total, Long.toString(pageNumbers.offset() + (long) page), false, false);
    }

    void page(List<Scene.Ink> ink, Paper paper, int page, int total, String label, boolean blank, boolean explicit) {
        int parity = pageNumbers.side(page - 1);
        Scene.Align automatic = alternating && parity == 1 ? Scene.Align.LEFT : Scene.Align.RIGHT;
        running.draw(ink, paper, page, total, label, pageNumbers.offset() + (long) total, parity,
                !blank && pages && (page != 1 || firstPage || explicit) ? automatic : null);
    }
}

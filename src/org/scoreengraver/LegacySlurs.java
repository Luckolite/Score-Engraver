package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;

/** Older MSCX stores a separate definition and two chord references per slur. */
final class LegacySlurs {
    private LegacySlurs() {}

    static Map<Element, List<Endpoint>> read(Element staff) {
        var definitions = new HashMap<String, Element>();
        var starts = new HashMap<String, Element>();
        Map<Element, List<Endpoint>> endpoints = new IdentityHashMap<>();
        var tags = staff.getElementsByTagName("Slur");
        int number = 0;
        for (int i = 0; i < tags.getLength(); i++) {
            Element tag = (Element) tags.item(i);
            String id = tag.getAttribute("id");
            if (id.isEmpty() || !(tag.getParentNode() instanceof Element parent)) continue;
            if (parent.getTagName().equals("Measure")) {
                definitions.put(id, tag);
                continue;
            }
            if (!parent.getTagName().equals("Chord")) continue;
            switch (tag.getAttribute("type")) {
                case "start" -> starts.put(id, parent);
                case "stop" -> {
                    Element start = starts.remove(id);
                    Element definition = definitions.get(id);
                    if (start == null || start == parent) continue;
                    if (definition != null && Xml.text(definition, "visible").equals("0")) continue;
                    int direction = definition == null ? 0 : MuseScore.direction(Xml.text(definition, "up"));
                    // Keep this namespace separate from modern positive spanner numbers.
                    number--;
                    endpoints.computeIfAbsent(start, k -> new ArrayList<>())
                            .add(new Endpoint(CurveKind.SLUR, true, number, direction, SlideStyle.PLAIN, "", null,
                                    definition == null ? StrokePattern.SOLID : StrokePattern.nativeLine(definition), 0,
                                    definition == null ? SlurPlacement.NONE : SlurPlacement.nativeScore(definition, true),
                                    definition == null ? CurveAppearance.DEFAULT : CurveAppearance.nativeItem(definition)));
                    endpoints.computeIfAbsent(parent, k -> new ArrayList<>())
                            .add(new Endpoint(CurveKind.SLUR, false, number, 0));
                }
            }
        }
        return endpoints;
    }
}

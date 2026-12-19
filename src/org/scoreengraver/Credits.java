package org.scoreengraver;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed credits take precedence over catalogue metadata, independently for each role. */
public final class Credits {
    public enum Role { TITLE, SUBTITLE, COMPOSER, LYRICIST, ARRANGER, RIGHTS, PAGE, MEASURE, INSTRUMENT, LYRIC }
    public record Entry(Role role, String text, double points) {}

    private final Map<Role, List<Entry>> entries = new EnumMap<>(Role.class);

    private void add(String type, String value, String size) {
        Role role = switch (type.toLowerCase(Locale.ROOT)) {
            case "title", "worktitle" -> Role.TITLE;
            case "subtitle" -> Role.SUBTITLE;
            case "composer" -> Role.COMPOSER;
            case "lyricist", "poet" -> Role.LYRICIST;
            case "arranger" -> Role.ARRANGER;
            case "rights", "copyright" -> Role.RIGHTS;
            default -> null;
        };
        if (role == null || value.isBlank()) return;
        double points = 0;
        try {
            if (!size.isBlank()) points = Double.parseDouble(size);
        } catch (NumberFormatException ignored) {
            // MusicXML also permits named font sizes.
        }
        if (!(points > 0 && points < 100))
            points = switch (role) {
                case TITLE -> 24;
                case SUBTITLE -> 13;
                case RIGHTS -> 9;
                default -> 11;
            };
        var lines = entries.computeIfAbsent(role, key -> new ArrayList<>());
        var entry = new Entry(role, value.strip(), points);
        if (!lines.contains(entry)) lines.add(entry);
    }

    private List<Entry> finish(Credits fallback) {
        fallback.entries.forEach(entries::putIfAbsent);
        return entries.values().stream().flatMap(List::stream).toList();
    }

    static List<Entry> musicXml(Element root) {
        var printed = new Credits();
        for (Element credit : children(root, "credit")) {
            String page = credit.getAttribute("page");
            if (!page.isEmpty() && !page.equals("1")) continue;
            var runs = children(credit, "credit-words");
            if (runs.isEmpty()) continue;
            var text = new StringBuilder();
            for (Element run : runs) text.append(run.getTextContent());
            printed.add(text(credit, "credit-type"), text.toString(), runs.get(0).getAttribute("font-size"));
        }
        var fallback = new Credits();
        for (Element work : children(root, "work")) fallback.add("title", text(work, "work-title"), "");
        if (!fallback.entries.containsKey(Role.TITLE)) fallback.add("title", text(root, "movement-title"), "");
        for (Element identification : children(root, "identification")) {
            for (Element creator : children(identification, "creator"))
                fallback.add(creator.getAttribute("type"), creator.getTextContent(), "");
            for (Element rights : children(identification, "rights"))
                fallback.add("rights", rights.getTextContent(), "");
        }
        return printed.finish(fallback);
    }

    static List<Entry> nativeScore(Element score) {
        var printed = new Credits();
        for (Element staff : children(score, "Staff")) {
            for (Element item : children(staff, null)) {
                if (item.getTagName().equals("Measure")) break;
                if (!item.getTagName().equals("VBox")) continue;
                for (Element label : children(item, "Text")) {
                    if (text(label, "visible").equals("0")) continue;
                    for (Element run : children(label, "text")) {
                        String size = text(label, "size");
                        for (Element font : children(run, "font"))
                            if (font.hasAttribute("size")) size = font.getAttribute("size");
                        printed.add(text(label, "style"), run.getTextContent(), size);
                    }
                }
            }
        }
        var fallback = new Credits();
        String movement = "";
        for (Element meta : children(score, "metaTag")) {
            String name = meta.getAttribute("name");
            if (name.equals("movementTitle")) movement = meta.getTextContent();
            else fallback.add(name, meta.getTextContent(), "");
        }
        if (!fallback.entries.containsKey(Role.TITLE)) fallback.add("title", movement, "");
        return printed.finish(fallback);
    }
}

package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Ordered, validated font family preferences shared by text import and vector output. */
final class TextFonts {
    private static final Set<String> GENERIC = Set.of("serif", "sans-serif", "monospace", "cursive", "fantasy", "system-ui");

    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[\\p{L}\\p{N} _.-]+");

    private TextFonts() {}

    static boolean generic(String name) { return GENERIC.contains(name); }

    static boolean valid(String name) {
        return name != null && !name.isBlank() && NAME.matcher(name).matches();
    }

    static List<String> parse(String value) {
        if (value.isBlank()) return List.of();
        var names = new ArrayList<String>();
        for (String part : value.split(",")) {
            String name = part.strip();
            if (name.length() >= 2 && (name.startsWith("'") && name.endsWith("'") ||
                    name.startsWith("\"") && name.endsWith("\""))) name = name.substring(1, name.length() - 1).strip();
            if (!valid(name)) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            names.add(generic(lower) ? lower : name);
        }
        return List.copyOf(names);
    }
}

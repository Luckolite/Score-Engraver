package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Split written native chord modifiers into a printable column while preserving the source label. */
final class NativeChordModifiers {
    private NativeChordModifiers() {}

    private static final Pattern PRINCIPAL = Pattern.compile("(?i)(?:maj|min|dim|aug|(?:ma|mi|o)(?=[0-9])|m|ø|°|△|Δ|[+-])?(?:6/9|[0-9]{1,2})?");
    private static final Pattern MODIFIER = Pattern.compile("(?i)(?:alt|(?:add|omit|no|sus|maj)?[♭♯b#+-]{0,2}(?:13|11|[23456789]))");

    static List<DegreeStack> stacks(String root, String suffix, double scale) {
        if (root.isEmpty() || suffix.isEmpty()) return List.of();
        var principal = PRINCIPAL.matcher(suffix);
        if (!principal.lookingAt() || principal.end() == suffix.length()) return List.of();
        int start = principal.end(), end = suffix.length();
        var frame = DegreeStack.Frame.NONE;
        if (suffix.charAt(start) == '(' && suffix.charAt(end - 1) == ')') frame = DegreeStack.Frame.ROUND;
        else if (suffix.charAt(start) == '[' && suffix.charAt(end - 1) == ']') frame = DegreeStack.Frame.SQUARE;
        int contentStart = start + (frame == DegreeStack.Frame.NONE ? 0 : 1);
        int contentEnd = end - (frame == DegreeStack.Frame.NONE ? 0 : 1);
        var matcher = MODIFIER.matcher(suffix);
        List<String> rows = new ArrayList<>();
        int at = contentStart;
        while (at < contentEnd) {
            int from = at;
            if (!rows.isEmpty() && suffix.charAt(at) == ',') at++;
            if (at >= contentEnd) return List.of();
            matcher.region(at, contentEnd);
            if (!matcher.lookingAt()) return List.of();
            rows.add(suffix.substring(from, matcher.end()));
            at = matcher.end();
        }
        return rows.size() < 2 ? List.of() : List.of(new DegreeStack(root.length() + start,
                root.length() + end, rows, frame, scale));
    }
}

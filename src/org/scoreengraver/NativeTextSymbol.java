package org.scoreengraver;

import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.InstrumentDirection.Symbol;

/** A single music glyph printed as an authored native text annotation. */
record NativeTextSymbol(Symbol metrics, double scale, double baselineShift, SymbolRole role, int color) {
    static int singleCode(StyledText text) {
        String value = text.value().strip();
        if (value.length() != 1) return -1;
        int code = value.charAt(0);
        if (code < 0xe000 || code > 0xf8ff) return -1;
        return SmuflGlyphs.find(code) == null && InstrumentDirection.glyph(code) == null ? -1 : code;
    }

    static NativeTextSymbol of(Direction d) {
        if (d.placement().minimumDistance() == null || d.style().enclosure().visible()) return null;
        var role = switch (d.mark()) {
            case WORDS -> SymbolRole.STAFF_TEXT;
            case SYSTEM_TEXT -> SymbolRole.SYSTEM_TEXT;
            case EXPRESSION -> SymbolRole.EXPRESSION;
            case PLAY_TECHNIQUE -> SymbolRole.PLAY_TECHNIQUE;
            default -> null;
        };
        if (role == null) return null;
        int code = singleCode(d.content());
        if (code < 0) return null;
        var metrics = SmuflGlyphs.find(code);
        if (metrics == null) metrics = InstrumentDirection.glyph(code);
        String name = SmuflGlyphs.name(code);
        double scale = nativeScale(name, code, d.mark());
        int color = d.content().runs().size() == 1 ? d.content().runs().get(0).style().argb() : d.style().argb();
        return new NativeTextSymbol(metrics, scale, baselineShift(name, scale, d.mark()), role, color);
    }

    private static double nativeScale(String name, int code, Mark mark) {
        if (mark == Mark.PLAY_TECHNIQUE) return 1;
        if (code == 0xe650) return .64;
        if (name != null && name.startsWith("figbass")) return .934;
        if ("keyboardPedalP".equals(name)) return .619;
        if ("keyboardPedalUp".equals(name)) return .531;
        return name != null && (name.startsWith("pict") || name.startsWith("accdn")) ? .505 : .404;
    }

    private static double baselineShift(String name, double scale, Mark mark) {
        if (mark == Mark.PLAY_TECHNIQUE || name == null) return 0;
        // Specialty glyphs use the musical text fallback's baseline, two glyph spaces higher.
        return name.startsWith("chant") || name.startsWith("mensural") || name.startsWith("kievan")
                || name.startsWith("accSagittal") || name.startsWith("noteheadCircled") ? -2 * scale : 0;
    }

    double width() { return metrics.width() * scale; }
    double rise() { return (metrics.height() - metrics.descent()) * scale - baselineShift; }
    double drop() { return metrics.descent() * scale + baselineShift; }

    SymbolMark mark(double left, double y) {
        var glyph = new Glyph(metrics.code(), left - metrics.left() * scale, y + baselineShift, scale, color);
        return SmuflGlyphs.mark(glyph, metrics, role);
    }
}

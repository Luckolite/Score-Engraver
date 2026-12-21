package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import static org.scoreengraver.InstrumentDirection.Symbol;
import static org.scoreengraver.Scene.*;

/** Canonical literal-glyph fallback, loaded only when a specialized symbol is unavailable. */
final class SmuflGlyphs {
    private SmuflGlyphs() {}

    static Symbol find(String name) { return Table.DATA.names().get(name); }

    static Symbol find(int code) {
        var entry = Table.DATA.codes().get(code);
        return entry == null ? null : entry.symbol();
    }

    static String name(int code) {
        var entry = Table.DATA.codes().get(code);
        return entry == null ? null : entry.name();
    }

    static SymbolMark mark(Glyph glyph, Symbol metrics) {
        return mark(glyph, metrics, SymbolRole.SYMBOL);
    }

    static SymbolMark mark(Glyph glyph, Symbol metrics, SymbolRole role) {
        double left = glyph.x() + metrics.left() * glyph.scale();
        double right = left + metrics.width() * glyph.scale();
        double bottom = glyph.y() + metrics.descent() * glyph.verticalScale();
        return new SymbolMark(glyph, left, right, bottom - metrics.height() * glyph.verticalScale(), bottom, role);
    }

    private record Entry(String name, Symbol symbol) {}
    private record Data(Map<String, Symbol> names, Map<Integer, Entry> codes) {}

    private static final class Table {
        private static final Data DATA = load();

        private static Data load() {
            Map<String, Symbol> names = new HashMap<>(4096);
            Map<Integer, Entry> codes = new HashMap<>(4096);
            for (String block : SmuflGlyphData.BLOCKS) {
                for (String line : block.split("\n")) {
                    String[] fields = line.split("\t");
                    int code = Integer.parseInt(fields[1], 16);
                    int left = Integer.parseInt(fields[2]), bottom = Integer.parseInt(fields[3]);
                    int right = Integer.parseInt(fields[4]), top = Integer.parseInt(fields[5]);
                    var symbol = new Symbol(code, (right - left) / 1000.0,
                            (top - bottom) / 1000.0, -bottom / 1000.0, left / 1000.0);
                    names.put(fields[0], symbol);
                    codes.put(code, new Entry(fields[0], symbol));
                }
            }
            return new Data(java.util.Collections.unmodifiableMap(names), java.util.Collections.unmodifiableMap(codes));
        }
    }
}

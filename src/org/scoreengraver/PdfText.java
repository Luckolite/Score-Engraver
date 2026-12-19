package org.scoreengraver;

import java.awt.font.TextHitInfo;
import java.awt.font.TextLayout;
import java.nio.charset.StandardCharsets;
import java.text.Bidi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import static org.scoreengraver.PdfDrawing.number;

/** Unicode selection over the printed outlines. Empty Type 3 glyphs share advance widths. */
final class PdfText {
    private static final int CAPACITY = 255;
    private static final Pattern CLUSTER = Pattern.compile("\\X");
    private record Glyph(String text, int width) {}
    private static final HexFormat HEX = HexFormat.of().withUpperCase();
    private final Map<Glyph, Integer> codes = new HashMap<>();
    private final List<Glyph> glyphs = new ArrayList<>();

    private int code(Glyph glyph) {
        return codes.computeIfAbsent(glyph, key -> {
            glyphs.add(key);
            return glyphs.size() - 1;
        });
    }

    void append(StringBuilder out, String value, TextLayout layout, double x, double y, double scale) {
        double em = layout.getAscent() + layout.getDescent();
        if (em <= 0 || value.isBlank()) return;
        int font = -1;
        out.append("q BT 3 Tr 1 0 0 -1 ").append(number(x)).append(' ').append(number(y)).append(" Tm ");
        for (Glyph glyph : visualOrder(value, layout, em)) {
            int index = code(glyph);
            if (font != index / CAPACITY) {
                if (font >= 0) out.append("> Tj ");
                font = index / CAPACITY;
                out.append("/T").append(font).append(' ').append(number(em * scale)).append(" Tf <");
            }
            out.append(HEX.toHexDigits((byte) (index % CAPACITY + 1)));
        }
        out.append("> Tj ET Q\n");
    }

    // Readers infer word boundaries from the advance of each glyph and
    // reconstruct right-to-left runs from visual order.
    private static List<Glyph> visualOrder(String value, TextLayout layout, double em) {
        List<Glyph> visual = new ArrayList<>();
        var clusters = CLUSTER.matcher(value);
        byte[] levels = new byte[value.length()];
        boolean reorder = false;
        while (clusters.find()) {
            int i = visual.size();
            levels[i] = layout.getCharacterLevel(clusters.start());
            reorder |= levels[i] != 0;
            float start = layout.getCaretInfo(TextHitInfo.leading(clusters.start()))[0];
            float end = layout.getCaretInfo(TextHitInfo.trailing(clusters.end() - 1))[0];
            int width = (int) Math.round(1000 * Math.abs(end - start) / em);
            visual.add(new Glyph(Metronome.unicode(clusters.group()), width));
        }
        if (!reorder) return visual;
        var ordered = visual.toArray(Glyph[]::new);
        Bidi.reorderVisually(levels, 0, ordered, 0, ordered.length);
        return List.of(ordered);
    }

    int fontCount() { return (glyphs.size() + CAPACITY - 1) / CAPACITY; }
    int count(int font) { return Math.min(CAPACITY, glyphs.size() - font * CAPACITY); }

    int width(int font, int code) { return glyphs.get(font * CAPACITY + code).width; }

    static String glyph(int width) { return width + " 0 0 -200 " + width + " 800 d1\n"; }

    String dictionary(int font, Map<Integer, Integer> procedures, int map) {
        var names = new StringBuilder();
        var refs = new StringBuilder();
        var widths = new StringBuilder();
        int max = 0;
        for (int i = 0; i < count(font); i++) {
            int width = width(font, i);
            max = Math.max(max, width);
            names.append("/g").append(i + 1).append(' ');
            refs.append("/g").append(i + 1).append(' ').append(procedures.get(width)).append(" 0 R ");
            widths.append(width).append(' ');
        }
        return "<< /Type /Font /Subtype /Type3 /Name /T" + font
                + " /FontBBox [0 -200 " + max + " 800] /FontMatrix [.001 0 0 .001 0 0]"
                + " /CharProcs << " + refs + ">> /Resources <<>>"
                + " /Encoding << /Type /Encoding /Differences [1 " + names + "] >>"
                + " /FirstChar 1 /LastChar " + count(font) + " /Widths [" + widths
                + "] /ToUnicode " + map + " 0 R >>";
    }

    String mapping(int font) {
        var out = new StringBuilder("""
                /CIDInit /ProcSet findresource begin
                12 dict begin
                begincmap
                /CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def
                /CMapName /ScoreText%s def
                /CMapType 2 def
                1 begincodespacerange
                <01> <FF>
                endcodespacerange
                """.formatted(Integer.toString(font)));
        for (int first = 0; first < count(font); first += 100) {
            int end = Math.min(first + 100, count(font));
            out.append(end - first).append(" beginbfchar\n");
            for (int i = first; i < end; i++) {
                String s = glyphs.get(font * CAPACITY + i).text;
                out.append('<').append(HEX.toHexDigits((byte) (i + 1))).append("> <")
                        .append(HEX.formatHex(s.getBytes(StandardCharsets.UTF_16BE))).append(">\n");
            }
            out.append("endbfchar\n");
        }
        return out.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n").toString();
    }
}

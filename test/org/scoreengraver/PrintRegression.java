package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.InflaterInputStream;
import static org.scoreengraver.Scene.*;

/** Exercise the desktop backend with a user-supplied SMuFL font. No external reader required. */
public final class PrintRegression {
    private PrintRegression() {}

    private static void check(boolean valid) {
        if (!valid) throw new AssertionError("Invalid PDF output");
    }

    private static void unicodeText() {
        var layer = new PdfText();
        var commands = new StringBuilder();
        var font = new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.PLAIN, 1000);
        var context = new java.awt.font.FontRenderContext(null, true, true);
        StringBuilder sample = new StringBuilder("e\u0301𝄞");
        for (int i = 0; i < 300; i++) sample.appendCodePoint(0x4e00 + i);
        String text = sample.toString();
        layer.append(commands, text, new java.awt.font.TextLayout(text, font, context), 0, 10, .002);
        check(layer.fontCount() == 2 && layer.count(0) == 255 && layer.count(1) == 47);
        check(layer.mapping(0).contains("<01> <00650301>") && layer.mapping(0).contains("<02> <D834DD1E>"));
        check(layer.mapping(1).contains("<2F> <4F2B>") && commands.toString().contains("> Tj /T1 "));
        var rtl = new PdfText();
        rtl.append(commands, "שלום", new java.awt.font.TextLayout("שלום", font, context), 0, 10, .002);
        check(rtl.mapping(0).contains("<01> <05DD>") && rtl.mapping(0).contains("<04> <05E9>"));
    }

    public static void main(String[] args) throws IOException {
        byte[] font = Files.readAllBytes(Path.of(args[0]));
        var raster = new Scene.Raster(10, 10, 2, 2, RasterTest.sample());
        var imageScene = new Scene(20, 20, List.of(raster, raster), List.of());
        byte[] imagePdf = Pdf.render(List.of(new Pagination.Page(0, 0, imageScene)), font, 25.4 / 12);
        String imageDocument = new String(imagePdf, StandardCharsets.ISO_8859_1);
        check(imageDocument.split("/Subtype /Image").length == 3 && imageDocument.contains("/SMask"));

        var red = new Score.TextStyle(false, false, 2).withColor(0xffff0000);
        var blue = red.withColor(0x800000ff);
        var colored = new StyledText("Red Blue", List.of(new StyledText.Run("Red ", red),
                new StyledText.Run("Blue", blue)));
        var colorScene = new Scene(120, 160, List.of(new Caption(Credits.Role.LYRIC,
                colored, 20, 30, 2, Align.LEFT),
                new Curve(Score.CurveKind.SLUR, 15, 35, 25, 35, -2, -2, .2).withColor(0xff008800)), List.of());
        try {
            var drawing = new PdfDrawing(java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT,
                    new java.io.ByteArrayInputStream(font)));
            String operators = drawing.page(colorScene, 1);
            var clipScene = new Scene(20, 12, List.of(new Clipped(new Line(0, 4, 10, 4, .5),
                    List.of(new HorizontalClip(1, 3), new HorizontalClip(7, 9)))), List.of());
            String clip = drawing.page(clipScene, 1);
            check(clip.contains("q 1 0 2 12 re 7 0 2 12 re W n") && clip.split("W n", -1).length == 2);
            check(operators.contains("1 0 0 rg") && operators.contains("0 0 1 rg")
                    && operators.contains("0 0.53333 0 rg") && drawing.colors().contains("/A128"));
        } catch (java.awt.FontFormatException e) {
            throw new IOException(e);
        }

        var scene = new Scene(120, 160, List.of(
                new Glyph(0xe0a4, 15, 34, 1.08, false, .98), new Glyph(0xe0a4, 26, 35, .65),
                new Caption(Credits.Role.LYRIC, new StyledText("Daylight", List.of(
                        new StyledText.Run("Day", new Score.TextStyle(true, false, 2)),
                        new StyledText.Run("light", new Score.TextStyle(false, true, 3)
                                .withFamilies(List.of("Unavailable test family", "monospace"))
                                .withDecoration(new TextDecoration(3, 1, 2))))),
                        26, 45, 3, Align.CENTER),
                new Diagram(60, 80, "Dm", new FretDiagram(5, 4,
                        List.of(FretDiagram.Marker.OPEN, FretDiagram.Marker.NONE, FretDiagram.Marker.MUTED),
                        List.of(new FretDiagram.Dot(1, 2, "3")), List.of(), true)),
                new Label(Score.Mark.TEMPO, "Allegro (  = )", 10, 23),
                new Caption(Credits.Role.TITLE, "Étude (I)", 60, 9, 4, Align.CENTER),
                new Curve(Score.CurveKind.SLUR, 15, 33, 26, 34, -2, -2, .2),
                new Curve(Score.CurveKind.TIE, 15, 37, 26, 37, 1, 1, .12, StrokePattern.DOTTED),
                new Curve(Score.CurveKind.SLUR, 15, 31, 26, 32, -2, -2, .2, StrokePattern.DASHED),
                new TabNumber(30, 70, 12), new Ottava("8va", 31, 48, 20, false, true)), List.of());
        var page = new Pagination.Page(0, 1, scene);
        var pages = List.of(page, new Pagination.Page(1, 2, scene));
        byte[] bytes = Pdf.render(pages, font, 25.4 / 12);
        String pdf = new String(bytes, StandardCharsets.ISO_8859_1);
        check(pdf.startsWith("%PDF-1.4") && pdf.endsWith("%%EOF\n"));
        check(pdf.contains("/Count 2 ") && pdf.contains("/MediaBox [0 0 720 960]"));
        check(!pdf.contains("/Image") && pdf.split("/Subtype /Form ").length == 3);
        int xref = Integer.parseInt(pdf.split("startxref\n")[1].split("\n")[0]);
        String[] lines = pdf.substring(xref).split("\n");
        check(lines[0].equals("xref"));
        int count = Integer.parseInt(lines[1].split(" ")[1]);
        check(pdf.contains("/Subtype /Type3") && pdf.contains("/ToUnicode "));
        int streams = 0, mappings = 0, procedures = 0, printed = 0;
        for (int id = 1; id < count; id++) {
            int start = Integer.parseInt(lines[id + 2].substring(0, 10));
            check(pdf.startsWith(id + " 0 obj\n", start));
            int body = pdf.indexOf("\nstream\n", start);
            if (body == -1 || body > pdf.indexOf("endobj", start)) continue;
            int length = Integer.parseInt(pdf.substring(start, body).split("/Length ")[1].split(" ")[0]);
            body += 8;
            check(pdf.startsWith("\nendstream", body + length));
            try (var zip = new InflaterInputStream(new ByteArrayInputStream(bytes, body, length))) {
                String operators = new String(zip.readAllBytes(), StandardCharsets.US_ASCII);
                if (operators.contains("begincmap")) {
                    mappings++;
                    check(operators.contains("<D834DD5F>") && operators.contains("<D834DD6D>")
                            && operators.contains("<D834DD60>") && !operators.contains("<ECA5>"));
                    check(operators.contains("<00C9>") && operators.contains("<0044>"));
                    check(!operators.contains("<E0A4>"));
                } else if (operators.endsWith(" d1\n")) {
                    procedures++;
                } else if (operators.contains(" Do ")) {
                    printed++;
                    check(operators.contains("q 0.00432 0 0 0.00392 15 34 cm "));
                    check(operators.contains("BT 3 Tr") && operators.contains("> Tj ET Q"));
                    check(operators.split(" Do ").length == 4);
                    check(operators.contains("q 0 -1 1 0 "));
                    check(operators.contains("1 J [0 0.2] 0 d ") && operators.contains("2 J [0.3 0.3] 0 d "));
                    check(operators.contains(" c ") && operators.contains("1 G .28 w") && operators.contains("] 0 d"));
                    check(operators.split("q 0.165 w ", -1).length == 4);
                }
            }
            streams++;
        }
        check(printed == 2 && mappings == 1 && procedures > 0 && streams == 4 + mappings + procedures);
        unicodeText();
        try {
            Pdf.render(pages, new byte[0], 1);
            throw new AssertionError("Accepted invalid font");
        } catch (IOException expected) {
            check(expected.getMessage() != null);
        }
        System.out.println("PDF checks passed");
    }
}

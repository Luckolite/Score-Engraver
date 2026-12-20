package org.scoreengraver;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.DeflaterOutputStream;

/** Self-contained PDF with outlined type. Only this backend needs the JDK desktop module. */
public final class Pdf {
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final List<Integer> offsets = new ArrayList<>();

    private Pdf() {}

    /** The supplied OpenType font must contain the music symbols used in the scenes. */
    public static byte[] render(List<Pagination.Page> pages, byte[] font, double spaceMm) throws IOException {
        if (pages.isEmpty() || !Double.isFinite(spaceMm) || spaceMm <= 0)
            throw new IllegalArgumentException("Expected pages and a positive staff space");
        try {
            Font music = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(font));
            return new Pdf().document(pages, music, spaceMm * 72 / 25.4);
        } catch (FontFormatException e) {
            throw new IOException("Invalid music font", e);
        }
    }

    private byte[] document(List<Pagination.Page> pages, Font music, double scale) throws IOException {
        write("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");
        int catalog = reserve(), tree = reserve(), resources = reserve();
        object(catalog, "<< /Type /Catalog /Pages " + tree + " 0 R >>");
        var kids = new StringBuilder();
        var drawing = new PdfDrawing(music);
        for (var page : pages) {
            Scene scene = page.scene();
            int id = reserve(), content = reserve();
            kids.append(id).append(" 0 R ");
            String box = PdfDrawing.number(scene.width() * scale) + " " + PdfDrawing.number(scene.height() * scale);
            object(id, "<< /Type /Page /Parent " + tree + " 0 R /MediaBox [0 0 " + box
                    + "] /Resources " + resources + " 0 R /Contents " + content + " 0 R >>");
            stream(content, "", drawing.page(scene, scale));
        }
        var forms = new StringBuilder();
        for (var form : drawing.symbols()) {
            int id = reserve();
            forms.append('/').append(form.name()).append(' ').append(id).append(" 0 R ");
            stream(id, "/Type /XObject /Subtype /Form /Resources <<>> /BBox [" + form.bounds() + "] ", form.path());
        }
        for (var entry : drawing.images().entrySet()) {
            int id = image(entry.getKey());
            forms.append('/').append(entry.getValue()).append(' ').append(id).append(" 0 R ");
        }
        object(resources, "<< /XObject << " + forms + ">> " + drawing.colors() + fonts(drawing.textLayer) + ">>");
        object(tree, "<< /Type /Pages /Count " + pages.size() + " /Kids [" + kids + "] >>");
        int start = bytes.size();
        int size = offsets.size() + 1;
        write("xref\n0 " + size + "\n0000000000 65535 f \n");
        for (int offset : offsets) write(String.format(Locale.ROOT, "%010d 00000 n \n", offset));
        write("trailer\n<< /Size " + size + " /Root " + catalog + " 0 R >>\nstartxref\n" + start + "\n%%EOF\n");
        return bytes.toByteArray();
    }

    private String fonts(PdfText layer) throws IOException {
        if (layer.fontCount() == 0) return "";
        var procedures = new java.util.HashMap<Integer, Integer>();
        var fonts = new StringBuilder("/Font << ");
        for (int i = 0; i < layer.fontCount(); i++) {
            for (int j = 0; j < layer.count(i); j++) {
                int width = layer.width(i, j);
                if (procedures.containsKey(width)) continue;
                int procedure = reserve();
                procedures.put(width, procedure);
                stream(procedure, "", PdfText.glyph(width));
            }
            int id = reserve(), map = reserve();
            stream(map, "", layer.mapping(i));
            object(id, layer.dictionary(i, procedures, map));
            fonts.append("/T").append(i).append(' ').append(id).append(" 0 R ");
        }
        return fonts.append(">> ").toString();
    }

    private int reserve() {
        offsets.add(0);
        return offsets.size();
    }

    private void write(String value) { bytes.writeBytes(value.getBytes(StandardCharsets.ISO_8859_1)); }

    private void begin(int id) {
        offsets.set(id - 1, bytes.size());
        write(id + " 0 obj\n");
    }

    private void object(int id, String value) {
        begin(id);
        write(value + "\nendobj\n");
    }

    private int image(RasterAsset asset) throws IOException {
        var decoded = javax.imageio.ImageIO.read(new ByteArrayInputStream(asset.bytes()));
        if (decoded == null || decoded.getWidth() != asset.width() || decoded.getHeight() != asset.height())
            throw new IOException("Invalid raster image");
        int width = asset.width(), height = asset.height(), pixels = width * height;
        byte[] rgb = new byte[pixels * 3];
        byte[] alpha = decoded.getColorModel().hasAlpha() ? new byte[pixels] : null;
        boolean transparent = false;
        int[] row = new int[width];
        for (int y = 0, pixel = 0, offset = 0; y < height; y++) {
            decoded.getRGB(0, y, width, 1, row, 0, width);
            for (int value : row) {
                rgb[offset++] = (byte) (value >>> 16);
                rgb[offset++] = (byte) (value >>> 8);
                rgb[offset++] = (byte) value;
                if (alpha != null) {
                    alpha[pixel++] = (byte) (value >>> 24);
                    transparent |= (value >>> 24) != 255;
                }
            }
        }
        String dictionary = "/Type /XObject /Subtype /Image /Width " + width + " /Height " + height
                + " /BitsPerComponent 8 ";
        int mask = 0;
        if (transparent) {
            mask = reserve();
            stream(mask, dictionary + "/ColorSpace /DeviceGray ", alpha);
        }
        int id = reserve();
        stream(id, dictionary + "/ColorSpace /DeviceRGB " + (mask == 0 ? "" : "/SMask " + mask + " 0 R "), rgb);
        return id;
    }

    private void stream(int id, String dictionary, String contents) throws IOException {
        stream(id, dictionary, contents.getBytes(StandardCharsets.US_ASCII));
    }

    private void stream(int id, String dictionary, byte[] contents) throws IOException {
        var data = new ByteArrayOutputStream();
        try (var zip = new DeflaterOutputStream(data)) {
            zip.write(contents);
        }
        begin(id);
        write("<< " + dictionary + "/Filter /FlateDecode /Length " + data.size() + " >>\nstream\n");
        data.writeTo(bytes);
        write("\nendstream\nendobj\n");
    }
}

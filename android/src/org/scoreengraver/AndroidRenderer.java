package org.scoreengraver;

import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Objects;

/** Render the same engraving scene to Android Canvas or its vector PDF writer. */
public final class AndroidRenderer {
    private final Typeface music;

    /** The typeface must supply the SMuFL symbols in the scene. */
    public AndroidRenderer(Typeface music) {
        this.music = Objects.requireNonNull(music);
    }

    /** Paint at the current canvas origin, with unitsPerSpace in canvas units. */
    public void draw(Canvas canvas, Scene scene, double unitsPerSpace) {
        if (!(unitsPerSpace > 0 && Double.isFinite(unitsPerSpace)))
            throw new IllegalArgumentException("Expected a positive staff space");
        int saved = canvas.save();
        try {
            canvas.scale((float) unitsPerSpace, (float) unitsPerSpace);
            new AndroidDrawing(canvas, music).draw(scene);
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    /** Write all pages at their physical paper dimensions, rounded to PDF points. */
    public void pdf(List<Pagination.Page> pages, double spaceMm, OutputStream output) throws IOException {
        if (pages.isEmpty() || !(spaceMm > 0 && Double.isFinite(spaceMm)))
            throw new IllegalArgumentException("Expected pages and a positive staff space");
        double scale = spaceMm * 72 / 25.4;
        var document = new PdfDocument();
        try {
            for (int i = 0; i < pages.size(); i++) {
                Scene scene = pages.get(i).scene();
                int width = Math.toIntExact(Math.round(scene.width() * scale));
                int height = Math.toIntExact(Math.round(scene.height() * scale));
                var page = document.startPage(new PdfDocument.PageInfo.Builder(width, height, i + 1).create());
                try {
                    draw(page.getCanvas(), scene, scale);
                } finally {
                    document.finishPage(page);
                }
            }
            document.writeTo(output);
        } finally {
            document.close();
        }
    }
}

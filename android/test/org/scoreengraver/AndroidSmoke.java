package org.scoreengraver;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.graphics.pdf.PdfRenderer;
import android.util.Log;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import org.xml.sax.SAXException;

/** Disposable test app. No permissions, services, or app integrations. */
public final class AndroidSmoke extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        new Thread(() -> {
            try {
                verify();
                Log.i("ScoreEngraverProbe", "PASS");
            } catch (Throwable failure) {
                Log.e("ScoreEngraverProbe", "FAIL", failure);
            }
        }).start();
    }

    private void copy(String asset, Path target) throws Exception {
        try (var input = getAssets().open(asset)) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void verify() throws Exception {
        Path directory = getFilesDir().toPath();
        Path font = directory.resolve("Bravura.otf");
        copy("Bravura.otf", font);
        var renderer = new AndroidRenderer(Typeface.createFromFile(font.toFile()));
        String[] names = getAssets().list("scores");
        if (names == null || names.length == 0) throw new AssertionError("No test scores");
        Arrays.sort(names);
        Path inputs = Files.createDirectories(directory.resolve("scores"));
        Path printed = Files.createDirectories(directory.resolve("rendered"));
        StringBuilder fingerprints = new StringBuilder();
        for (String name : names) {
            Path path = inputs.resolve(name);
            copy("scores/" + name, path);
            var score = ScoreFiles.read(path);
            var pages = Layout.pages(score, score.paper());
            fingerprints.append(SmokeScenes.fingerprint(name, score, pages)).append('\n');
            Path pdf = printed.resolve(name + ".pdf");
            try (var output = Files.newOutputStream(pdf)) {
                renderer.pdf(pages, score.paper().spaceMm(), output);
            }
            try (var file = ParcelFileDescriptor.open(pdf.toFile(), ParcelFileDescriptor.MODE_READ_ONLY);
                 var reader = new PdfRenderer(file)) {
                if (reader.getPageCount() != pages.size()) throw new AssertionError("PDF page count: " + name);
                double points = score.paper().spaceMm() * 72 / 25.4;
                for (int i = 0; i < pages.size(); i++) {
                    try (var page = reader.openPage(i)) {
                        var scene = pages.get(i).scene();
                        if (page.getWidth() != Math.round(scene.width() * points)
                                || page.getHeight() != Math.round(scene.height() * points))
                            throw new AssertionError("PDF paper geometry: " + name);
                    }
                }
            }
            var scene = pages.get(0).scene();
            var bitmap = Bitmap.createBitmap((int) Math.ceil(scene.width() * 8), (int) Math.ceil(scene.height() * 8), Bitmap.Config.ARGB_8888);
            try {
                var canvas = new Canvas(bitmap);
                canvas.drawColor(Color.WHITE);
                renderer.draw(canvas, scene, 8);
                try (var output = Files.newOutputStream(printed.resolve(name + ".png"))) {
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new AssertionError("PNG encoding failed");
                }
            } finally {
                bitmap.recycle();
            }
        }
        verifyHorizontalClip(renderer, directory);
        verifyNativeMusicText(renderer, directory);
        verifyNativeTempoNumeric(renderer, directory);
        verifyNativeStaffTextAdvance(renderer, directory);
        verifyEntities(directory);
        Files.write(directory.resolve("fingerprints.txt"), fingerprints.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void verifyHorizontalClip(AndroidRenderer renderer, Path directory) throws Exception {
        var line = new Scene.Line(0, 4, 10, 4, .5);
        var local = new Scene.Clipped(line, java.util.List.of(new Scene.HorizontalClip(1, 3), new Scene.HorizontalClip(7, 9)));
        var scaled = new Scene.Scaled(2, 1, 1.5, java.util.List.of(local));
        var scene = new Scene(20, 12, java.util.List.of(new Scene.Clipped(scaled, 4, 15),
                new Scene.Line(1, 10, 19, 10, .5)), java.util.List.of());
        var bitmap = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888);
        try {
            var canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            renderer.draw(canvas, scene, 10);
            verifyClipBitmap(bitmap);
            Path pdf = directory.resolve("horizontal-clip.pdf");
            try (var output = Files.newOutputStream(pdf)) {
                renderer.pdf(java.util.List.of(new Pagination.Page(0, 0, scene)), 25.4 * 10 / 72, output);
            }
            bitmap.eraseColor(Color.WHITE);
            try (var descriptor = ParcelFileDescriptor.open(pdf.toFile(), ParcelFileDescriptor.MODE_READ_ONLY);
                 var reader = new PdfRenderer(descriptor); var page = reader.openPage(0)) {
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                verifyClipBitmap(bitmap);
            }
        } finally {
            bitmap.recycle();
        }
    }

    private static void verifyClipBitmap(Bitmap bitmap) {
        if (Color.red(bitmap.getPixel(50, 70)) > 30 || Color.red(bitmap.getPixel(140, 70)) > 30
                || Color.red(bitmap.getPixel(100, 70)) < 230 || Color.red(bitmap.getPixel(25, 70)) < 230
                || Color.red(bitmap.getPixel(100, 100)) > 30)
            throw new AssertionError("Disjoint horizontal clip or graphics-state restoration failed");
    }

    private static void verifyNativeMusicText(AndroidRenderer renderer, Path directory) throws Exception {
        // A mixed text cue with a specialty glyph whose musical text baseline differs by two glyph spaces.
        var style = Score.TextStyle.standard(Score.Mark.WORDS);
        var content = new StyledText("i      \ue990").nativeMusic(false);
        var label = new Scene.Label(Score.Mark.WORDS, content, 2, 6, style);
        var dynamic = new StyledText("i      \ue522").nativeMusic(false);
        var dynamicLabel = new Scene.Label(Score.Mark.WORDS, dynamic, 2, 10, style);
        var scene = new Scene(15, 13, java.util.List.of(label, dynamicLabel), java.util.List.of());
        int pixels = 40;
        var bitmap = Bitmap.createBitmap(600, 520, Bitmap.Config.ARGB_8888);
        try {
            var canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            renderer.draw(canvas, scene, pixels);
            verifyNativeGlyphPixels(bitmap, pixels, 0xe990, 6);
            verifyNativeGlyphPixels(bitmap, pixels, 0xe522, 10);
            Path pdf = directory.resolve("native-mixed-glyph.pdf");
            try (var output = Files.newOutputStream(pdf)) {
                renderer.pdf(java.util.List.of(new Pagination.Page(0, 0, scene)), 25.4 * pixels / 72, output);
            }
            bitmap.eraseColor(Color.WHITE);
            try (var descriptor = ParcelFileDescriptor.open(pdf.toFile(), ParcelFileDescriptor.MODE_READ_ONLY);
                 var reader = new PdfRenderer(descriptor); var page = reader.openPage(0)) {
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                verifyNativeGlyphPixels(bitmap, pixels, 0xe990, 6);
                verifyNativeGlyphPixels(bitmap, pixels, 0xe522, 10);
            }
        } finally {
            bitmap.recycle();
        }
    }

    private static void verifyNativeTempoNumeric(AndroidRenderer renderer, Path directory) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<tempoFontFace>Edwin</tempoFontFace><tempoFontSize>12</tempoFontSize><tempoFontStyle>1</tempoFontStyle>"
                + "</Style><Staff id='1'><Measure><voice><Tempo><tempo>2</tempo><followText>1</followText>"
                + "<text><sym>metNoteQuarterUp</sym> = 120</text></Tempo>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                + "</voice></Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var tempo = Scene.leaves(Layout.pages(score, score.paper()).get(0).scene().ink())
                .filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(label -> label.mark() == Score.Mark.TEMPO).findFirst().orElseThrow();
        var label = new Scene.Label(tempo.mark(), tempo.content(), 2, 6, tempo.style());
        var scene = new Scene(15, 10, java.util.List.of(label), java.util.List.of());
        int pixels = 40;
        var bitmap = Bitmap.createBitmap(15 * pixels, 10 * pixels, Bitmap.Config.ARGB_8888);
        try {
            var canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            renderer.draw(canvas, scene, pixels);
            verifySourceTextInk(bitmap, pixels, 7.973, "numeric source tempo");
            Path pdf = directory.resolve("native-numeric-tempo.pdf");
            try (var output = Files.newOutputStream(pdf)) {
                renderer.pdf(java.util.List.of(new Pagination.Page(0, 0, scene)), 25.4 * pixels / 72, output);
            }
            bitmap.eraseColor(Color.WHITE);
            try (var descriptor = ParcelFileDescriptor.open(pdf.toFile(), ParcelFileDescriptor.MODE_READ_ONLY);
                 var reader = new PdfRenderer(descriptor); var page = reader.openPage(0)) {
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                verifySourceTextInk(bitmap, pixels, 7.973, "numeric source tempo");
            }
        } finally {
            bitmap.recycle();
        }
    }

    private static void verifyNativeStaffTextAdvance(AndroidRenderer renderer, Path directory) throws Exception {
        double[] widths = {15.903, 17.294, 15.678};
        int pixels = 40;
        for (int flags = 0; flags < widths.length; flags++) {
            String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                    + "<staffTextFontFace>Edwin</staffTextFontFace><staffTextFontSize>12</staffTextFontSize>"
                    + "<staffTextFontStyle>" + flags + "</staffTextFontStyle></Style><Staff id='1'><Measure><voice>"
                    + "<StaffText><text>3:15   Brightly</text></StaffText>"
                    + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                    + "</voice></Measure></Staff></Score></museScore>";
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
            var annotation = Scene.leaves(Layout.pages(score, score.paper()).get(0).scene().ink())
                    .filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(label -> label.mark() == Score.Mark.WORDS).findFirst().orElseThrow();
            var label = new Scene.Label(annotation.mark(), annotation.content(), 2, 6, annotation.style());
            var scene = new Scene(25, 10, java.util.List.of(label), java.util.List.of());
            var bitmap = Bitmap.createBitmap(25 * pixels, 10 * pixels, Bitmap.Config.ARGB_8888);
            try {
                var canvas = new Canvas(bitmap);
                canvas.drawColor(Color.WHITE);
                renderer.draw(canvas, scene, pixels);
                verifySourceTextInk(bitmap, pixels, widths[flags], "native staff text flags=" + flags);
                Path pdf = directory.resolve("native-staff-text-" + flags + ".pdf");
                try (var output = Files.newOutputStream(pdf)) {
                    renderer.pdf(java.util.List.of(new Pagination.Page(0, 0, scene)), 25.4 * pixels / 72, output);
                }
                bitmap.eraseColor(Color.WHITE);
                try (var descriptor = ParcelFileDescriptor.open(pdf.toFile(), ParcelFileDescriptor.MODE_READ_ONLY);
                     var reader = new PdfRenderer(descriptor); var page = reader.openPage(0)) {
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    verifySourceTextInk(bitmap, pixels, widths[flags], "native staff text flags=" + flags);
                }
            } finally {
                bitmap.recycle();
            }
        }
    }
    private static void verifySourceTextInk(Bitmap bitmap, int pixels, double expectedWidth, String label) {
        int left = bitmap.getWidth(), right = 0;
        for (int y = 0; y < bitmap.getHeight(); y++) for (int x = 0; x < bitmap.getWidth(); x++) {
            if (Color.red(bitmap.getPixel(x, y)) > 160) continue;
            left = Math.min(left, x);
            right = Math.max(right, x);
        }
        double width = (right - left + 1) / (double) pixels;
        if (Math.abs(width - expectedWidth) > .40)
            throw new AssertionError(label + " optical width: " + width);
        Log.i("ScoreEngraverProbe", label + " optical width=" + width);
    }

    private static void verifyNativeGlyphPixels(Bitmap bitmap, int pixels, int code, int baseline) {
        int left = bitmap.getWidth(), right = 0, upper = bitmap.getHeight(), lower = 0;
        for (int y = (baseline - 3) * pixels; y < (baseline + 1) * pixels; y++) for (int x = 3 * pixels; x < 10 * pixels; x++) {
            if (Color.red(bitmap.getPixel(x, y)) > 160) continue;
            left = Math.min(left, x);
            right = Math.max(right, x);
            upper = Math.min(upper, y);
            lower = Math.max(lower, y);
        }
        var glyph = NativeTextSymbol.inline(code, false);
        double expectedTop = baseline - glyph.rise(), expectedBottom = baseline + glyph.drop();
        if (Math.abs((upper + .5) / pixels - expectedTop) > .1 || Math.abs((lower + .5) / pixels - expectedBottom) > .1
                || Math.abs((right - left + 1) / (double) pixels - glyph.width()) > .1)
            throw new AssertionError("Native mixed glyph optical scale or fallback baseline: "
                    + left + "," + upper + " to " + right + "," + lower);
    }

    private static void verifyEntities(Path directory) throws Exception {
        try (var input = new ByteArrayInputStream("<root><empty/></root>".getBytes(StandardCharsets.UTF_8))) {
            var root = Xml.parse(input);
            if (!Xml.text(root, "empty", "absent").isEmpty() || !Xml.text(root, "missing", "absent").equals("absent"))
                throw new AssertionError("Empty XML values must retain their desktop semantics");
        }
        String sentinel = "EXTERNAL_ENTITY_MUST_NOT_APPEAR";
        Path local = directory.resolve("entity.txt");
        Files.write(local, sentinel.getBytes(StandardCharsets.UTF_8));
        String[] attacks = {
                "<!DOCTYPE root [<!ENTITY external SYSTEM '" + local.toUri() + "'>]><root>&external;</root>",
                "<!DOCTYPE root [<!ENTITY internal '" + sentinel + "'>]><root>&internal;</root>"
        };
        for (String attack : attacks) {
            try (var input = new ByteArrayInputStream(attack.getBytes(StandardCharsets.UTF_8))) {
                var root = Xml.parse(input);
                String content = root.getTextContent();
                if (content != null && content.contains(sentinel)) throw new AssertionError("XML expanded an entity");
            } catch (SAXException blocked) {
                // Rejecting the entity is also a valid parser response.
            }
        }
    }
}

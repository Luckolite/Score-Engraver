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
        verifyEntities(directory);
        Files.write(directory.resolve("fingerprints.txt"), fingerprints.toString().getBytes(StandardCharsets.UTF_8));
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

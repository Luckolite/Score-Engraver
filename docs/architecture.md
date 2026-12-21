# Working on Score Engraver

[Guide](README.md) · [Notation](notation.md) · [Verification](verification.md) · [Contributing](../CONTRIBUTING.md)

Run `python tools/check.py` from the repository root with Python 3.10+ and
JDK 17 or newer. The script uses `JAVA_HOME` when set, otherwise it looks
on PATH. It compiles into a fresh temporary directory with Java 17 APIs and
warnings treated as errors, runs the Java regression suite, checks every
bundled score in continuous and page layouts, and runs the Python geometry
tests. To include the print backend, supply `--font path/to/Bravura.otf`.

The engine itself needs only Java. See the [guide](README.md#run-locally)
for direct Java commands and the [API](README.md#java-api) for embedding.
To run a single audit, [compile the test tools](verification.md#build-the-test-tools) first.

## Android rendering

The native Android backend lives in [android/src](../android/src/). Compile it
with the regular engine sources, excluding the desktop-only `Main.java`,
`Pdf.java`, `PdfDrawing.java` and `PdfText.java`. Provide the same SMuFL font
as an Android `Typeface`. Place `Bravura.otf` in the app’s assets directory.

This example takes a parsed score, draws its first page and writes the full PDF.
The caller supplies the Canvas and owns the output stream.

```java
import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Typeface;
import java.io.IOException;
import java.io.OutputStream;
import org.scoreengraver.AndroidRenderer;
import org.scoreengraver.Layout;
import org.scoreengraver.Score;

final class ScorePreview {
    static void render(Score score, AssetManager assets, Canvas canvas,
                       OutputStream output) throws IOException {
        var font = Typeface.createFromAsset(assets, "Bravura.otf");
        var renderer = new AndroidRenderer(font);
        var pages = Layout.pages(score, score.paper());
        if (!pages.isEmpty()) {
            var scene = pages.get(0).scene();
            renderer.draw(canvas, scene, canvas.getWidth() / scene.width());
            renderer.pdf(pages, score.paper().spaceMm(), output);
        }
    }
}
```

The scale is in canvas units per staff space. Fitting the width can leave the bottom
of a tall page outside the viewport. To fit the entire page, use the smaller of
the width and height ratios on a nonempty Canvas. In a view, cache the typeface
and page layout and export the PDF separately from the draw callback.

[`AndroidRenderer`](../android/src/org/scoreengraver/AndroidRenderer.java) reuses `Drawing` for native Canvas paths, music outlines,
styled text and images. Its PDF pages use the physical paper size rounded to
points, as required by Android's PDF API. The layout and event coordinates
are shared with SVG and the desktop PDF backend.

The Android backend supports API 26 and later, with Java 17 language
features transformed by D8 and a small compatibility layer for Java library
operations. The 66 bundled examples and two generated compressed-score fixtures pass on
Android 8 (API 26) and Android 15 (API 35). Run the smoke suite against an isolated API 26+ emulator with the
Android SDK 35 platform, recent build tools, a JDK 17+ and a SMuFL font.

Start the test emulator first. Replace the SDK path, ADB server port and emulator serial below
with those for the running test session. The script installs and starts a test app.

```sh
python tools/check_android.py --sdk /path/to/Android/Sdk --font Bravura.otf --port 5064 --serial emulator-5564
```

The test app compares native and JDK SVG scene fingerprints, verifies the
page count and dimensions through Android's PDF reader, and renders every
bundled score to a Canvas bitmap. The two generated archive fixtures exercise
the MSCZ and MXL readers. It also checks that the Android XML parser
does not expand internal or external entities. The test app has no external
service or network permission. Artifacts and fingerprints go to
`build/android-check` by default.

## Follow a score through the engine

All classes below live in [org.scoreengraver](../src/org/scoreengraver/).
The package keeps the layout helpers internal while sharing the same score
and drawing types across file formats.

| Stage | Start here | Responsibility |
| --- | --- | --- |
| Read | `ScoreFiles.read`, `Xml` | Detect archives and dispatch by XML root. |
| Normalize | `MusicXml`, `Timewise`, `MuseScore`, `NativeNotes` | Interpret source conventions. Native pitch spelling and note offsets belong in `NativeNotes`. |
| Model | `Score`, `Reflow` | Represent staves, bars, events and exact musical time. Apply requested break and stretch changes before measuring. |
| Measure | `HorizontalLayout.measure`, `Chord`, `Underlay` | Align voices on a common grid and reserve space for symbols, lyrics and signatures. |
| Break and fit | `HorizontalLayout.planSystems`, `justify` | Select line breaks, then fit each chosen line to its width. |
| Compose | `Layout`, `Notation`, `Expressions`, `Skyline` | Place staves, draw symbols, resolve collisions and record playback anchors. |
| Paginate | `Layout.prepare`, `Pagination`, `TurnWindows` | Fit complete systems to paper, accounting for margins, available height and requested turn preferences. |
| Render | `Scene`, `Drawing`, `Svg`, `Pdf` | Translate device-independent ink into output commands. |

## Keep layout changes local

* A column combines an onset and a grace index. Use the same ordering for
  chord placement, underlay and slur endpoints. Simultaneous attacks on
  different staves share a column.
* Keep glyph bearings fixed when stretching rhythmic gaps. Reserve space
  during measurement for any new symbol that affects line width. Drawing
  the symbol later cannot change a break that has already been chosen.
* A measured grid belongs to one layout pass. Compact spacing and final
  justification can change offsets. Start a fresh pass for a different
  width or page adjustment.
* Scene coordinates use staff spaces. Preserve the connection between
  printed heads and anchors when translating or scaling a staff. Compare
  the scene first if a defect appears in both output formats.

## Add a regression

Use the [test package](../test/org/scoreengraver/) and the smallest input
that exercises the behavior. `TestScores.parse` wraps MusicXML measures in a
single part. `TestScores.nativeScore` accepts a complete native XML string.
Place the assertion beside related cases, such as `SystemSpacingTest` for a
line break or `SignatureLayoutTest` for a courtesy clef. Call a new suite
from `Regression.main`. For a reusable score, add an original example under
`examples/` and check its intended geometry in a focused test.

`Corpus` uses `Regression.verify` and `verifyPages` for general invariants.
When `tools/check.py` runs it, input numbers follow the sorted filenames in `examples/`. Passing those checks alone does not establish visual equivalence.

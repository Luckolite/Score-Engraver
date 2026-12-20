# Working on Score Engraver

Run `python tools/check.py` from the repository root with Python 3.10+ and
JDK 17 or newer. The script uses `JAVA_HOME` when set, otherwise it looks
on PATH. It compiles into a fresh temporary directory with Java 17 APIs and
warnings treated as errors, runs the Java regression suite, checks every
bundled score in continuous and page layouts, and runs the Python geometry
tests. To include the print backend, supply `--font path/to/Bravura.otf`.

The engine itself needs only Java. See the [guide](README.md#run-locally)
for direct Java commands and the [API](README.md#java-api) for embedding.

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
It reports ordinal input numbers in sorted example order when run through
the script. Passing those checks alone does not establish visual equivalence.

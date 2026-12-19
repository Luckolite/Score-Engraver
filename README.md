# Score Engraver

An independent, offline music engraving engine in Java 17. Early development.
The source is licensed under Apache-2.0. No external engraving runtime is required.

## Run locally

From the repository root in PowerShell with JDK 17 or newer:

```powershell
javac --release 17 -d build (Get-ChildItem src,test -Recurse -Filter *.java)
java -cp build org.scoreengraver.Regression
java -cp build org.scoreengraver.Main input.musicxml Bravura.otf build/score.svg
```

Supply a local [Bravura](https://github.com/steinbergmedia/bravura) font.
The SVG embeds the supplied font. Keep the font's license and copyright notice
with distributed copies. No fonts or third-party scores are included here.

## Design

* MusicXml imports partwise measures into Score. Time uses rational quarter notes.
* Layout shares horizontal positions across staves and respects requested system starts.
* Notation draws staff-relative symbols and groups beams by voice.
* Scene stores vector primitives and anchors indexed by staff, measure and event.
* Svg serializes a scene without depending on the input format.

Regression accepts additional trusted local MusicXML paths to check event coverage,
anchor bounds and rhythmic alignment. Keep private scores and renders outside Git.

## Coverage

The prototype produces a continuous SVG. It supports conventional G, F and C
clefs, basic signatures, notes, chords, rests, grace spacing, ledger lines,
selected articulations and explicit or inferred beams. Unsupported markings can
currently be omitted. Use trusted input only. Do not use for performance editions yet.

Remaining work includes MuseScore and compressed imports, changes within measures,
accidental state, voice collision handling, spanners, lyrics, expressions, tuplets,
percussion, tablature, adaptive vertical layout, page breaking, PDF and Android
rendering. Parity requires both structural checks and visual comparison with
MuseScore and reference_renderer on representative scores.

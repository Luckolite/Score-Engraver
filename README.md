<h1 align="center"><a href="docs/gallery/README.md#violin"><img src="docs/gallery/masthead-readme.png" width="100%" alt="Score Engraver"></a></h1>

<p align="center">
  <strong>Turn MusicXML and MuseScore files into printable sheet music.</strong><br>
  Export SVG and PDF offline, or track each note during playback with Java.
</p>

<p align="center">
  <a href="#install--use">Quick start</a> ·
  <a href="docs/gallery/README.md">Score gallery</a> ·
  <a href="#integration-and-score-model">Java API</a> ·
  <a href="docs/architecture.md#android-rendering">Android</a> ·
  <a href="#benchmarks">Benchmarks</a> ·
  <a href="CONTRIBUTING.md">Contribute</a>
</p>

<p align="center">
  <a href="docs/gallery/README.md#piano"><img src="docs/gallery/cross-staff-readme.png" width="32%" alt="Piano • Cross-staff beams"></a>
  <a href="docs/gallery/README.md#voice"><img src="docs/gallery/verses-readme.png" width="32%" alt="Voice • Lyrics and guitar diagrams"></a>
  <a href="docs/gallery/README.md#drums"><img src="docs/gallery/backbeat-readme.png" width="32%" alt="Drums • Hi-hat, kick and snare"></a>
</p>

## Install & Use

**1. Compile with JDK 17 or later.** Run these commands in PowerShell, macOS Terminal or a Linux shell.

```sh
git clone https://github.com/Luckolite/Score-Engraver.git
cd Score-Engraver
javac --release 17 -encoding UTF-8 -sourcepath src -d build src/org/scoreengraver/Main.java
```

**2. Add a music font.** [Download Bravura.otf](https://raw.githubusercontent.com/steinbergmedia/bravura/master/redist/otf/Bravura.otf)
and put it in the repository root, or substitute the path to your copy.

**3. Render [*Lines in D minor*](examples/phrases.musicxml).** The opening four bars appear in the banner.

```sh
java -cp build org.scoreengraver.Main examples/phrases.musicxml Bravura.otf build/score.svg
java -cp build org.scoreengraver.Main examples/phrases.musicxml Bravura.otf build/score.pdf
```

Open `build/score.svg` in your browser or `build/score.pdf` in a PDF reader.

Try [a transposing clarinet](examples/clarinet.musicxml), [a guitar bend](examples/bends.mscx)
or your own trusted score.

> Score Engraver is in early development. Check for missing markings before printing.

<details>
<summary>Command-line options for staff size, spacing, staves and turns</summary>

| Argument | What it sets |
| --- | --- |
| `examples/phrases.musicxml` | Input score, plain or compressed |
| `Bravura.otf` | Music font for SVG embedding or PDF outlines |
| `build/score.svg` | Output file or base name for numbered pages |
| `--pages` | Export one SVG per page |
| `--reflow=pages` or `--reflow=all` | Recalculate [page turns or the entire layout](docs/README.md#reflow) |
| `--reset-stretch` | Ignore manual measure stretch values for this rendering |
| `--last-system=mode` | Choose [final system width](docs/README.md#final-system-width) for SVG or PDF |
| `--staff-mm=7` or `--fit-staff-mm=6.5` | Set [staff height](docs/README.md#staff-height) or fit written turns down to a minimum for PDF and paged SVG |
| `--staves=mode` | Choose [which staves to show](docs/README.md#empty-staves) on each system |
| `--turns=rests` | Prefer [page turns during rests](docs/README.md#page-turns) for PDF or paged SVG |
| `--fill=mode` | Choose [vertical spacing](docs/README.md#page-fill) for PDF or paged SVG |
| `build/score.pdf` | Use a PDF filename for a single print document |

### Optional paged SVG preview

```sh
java -cp build org.scoreengraver.Main examples/phrases.musicxml Bravura.otf build/page.svg --pages
```

| Layout | What it does |
| --- | --- |
| Continuous (default) | Writes a single SVG with all systems. |
| `--pages` | Writes `page-1.svg`, `page-2.svg` and so on, preserving explicit page breaks. |

The page planner uses US Letter defaults for missing paper dimensions. Use a fresh output prefix for each edition. Keep the font license and copyright notice with distributed copies.

[API and output details](docs/README.md#java-api) · [Build and test instructions](docs/README.md#run-locally)

</details>

## Integration and score model

Building a score reader? Each event has an anchor that connects a staff, measure and event index
to a position on the page. Use it to place a cursor or highlight a note. Anchors follow written
order, so your player decides when to revisit a repeat.

```java
import java.nio.file.Path;
import org.scoreengraver.Layout;
import org.scoreengraver.ScoreFiles;

var score = ScoreFiles.read(Path.of("examples/phrases.musicxml"));
var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
var first = scene.anchors().get(0);
System.out.printf("First note at (%.2f, %.2f) staff spaces%n", first.headX(), first.y());
```

Try the snippet in `jshell --class-path build` after compiling above.
See the [Java guide](docs/README.md#java-api) for paged output and [Score Reader](https://github.com/Luckolite/Score-Reader) for a related project.

The optional [Android renderer](docs/architecture.md#android-rendering) uses the same layout and drawing code for native Canvas and vector PDF output. Its Android 8 (API 26) and Android 15 (API 35) smoke suites match all 66 bundled example scenes and generated MSCZ/MXL fixtures with the JDK.

## What it supports

Open **MusicXML**, **MXL**, **MSCX** or **MSCZ** files. Choose a section to see examples and layout options.

<details>
<summary>Piano, violin &amp; ensembles</summary>

- **Parts and staves** — Read partwise and [timewise MusicXML](examples/timewise.musicxml). Align simultaneous notes across a piano grand staff or an ensemble. Keep instrument names, braces and brackets with their parts, including [reduced-size staves](examples/small-staff.musicxml). Follow MuseScore’s setting, preserve MusicXML [cutaway staves](examples/cutaway.musicxml) or [hide silent staves](examples/relay.musicxml) to save space.
- **[Cross-staff beams](examples/cross-staff.musicxml)** — Connect notes between piano staves with sloped beams, secondary beams and hooks, including [unequal staff sizes](examples/mixed-cross.musicxml), independent cross-staff beam groups, tuplets and intervening rests.
- **[Drum kit](examples/backbeat.musicxml)** — Place unpitched notes, cymbal crosses and open hi-hats using MusicXML display positions or MuseScore drum maps.
- **Instrument changes** — Follow pitched instruments and drum kit changes across voices and staves in MuseScore, including hidden changes, updated system labels and concert-pitch display.
- **[Pitch and rhythm](examples/changes.musicxml)** — Place chords, rests, accidentals, [cue notes](examples/cue-notes.musicxml), grace notes, [beams over rests](examples/beamed-rests.musicxml) and [feathered beams](examples/feathered-beams.musicxml) around changes in clef, key and meter, including [mixed denominators](examples/composite-meter.musicxml).
- **[Accidentals](examples/accidentals.musicxml)** — Keep reminders in parentheses or brackets, space stacked signs beside chords and follow ties across barlines.
- **[Unisons in two voices](examples/unisons.musicxml)** — Share a head for matching notes and separate conflicting spellings such as F and F♯ at the same beat.
- **[Microtones](examples/microtones.musicxml)** — Print quarter tones, arrow accidentals, Turkish comma signs and Persian koron and sori.
- **[Tremolos](examples/tremolos.musicxml)** — Engrave repeated strokes on one chord, alternating strokes between two chords on one staff (including across barlines) or [across staves](examples/cross-tremolos.musicxml), and unmeasured buzz rolls.
- **[Tuplets](examples/tuplets.musicxml)** — Nest groups, slope brackets along beams, keep ratios level and continue groups across page turns.
- **[Phrasing and dynamics](examples/phrases.musicxml)** — Fit tapered slurs around notes and beams, [between voices](examples/voices.musicxml) or [across piano staves](examples/hands.musicxml). Preserve [dotted and dashed curves](examples/threads.musicxml) and custom slur widths and shapes from [MuseScore](examples/manual-slur.mscx) or [MusicXML](examples/xml-slur-coordinates.musicxml). Fit returning ties between the opening symbols and the first note. Keep tie weights independent of slurs. Carry ties, hairpins and octave lines across systems. Keep enclosures around single and compound dynamic markings.
- **[Clefs](examples/clef-registers.musicxml)** — Read octave and double-octave signs, French violin, baritone and sub-bass clefs, plus native historical and compound clef signs. Print additional MusicXML clefs without changing the pitches that follow.
- **[Key changes](examples/key-changes.musicxml)** — Place cancellation naturals before or after a new key or ahead of its barline. Combine sharps and flats in a [custom key](examples/custom-keys.musicxml).
- **[Interchangeable meters](examples/dual-meters.musicxml)** — Set two signatures side by side, in brackets or parentheses, or with an equals sign, hyphen or slash.
- **[Direction brackets](examples/bracket-lines.musicxml)** — Carry overlapping instructions across systems with hooks, arrows and solid, dotted, dashed or wavy lines.
- **[Pedal Study](examples/pedal-study.musicxml)** — Follow damper and sostenuto signs, retakes, release stars and interrupted lines. Preserve [custom pedal hooks](examples/pedal-hooks.mscx).
- **[Pedals, trills and text lines](examples/echoes.musicxml)** — Draw pedal changes, extend trills over their final note and continue instructions across page turns.
- **[Metronome marks](examples/tempo.musicxml)** — Print dotted beats, parenthesized tempos and changes of pulse with a note value on each side of the equals sign.
- **[Rehearsal marks](examples/rehearsals.musicxml)** — Frame rehearsal letters and staff instructions with all 15 MusicXML enclosure choices. Keep MuseScore frame overrides and unboxed labels.
- **System-scoped markings** — Honor MusicXML local, top-staff and duplicated system placement for chord names, text, hairpins, octave brackets, pedal and dashed lines, and repeat endings. Continue open spans when the first visible staff changes, while keeping octave displacement on its source voice.
- **[Swing and metric modulation](examples/swing.musicxml)** — Show beamed rhythms, nested tuplet brackets, ties and arrows without adding playback events. Long equations wrap between independent beats.
- **Staff directions** — Keep line breaks, bold and italic phrases and changes of size within a single instruction.
- **[Instrument techniques](examples/techniques.musicxml)** — Read tonguing, brass mutes, wind fingerings, handbell signs and organ pedal marks.
- **[Instrument directions](examples/instrument-directions.musicxml)** — Draw harp pedal diagrams, accordion registers, damping signs and string mutes.
- **[Percussion](examples/percussion.musicxml)** — Show instrument, mallet and playing position symbols. Spell out combinations without a matching glyph.
- **[Jazz inflections](examples/inflections.musicxml)** — Shape scoops, plops, doits and falloffs with straight, curved or wavy lines.
- **Playing technique** — Show fingerings, [ornament accidentals](examples/ornament-accidentals.musicxml), bow marks, fermatas, breath marks, caesuras, straight slides, [wavy glissandi and directional rolls](examples/gestures.musicxml). A roll can span both hands.
- **Multi-measure rests** — Draw a counted rest while retaining playback positions for each silent bar.
- **Repeats and endings** — Draw one-, two- and four-bar repeat signs and numbered endings across line and page breaks. Place [segno, coda and return instructions](examples/navigation.musicxml) at their barlines.

</details>

<details>
<summary>Guitar tabs, chord symbols &amp; lyrics</summary>

- **[Tablature](examples/lettered-tab.mscx)** — Show numbers or letters on or between the strings. Keep MuseScore string order, line spacing, stem settings and rest visibility.
- **[Fingerings](examples/fingering.musicxml)** — Read substitutions, alternate fingers, plucking directions and circled string numbers.
- **[Performance signs](examples/string-techniques.musicxml)** — Place harmonics, bow marks, snap pizzicato and thumb position above or below notes.
- **[String techniques](examples/strings.musicxml)** — Draw MusicXML hammer-ons and pull-offs, open strings, bends, pre-bends and releases. Read native MuseScore bend points and timed tremolo-bar curves.
- **[Guitar bends](examples/bends.mscx)** — Follow MuseScore bends through partial and full releases on tablature and standard staves.
- **[Figured bass](examples/continuo.musicxml)** — Stack figures above or below the bass, including changes during held notes.
- **[Functional harmony](examples/functional-harmony.musicxml)** — Read secondary dominants and stacked inversion figures alongside Roman numerals. Follow [number charts and local keys](examples/number-chart.musicxml).
- **[Chord symbols](examples/chord-symbols.musicxml)** — Place chord names, extensions, [stacked degrees](examples/stacked-degrees.musicxml) and inversions above the music. Preserve native stacked modifiers, adjustable jazz typography, staggered or scaled bass notes, and polychords with adjustable dividers.
- **[Chord diagrams](examples/frames.musicxml)** — Draw vertical or horizontal grids with open and muted strings, custom position labels on either side, fingerings and barres. Keep native dot shapes, spacing and scale, and honor MusicXML grid width and height.
- **[Lyrics](examples/verses.musicxml)** — Space each verse independently, center styled syllables on notes and carry hyphens and sustained syllables across page turns.

[Notation coverage and limitations](docs/README.md#coverage-and-limitations)

</details>

<details>
<summary>Page layout &amp; export</summary>

**Choose a scrolling score or print pages.** Both layouts keep event coordinates for highlighting the music.
[MuseScore text frames](examples/sections.mscx) keep section headings with the following music and support [independent cover, interlude and closing pages](examples/frame-pages.mscx).

| Format | What you can do |
| --- | --- |
| **Continuous SVG** | View a whole score in a browser or a scrolling reader. |
| **[Paged SVG](#optional-paged-svg-preview)** | Print individual pages using the paper size and margins from the score. |
| **[Vector PDF](docs/README.md#vector-pdf)** | Print outlined notation and search or copy titles, lyrics, chord names and directions. |
| **Java scene** | Draw vector primitives and match each event to its staff, measure and position. |

</details>

## Benchmarks

A local replay checked **184 scores** and **160,365 event anchors**. All 4,393 written system breaks were preserved.
At default settings, all 497 written page turns were preserved and additional turns were inserted in 18 scores to respect readable spacing. [Staff fitting](docs/README.md#staff-height) is available for compact editions.

<details>
<summary>See all results, differences and comparison limits</summary>

| Check | Result | What it measures |
| --- | --- | --- |
| Score replay | 184/184 passed | Import, event coverage, bounds and page continuity |
| Written system breaks | 175/181 scores matched | All 4,393 breaks preserved, with 50 additional systems across six scores |
| Written page turns | 150/168 scores matched | All 497 turns preserved, with 34 additional turns across 18 scores |
| Written turns with [fitted staff height](docs/README.md#staff-height) | 161/168 scores matched | All 497 turns preserved, with 13 additional turns using `--staves=fit --fit-staff-mm=6.5` |
| Written turns with [empty staves hidden](docs/README.md#empty-staves) | 151/168 scores matched | All 497 turns preserved, with 24 additional turns across 17 scores using `--staves=fit` |
| Spans across systems | 184/184 scores checked | Fragment counts for complete slurs, ties, slides, hairpins and octave lines. One final tie is a let-ring mark |
| Slur geometry | 4,308/4,308 passed | Outline shape, arch height and clearance from noteheads, stems and beams |
| MuseScore slur shape | 3,931 paired curves | Mean absolute arch-height error 0.091 staff spaces across comparable curves on 696 pages. 120 curves in each output are unpaired |
| Tie geometry | 4,739/4,739 passed | Same curve checks plus proximity to dots, accidentals and staff lines |
| MuseScore tie shape | 4,305 paired curves | Mean absolute arch-height error 0.045 staff spaces across comparable curves on 696 pages. 33 curves in each output are unpaired |
| Polyphonic clearance | 660 generated scores and 184 library scores | Zero actionable collisions in the measured note, rest, stem and beam geometry, including mixed subdivisions, cross-staff beams and independent grace notes |
| Curve-to-curve clearance | 9,047 original and 9,063 reflow curves | Zero detected outline intersections |
| Vector PDF | 184/184 parsed | Page count and paper dimensions across 736 pages |
| Android renderer | 68/68 fixtures matched | 66 examples plus MSCZ and MXL archives; identical desktop scenes, native Canvas and PDF checks across 71 pages and 1,080 anchors on Android API 26 and 35 |
| MuseScore across the library | 182/184 files matched | Total counts of checked symbols across 748 reference pages |
| MuseScore accidentals | 184/184 scores matched | Note accidental counts across the library, excluding key signatures |
| MuseScore page layout | 173/184 files matched | Page count and checked symbol counts on every page |
| Syncopated passages | 96/96 pages matched | Per-page symbol counts against MuseScore across 15 files, including paired editions |
| Lyric spacing | 3,729 syllables checked | No overlap between neighboring syllables in the same verse across 96 pages in Chrome and the local PDF font |
| Vocal score | 7/7 pages matched | Per-page symbol counts against MuseScore |
| MuseScore noteheads | 140,716/140,716 matched | Counts by staff row, height and size class in 164 comparable files |
| MuseScore horizontal placement | 0.2268% mean absolute difference, 0.1379% median | Measured as a fraction of staff width across 140,716 matched heads |
| MuseScore staff placement | 0.456 staff spaces mean absolute difference, 0.148 median | 7,091 staff rows across 163 aligned scores, including the revised ensemble editions |
| MuseScore note order | 180/180 comparable files matched | 144,376 noteheads across line and page breaks. Four files were untraced |

Two scores differ in overall symbol counts. MuseScore's MusicXML import
omits four grace-note slides in one file. Score Engraver keeps all 33.
In the other, two notes in a chord specify the same fermata. MuseScore
exports two identical paths at the same position. Score Engraver draws
one sign. The comparison counts both reference paths.

All 164 files with comparable staff rows matched every notehead by row,
written height and size class. Page alignment and row counts matched in 163
files. Reading ledger lines in the reference SVG also resolves ambiguous
head positions between neighboring staves. Written system and page
boundaries remain intact across the library.
Eight comparison files have additional reference systems. Score Engraver retains
the authored systems and all 3,305 measured event-anchor gaps are at least
2.2 staff spaces.

The row comparison excludes two tablature files and 18 files with different
staff row counts. A separate [sequence check](docs/README.md#verification)
matched all 180 traceable files across line and page breaks.

[Comparison method and limits](docs/README.md#verification)

These checks use private scores. They do not establish visual parity with MuseScore.
[Run the checks on your own scores](docs/README.md#verification)

</details>

## Contributing

Found a collision or a missing symbol? A single measure that reproduces it is a useful contribution.
[Report an engraving problem](https://github.com/Luckolite/Score-Engraver/issues/new/choose), [add a test](CONTRIBUTING.md)
or [explore the layout engine](docs/architecture.md).

## License

Score Engraver is licensed under [Apache-2.0](LICENSE). Music fonts have their own licenses.
Keep the appropriate notices with any fonts you redistribute, including fonts embedded in SVG.

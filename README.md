<h1 align="center"><a href="docs/gallery/README.md#violin"><img src="docs/gallery/masthead-readme.png" width="100%" alt="Score Engraver"></a></h1>

<p align="center">
  <strong>Turn MusicXML and MuseScore files into printable sheet music.</strong><br>
  Export SVG and PDF offline, or track each note during playback with Java.
</p>

<p align="center">
  <a href="#install--use">Quick start</a> ·
  <a href="docs/gallery/README.md">Score gallery</a> ·
  <a href="docs/README.md">Guide</a> ·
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

Open `build/score.svg` in a browser or `build/score.pdf` in a PDF reader.
The SVG command should report **8 measures and 64 anchors**.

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

Use a fresh prefix for each export. The renderer leaves earlier pages on disk if the next edition is shorter.

[Output formats](docs/README.md#output-formats) · [Build and test instructions](docs/verification.md)

</details>

## Integration and score model

Each anchor connects a staff, measure and event index to a position on the page. Use it to place a cursor or highlight a note. Anchors follow written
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

After compiling, start `jshell --class-path build` from the repository root and paste the snippet.
If your Java installation omits JShell, use the [standalone Java example](docs/README.md#java-api).
See the [Java guide](docs/README.md#java-api) for paged output and [Score Reader](https://github.com/Luckolite/Score-Reader) for a related project.

The [Android renderer](docs/architecture.md#android-rendering) shares the same layout and drawing code.
Use it to draw a scene on a Canvas or export a vector PDF on API 26 and later.

## What it supports

Open **MusicXML**, **MXL**, **MSCX** or **MSCZ** files. Choose a section below or browse the [notation reference](docs/notation.md).

<details>
<summary>Piano, violin &amp; ensembles</summary>

- **Parts and staves** — Read partwise and [timewise MusicXML](examples/timewise.musicxml). Align simultaneous notes across a piano grand staff or an ensemble. Keep instrument names, braces and brackets with their parts, including [reduced-size staves](examples/small-staff.musicxml). Follow MuseScore’s setting, preserve MusicXML [cutaway staves](examples/cutaway.musicxml) with [changes inside measures](examples/timed-cutaway.musicxml), [vary the staff line count](examples/timed-staff-lines.musicxml) or [hide silent staves](examples/relay.musicxml) to save space.
- **[Cross-staff beams](examples/cross-staff.musicxml)** — Connect notes between piano staves with sloped beams, secondary beams and hooks, including [unequal staff sizes](examples/mixed-cross.musicxml), independent cross-staff beam groups, tuplets and intervening rests.
- **[Changing staff size](examples/timed-staff-size.musicxml)** retains written size changes within a measure, including beams across different sizes and synchronized ensemble columns.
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
- **[Instrument directions](examples/instrument-directions.musicxml)** — Draw harp pedal diagrams, accordion registers, damping signs, string mutes and literal SMuFL glyphs.
- **[Percussion](examples/percussion.musicxml)** — Show instrument, mallet and playing position symbols. Spell out combinations without a matching glyph.
- **[Jazz inflections](examples/inflections.musicxml)** — Shape scoops, plops, doits and falloffs with straight, curved or wavy lines.
- **Playing technique** — Show fingerings, [ornament accidentals](examples/ornament-accidentals.musicxml), bow marks, fermatas, breath marks, caesuras, straight slides, [wavy glissandi and directional rolls](examples/gestures.musicxml). A roll can span both hands.
- **Multi-measure rests** — Draw a counted rest while retaining playback positions for each silent bar.
- **Repeats and endings** — Draw one-, two- and four-bar repeat signs and numbered endings across line and page breaks. Place [segno, coda and return instructions](examples/navigation.musicxml) at their written beats or barlines.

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
| **[Paged SVG](docs/README.md#output-formats)** | Print individual pages using the paper size and margins from the score. |
| **[Vector PDF](docs/README.md#vector-pdf)** | Print outlined notation and search or copy titles, lyrics, chord names and directions. |
| **Java scene** | Draw vector primitives and match each event to its staff, measure and position. |

</details>

## Benchmarks

A local replay checked **394,322 event anchors** across **262 scores**. Against MuseScore SVGs,
**252** scores matched the total counts of checked symbols and **244** matched page by page.

All 6,274 written system breaks were preserved.
At default settings, all 886 written page turns were preserved and additional turns were inserted in 43 scores to respect readable spacing. [Staff fitting](docs/README.md#staff-height) is available for compact editions.

<details>
<summary>See all results, differences and comparison limits</summary>

#### Import and pagination

| Check | Result and scope |
| --- | --- |
| Score replay | **262/262 passed**<br>Import, event coverage, bounds and page continuity |
| Written system breaks | **253/259 scores matched**<br>All 6,274 breaks preserved, with 50 additional systems across six scores |
| Written page turns | **203/246 scores matched**<br>All 886 turns preserved, with 120 additional turns across 43 scores |
| Written turns with [fitted staff height](docs/README.md#staff-height) | **236/246 scores matched**<br>All 886 turns preserved, with 16 additional turns using `--staves=fit --fit-staff-mm=6.5` |
| Written turns with [empty staves hidden](docs/README.md#empty-staves) | **226/246 scores matched**<br>All 886 turns preserved, with 27 additional turns across 20 scores using `--staves=fit` |

#### Spans and clearance

| Check | Result and scope |
| --- | --- |
| Spans across systems | **262/262 scores checked**<br>Fragment counts for complete slurs, ties, slides, hairpins and octave lines. One final tie is a let-ring mark |
| Slur geometry | **6,845/6,845 passed**<br>Outline shape, arch height and clearance from noteheads, stems and beams |
| MuseScore slur shape | **6,523 paired curves**<br>Mean absolute arch-height error 0.084 staff spaces across comparable curves on 1,248 pages; 0.162 spaces for 211 phrases spanning 40 or more spaces. 57 curves in each output are initially unpaired |
| Tie geometry | **13,735/13,735 passed**<br>Same curve checks plus proximity to dots, accidentals and staff lines |
| MuseScore tie shape | **13,226 paired curves**<br>Mean absolute arch-height error 0.046 staff spaces across comparable curves on 1,248 pages. 46 curves in each output are initially unpaired |
| Curve direction | **19,852/19,852 comparable curves matched sides**<br>19,749 strict pairs and 103 approximate pairs from the broader direction audit |
| Polyphonic clearance | **976 generated scores and 262 library scores**<br>No detected collisions in measured rhythmic, articulation, tuplet or slur outlines. The [audit](docs/verification.md#generated-scores) reports shared stems separately |
| Curve-to-curve clearance | **20,580 original and 20,324 reflow curves**<br>Zero detected outline intersections |
| Timed cutaway staves | **143 targeted controls**<br>16 scaled/paginated cases, 60 newly isolated flag cases, 4 cross-staff beam visibility cases and 63 additional mixed-voice and cross-staff flag cases passed. Written attack anchors remain available for playback |
| Timed line profiles and hidden spacing | **9 line-profile and 5 note-spacing controls passed**<br>Mid-measure line changes, explicit forward timing, hidden note spacing and printed overrides preserve authored attacks |
| Timed staff magnification | **36 generated polyphonic scores, zero collisions**<br>Direct controls check mixed-size beams, cross-staff curves, tablature, lyrics, rests, signatures and direction geometry |

#### PDF and Android

| Check | Result and scope |
| --- | --- |
| Vector PDF | **262/262 parsed**<br>Page count and paper dimensions across 1,289 pages |
| Native running text | **1,027 captioned pages, zero ink overlaps**<br>Actual header and footer outlines checked against notation |
| Android renderer | **71/71 fixtures matched**<br>69 examples plus MSCZ and MXL archives. Desktop and Android scenes matched. Canvas and PDF checks covered 74 pages and 1,111 anchors on Android API 26 and 35; 40 additional notation, framing, tablature and layout fixtures passed on both |

#### Symbol counts and lyrics

| Check | Result and scope |
| --- | --- |
| MuseScore across the library | **252/262 files matched**<br>Total counts of checked symbols across 1,301 reference pages |
| MuseScore accidentals | **262/262 scores matched**<br>Note accidental counts across the library, excluding key signatures |
| MuseScore page layout | **244/262 files matched**<br>Page count and checked symbol counts on every page |
| Syncopated passages | **96/96 pages matched**<br>Per-page symbol counts against MuseScore across 15 files, including paired editions |
| Lyric spacing | **8,109 syllables checked**<br>No overlap between neighboring syllables in the same verse across 171 pages in Chrome and the local PDF font |
| Measure-number clearance | **6,356/6,356 labels clear**<br>Zero detected intersections, including opening bracket hooks |
| Staff text clearance | **4,892/4,892 labels clear**<br>Directions, tempo marks, expressions, rehearsal marks and system text |
| Native staff text width | **0.274 staff spaces mean absolute difference, 0.067 median**<br>2,040 paired labels with supported text styles |
| Chord symbol clearance | **690/690 labels clear**<br>Original and reflowed pages checked against the surrounding notation and page bounds |
| Vocal score | **7/7 pages matched**<br>Per-page symbol counts against MuseScore |

#### Note and staff positions

| Check | Result and scope |
| --- | --- |
| MuseScore noteheads | **321,202/321,202 matched**<br>Counts by staff row, height and size class in 241 comparable files |
| MuseScore horizontal placement | **0.1881% mean absolute difference, 0.1168% median**<br>Measured as a fraction of staff width across 321,202 matched heads |
| MuseScore staff placement | **0.470 staff spaces mean absolute difference, 0.052 median**<br>17,378 staff rows across 240 aligned scores |
| MuseScore stem direction | **243,091/243,091 matched**<br>Pitch-matched shaft pairs on aligned pages, including 131,849 beamed shafts |
| MuseScore beam position | **0.069 staff spaces mean absolute difference, 0.003 median**<br>Center of the beam at the shaft attachment across 131,849 paired shafts |
| MuseScore note order | **260/260 pitched files matched**<br>253,319 noteheads across line and page breaks, plus 77,512 on aligned visible staff rows |
| MuseScore notehead types | **330,831/330,831 matched**<br>Whole, half, filled and cross noteheads in 260 pitched files |
| MuseScore tablature | **1,390/1,390 frets matched**<br>Fret numbers in printed string order across two files |

Ten scores differ in overall symbol counts. One MusicXML file contains 33 grace-note slides,
four of which are absent from the reference export. Another chord specifies a duplicate fermata,
which produces two reference paths and one engraved sign. Three reference imports infer extra
one-measure rest groups, and four generate an additional visual tempo label. One reference adds
two automatic systems and their brackets. The remaining eight page-layout differences reflect
pagination choices. All written system breaks and page turns remain present.

The [geometry check](docs/verification.md#staff-and-notehead-geometry) compared 241 files and
matched all notehead heights and sizes. Of these, 240 also matched page turns. The other 21 files
had different staff row geometry or tablature. A separate sequence check followed notes across
system and page breaks in 230 scores.
The remaining 30 pitched scores matched visible-row sequences. Both tablature files
matched every numeric fret on the corresponding string.
Matching counts and written heights can still hide differences in spacing, rhythm and appearance. One legacy score contains saved manual measure stretch. Fresh reference exports are identical after resetting those values. Resetting them with the engine’s `--reset-stretch` option reduces that score’s maximum horizontal difference from 4.56% to 3.35%.

These results use a private collection. [Run the same checks on your own scores](docs/verification.md).

</details>

## Contributing

Found a collision or a missing symbol? A single measure that reproduces it is a useful contribution.
[Report an engraving problem](https://github.com/Luckolite/Score-Engraver/issues/new/choose), [add a test](CONTRIBUTING.md)
or [explore the layout engine](docs/architecture.md).

## License

Score Engraver is licensed under [Apache-2.0](LICENSE). Music fonts have their own licenses.
Keep the appropriate notices with any fonts you redistribute, including fonts embedded in SVG.

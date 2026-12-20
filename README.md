# Score Engraver — Music Notation Engraving

Turn MusicXML and MuseScore files into **SVG or multipage vector PDF**
with offline music engraving. Score Engraver includes a Java layout engine and
command-line tool, available as **`org.scoreengraver`** (Java package) and
**`org.scoreengraver.Main`** (command-line entry point).

[![Java 17+](https://img.shields.io/badge/Java-17%2B-orange)](#install--use)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue)](https://github.com/Luckolite/Score-Engraver/blob/main/LICENSE)

[Quick start](#install--use) · [Example score](examples/clarinet.musicxml) · [Benchmarks](#benchmarks) · [Score Engraver guide](docs/README.md) · [Java API](docs/README.md#java-api) · [Architecture and tests](docs/architecture.md) · [Source](https://github.com/Luckolite/Score-Engraver/tree/main/src)

**Score Engraver is licensed under Apache-2.0.**
See the [license and notice requirements](LICENSE). The font you supply has its own license.

## What it supports

**MusicXML · MXL · MSCX · MSCZ** &nbsp; → &nbsp; **SVG · PDF · Page layouts · Event coordinates**

<details>
<summary>🎹 &nbsp; Piano, violin &amp; ensembles</summary>

- **Parts and staves** — Read partwise and [timewise MusicXML](examples/timewise.musicxml). Align simultaneous notes across a piano grand staff or an ensemble. Keep instrument names, braces and brackets with their parts, including [reduced-size staves](examples/small-staff.musicxml). Follow MuseScore’s setting, preserve MusicXML [cutaway staves](examples/cutaway.musicxml) or [hide silent staves](examples/relay.musicxml) to save space.
- **[Cross-staff beams](examples/cross-staff.musicxml)** — Connect notes between piano staves with sloped beams, secondary beams and hooks, including [unequal staff sizes](examples/mixed-cross.musicxml).
- **[Drum kit](examples/backbeat.musicxml)** — Place unpitched notes, cymbal crosses and open hi-hats using MusicXML display positions or MuseScore drum maps.
- **Instrument changes** — Follow pitched instruments and drum kit changes across voices and staves in MuseScore, including hidden changes, updated system labels and concert-pitch display.
- **[Pitch and rhythm](examples/changes.musicxml)** — Place chords, rests, accidentals, [cue notes](examples/cue-notes.musicxml), grace notes, [beams over rests](examples/beamed-rests.musicxml) and [feathered beams](examples/feathered-beams.musicxml) around changes in clef, key and meter, including [mixed denominators](examples/composite-meter.musicxml).
- **[Accidentals](examples/accidentals.musicxml)** — Keep reminders in parentheses or brackets, space stacked signs beside chords and follow ties across barlines.
- **[Unisons in two voices](examples/unisons.musicxml)** — Share a head for matching notes and separate conflicting spellings such as F and F♯ at the same beat.
- **[Microtones](examples/microtones.musicxml)** — Print quarter tones, arrow accidentals, Turkish comma signs and Persian koron and sori.
- **[Tremolos](examples/tremolos.musicxml)** — Engrave repeated strokes on one chord, alternating strokes between two chords and unmeasured buzz rolls.
- **[Tuplets](examples/tuplets.musicxml)** — Nest groups, slope brackets along beams, keep ratios level and continue groups across page turns.
- **[Phrasing and dynamics](examples/phrases.musicxml)** — Fit tapered slurs around notes and beams, [between voices](examples/voices.musicxml) or [across piano staves](examples/hands.musicxml). Preserve [dotted and dashed curves](examples/threads.musicxml) and authored curve shapes from [MuseScore](examples/manual-slur.mscx) or [MusicXML](examples/xml-slur-coordinates.musicxml). Carry ties, hairpins and octave lines across systems.
- **[Clefs](examples/clef-registers.musicxml)** — Read octave and double-octave signs, French violin, baritone and sub-bass clefs.
- **[Key changes](examples/key-changes.musicxml)** — Place cancellation naturals before or after a new key or ahead of its barline. Combine sharps and flats in a [custom key](examples/custom-keys.musicxml).
- **[Interchangeable meters](examples/dual-meters.musicxml)** — Set two signatures side by side, in brackets or parentheses, or with an equals sign, hyphen or slash.
- **[Direction brackets](examples/bracket-lines.musicxml)** — Carry overlapping instructions across systems with hooks, arrows and solid, dotted, dashed or wavy lines.
- **[Pedal Study](examples/pedal-study.musicxml)** — Follow damper and sostenuto signs, retakes, release stars and interrupted lines.
- **[Pedals, trills and text lines](examples/echoes.musicxml)** — Draw pedal changes, extend trills over their final note and continue instructions across page turns.
- **[Metronome marks](examples/tempo.musicxml)** — Print dotted beats, parenthesized tempos and changes of pulse with a note value on each side of the equals sign.
- **[Rehearsal marks](examples/rehearsals.musicxml)** — Frame rehearsal letters and staff instructions with all 15 MusicXML enclosure choices. Keep MuseScore frame overrides and unboxed labels.
- **[Swing and metric modulation](examples/swing.musicxml)** — Show beamed rhythms, triplet brackets, ties and arrows without adding playback events.
- **Staff directions** — Keep line breaks, bold and italic phrases and changes of size within a single instruction.
- **[Instrument techniques](examples/techniques.musicxml)** — Read tonguing, brass mutes, wind fingerings, handbell signs and organ pedal marks.
- **[Jazz inflections](examples/inflections.musicxml)** — Shape scoops, plops, doits and falloffs with straight, curved or wavy lines.
- **Playing technique** — Show fingerings, [ornament accidentals](examples/ornament-accidentals.musicxml), bow marks, fermatas, breath marks, caesuras, straight slides, [wavy glissandi and directional rolls](examples/gestures.musicxml). A roll can span both hands.
- **Multi-measure rests** — Draw a counted rest while retaining playback positions for each silent bar.
- **Repeats and endings** — Draw one-, two- and four-bar repeat signs and numbered endings across line and page breaks. Place [segno, coda and return instructions](examples/navigation.musicxml) at their barlines.

</details>

<details>
<summary>🎸 &nbsp; Guitar tabs, chord symbols &amp; lyrics</summary>

- **Tablature** — Show fret numbers on the strings specified in the score.
- **[Fingerings](examples/fingering.musicxml)** — Read substitutions, alternate fingers, plucking directions and circled string numbers.
- **[Performance signs](examples/string-techniques.musicxml)** — Place harmonics, bow marks, snap pizzicato and thumb position above or below notes.
- **[String techniques](examples/strings.musicxml)** — Draw MusicXML hammer-ons and pull-offs, open strings, bends, pre-bends and releases. Read native MuseScore bend points.
- **[Guitar bends](examples/bends.mscx)** — Follow MuseScore bends through partial and full releases on tablature and standard staves.
- **[Figured bass](examples/continuo.musicxml)** — Stack figures above or below the bass, including changes during held notes.
- **[Functional harmony](examples/functional-harmony.musicxml)** — Read secondary dominants and stacked inversion figures alongside Roman numerals. Follow [number charts and local keys](examples/number-chart.musicxml).
- **[Chord symbols](examples/chord-symbols.musicxml)** — Place chord names, extensions, [stacked degrees](examples/stacked-degrees.musicxml) and inversions above the music.
- **[Chord diagrams](examples/frames.musicxml)** — Draw vertical or horizontal grids with open and muted strings, fret numbers, fingerings and barres.
- **[Lyrics](examples/verses.musicxml)** — Space each verse independently, center styled syllables on notes and carry hyphens and sustained syllables across page turns.

[Notation coverage and limitations](docs/README.md#coverage-and-limitations)

</details>

<details>
<summary>📄 &nbsp; Page layout &amp; export</summary>

**Choose a scrolling score or print pages.** Both layouts keep event coordinates for highlighting the music.
[MuseScore text frames](examples/sections.mscx) keep section headings with the following music and closing text after the last system.

| Format | What you can do |
| --- | --- |
| **Continuous SVG** | View a whole score in a browser or a scrolling reader. |
| **[Paged SVG](#optional-paged-svg-preview)** | Print individual pages using the paper size and margins from the score. |
| **[Vector PDF](docs/README.md#vector-pdf)** | Print outlined notation and search or copy titles, lyrics, chord names and directions. |
| **Java scene** | Draw vector primitives and match each event to its staff, measure and position. |

</details>

## Install & Use

### 🎼 Example score

Try the [four-note clarinet example](examples/clarinet.musicxml). It includes a written key signature, a chord symbol and a B-flat instrument transposition.

### Install the command-line tool

Use **JDK 17+** on your PATH. Save a local copy of [Bravura.otf](https://github.com/steinbergmedia/bravura/blob/master/redist/otf/Bravura.otf) and substitute its path below. Run these commands in PowerShell.

```powershell
git clone https://github.com/Luckolite/Score-Engraver.git
Set-Location Score-Engraver
javac --release 17 -d build (Get-ChildItem src,test -Recurse -Filter *.java)
java -cp build org.scoreengraver.Main examples/clarinet.musicxml Bravura.otf build/score.svg
java -cp build org.scoreengraver.Main examples/clarinet.musicxml Bravura.otf build/score.pdf
```

Open `build/score.svg` in a browser or `build/score.pdf` in a PDF reader. Processing runs locally. Use trusted scores and check the result against the original before printing. Some markings can be omitted.

| Argument | What it sets |
| --- | --- |
| `examples/clarinet.musicxml` | Input score, plain or compressed |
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

[API and output details](docs/README.md#java-api) · [Build and test instructions](docs/README.md#run-locally)

## Benchmarks

**Local score replay** · 184 scores · 155,587 event anchors

| Check | Result | What it measures |
| --- | --- | --- |
| Score replay | 184/184 passed | Import, event coverage, bounds and page continuity |
| Written system breaks | 181/181 scores matched | All 4,399 breaks at their original measures, with no added systems |
| Written page turns | 165/168 scores matched | All 497 turns preserved, with 7 additional turns across 3 scores |
| Written turns with [fitted staff height](docs/README.md#staff-height) | 168/168 scores matched | All 497 turns with `--staves=keep-first --fit-staff-mm=6.5` |
| Written turns with [empty staves hidden](docs/README.md#empty-staves) | 167/168 scores matched | All 497 turns preserved, with 2 additional turns in 1 score using `--staves=keep-first` |
| Spans across systems | 184/184 scores checked | Fragment counts for complete slurs, ties, slides, hairpins and octave lines. One excerpt has an unclosed final tie |
| Slur geometry | 4,390/4,390 passed | Arch height, curvature and clearance from noteheads, stems and beams |
| Tie geometry | 4,508/4,508 passed | Same curve checks plus proximity to dots, accidentals and staff lines |
| Vector PDF | 184/184 parsed | Page count and paper dimensions across 709 pages |
| MuseScore across the library | 180/184 files matched | Total counts of checked symbols across 744 reference pages |
| MuseScore accidentals | 184/184 scores matched | 2,432 note accidental paths across the library, excluding key signatures |
| MuseScore page layout | 157/184 files matched | Page count and checked symbol counts on every page |
| Syncopated passages | 96/96 pages matched | Per-page symbol counts against MuseScore across 15 files, including paired editions |
| Lyric spacing | 3,729 syllables checked | No overlap between neighboring syllables in the same verse across 96 pages in Chrome and the local PDF font |
| Vocal score | 7/7 pages matched | Per-page symbol counts against MuseScore |
| MuseScore noteheads | 133,481/133,481 matched | Counts by staff row, height and size class in 158 comparable files |
| MuseScore staff placement | 0.955 staff spaces mean absolute difference | 6,174 staff rows across 148 aligned scores |
| MuseScore note order | 181/181 comparable files matched | 145,005 noteheads across line and page breaks. Two tablature scores and one with hidden staves excluded |

Four scores differ in overall symbol counts. MuseScore added line breaks in two,
splitting brackets and hairpins. Its MusicXML import omitted four grace-note
slides in the third. Score Engraver keeps all 33 slides in that file.
In the fourth, two notes in a chord specify the same fermata. MuseScore
exports two identical paths at the same position. Score Engraver draws
one sign. The comparison counts both reference paths.

All 158 files with comparable staff rows matched every notehead by row,
written height and size class. Page turns also matched in 148 files.
In a six-page piano score with changing meters, all 27 systems and page
turns matched. The median horizontal difference across its 1,651 noteheads
was 1.09% of the staff width. The largest difference was 5.94%.

The ten remaining page-turn differences cover five pairs of editions. Two
files have automatic turns throughout. The other eight retain all written
turns. In six of those eight, MuseScore adds a page containing just one
system. The other two require extra pages in both renderers.

The row comparison excludes two files with tablature and 24 where MuseScore added systems
between written breaks. Across those 24 files, all 12,328 noteheads matched in staff order
by written height and size class in a separate [sequence check](docs/README.md#verification).

[Comparison method and limits](docs/README.md#verification)

These checks use private scores. They do not establish visual parity with MuseScore.
[Run the checks on your own scores](docs/README.md#verification)

## Integration and score model

Use `ScoreFiles.read()` to import a score, `Layout.pages()` to lay out the music and
`Svg.render()` or `Pdf.render()` to export the result. The Java scene exposes note coordinates for
applications that follow the score during playback. Anchors follow written order.

[Java API example](docs/README.md#java-api) · [Repository design](docs/README.md#design) · [Score Reader](https://github.com/Luckolite/Score-Reader)

## Optional paged SVG Preview

```powershell
java -cp build org.scoreengraver.Main examples/clarinet.musicxml Bravura.otf build/page.svg --pages
```

| Layout | What it does |
| --- | --- |
| Continuous (default) | Writes a single SVG with all systems. |
| `--pages` | Writes `page-1.svg`, `page-2.svg` and so on, preserving explicit page breaks. |

The page planner uses A4 defaults for missing paper dimensions. Use a fresh output prefix for each edition. Keep the font license and copyright notice with distributed copies.

# Verify an engraving

[Guide](README.md) · [Benchmark results](../README.md#benchmarks) · [Add a regression](architecture.md#add-a-regression)

Run commands from the repository root with JDK 17+ and Python 3.10+.
Use `python3` if your system names it that way. Set `JAVA_HOME` to the JDK and
keep its `bin` directory on your path so the Python and Java commands use the same tools.

## Start with the bundled scores

```sh
python tools/check.py --font Bravura.otf
```

This compiles into a temporary directory with warnings treated as errors. It runs the Java regressions,
the example corpus in continuous and paged layouts, PDF checks and Python geometry tests.
Omit `--font Bravura.otf` to skip PDF checks. See [Run locally](README.md#run-locally) for the font.
For Canvas and native PDF checks, see [Android rendering](architecture.md#android-rendering).

| Question | Check |
| --- | --- |
| Did conversion change the musical events? | [Compare two scores](#musical-content) |
| Do all events have positions? | [Corpus checks](#check-your-own-scores) |
| Does the music collide? | [Generated scores](#generated-scores) · [Printed outlines](#printed-outlines) · [Slurs and ties](#slurs-and-ties) |
| Where did the page turn move? | [Breaks](#system-and-page-breaks) · [Spans](#spans-across-systems) |
| How close is another engraving? | [Symbol counts](#reference-exports) · [Positions](#staff-and-notehead-geometry) |

## Build the test tools

The commands below need both the engine and test classes in `build`.
The quick start compiles only the CLI and its dependencies. The temporary classes
from `check.py` disappear when that command finishes.

**PowerShell**

```powershell
javac --release 17 -encoding UTF-8 -d build (Get-ChildItem src,test -Recurse -Filter *.java)
```

**macOS or Linux**

```sh
mkdir -p build
find src test -name '*.java' > build/sources.txt
javac --release 17 -encoding UTF-8 -d build @build/sources.txt
```

**Check the build**

```sh
java -cp build org.scoreengraver.Regression
java -cp build org.scoreengraver.PrintRegression Bravura.otf
```

Regression accepts additional trusted local score paths to check event coverage,
anchor bounds and rhythmic alignment. Keep private scores and renders outside Git.

## Generated scores

Run `python -B tools/check_polyphony.py --font Bravura.otf` to generate 976
deterministic scores with multiple voices, chords, mixed subdivisions, cross-staff beams,
tuplets, dotted rhythms, grace notes, articulations and timed staff-size changes. The audit checks printed outlines
including slur edges against noteheads, stems and beams, as well as curve pairs.
It also checks local slur clearance in four cross-staff cases.
Shared shafts and flags on the same printed shaft are reported separately from collisions.

## Check your own scores

Start with this two-score manifest. Both commands work in PowerShell and POSIX shells.

```sh
python -c "from pathlib import Path; Path('build/paths.txt').write_text('examples/phrases.musicxml\nexamples/cross-staff.musicxml\n', encoding='utf-8')"
java -cp build org.scoreengraver.Corpus build/paths.txt
```

Expect two scores, 80 anchors and two pages. For your own collection, replace the lines in
`build/paths.txt` with one path per line in UTF-8. The tool checks parsing, event anchors, bounds and
simultaneous timing, page boundaries and preservation of drawing operations.
It checks printed augmentation dots against notehead ellipses within each
system. The library replay covered 9,621 dots. The check ignores stems, flags
and other symbols near the dot. It does not compare to a reference.
Append `JUSTIFY` or `RAGGED` to exercise a final system override.

## Musical content

Use `java -cp build org.scoreengraver.Compare reference.musicxml score.mscz score.mxl`
to compare staff signatures, written pitches, notehead shapes, tuplet boundaries and ratios, onset times, durations and grace order.
This also checks lyric text and onset, barlines, repeats, endings, chord names,
chord offsets, fret diagrams and staff grouping independently of layout, voice numbering and
note order.

Use your own files in place of these names. The first path is the baseline.
Pass one or more editions of the same music after it.

## Printed outlines

Run `java -cp build org.scoreengraver.InkAudit Bravura.otf build/paths.txt`
to check printed outlines in page coordinates. The audit compares noteheads,
accidentals, rests, augmentation dots, flags and stems against each other
and against vertical rules at least 1.9 spaces tall and 0.15 spaces thick.
It permits stem attachments at head edges and flag origins, and contact
between two heads only inside a shared stem. The audit also compares beam
polygons with glyphs (including clefs) and short horizontal ledger rules
with each other, upward flags and accidentals. It does not check text or
the distance between nonintersecting shapes.

Append `--slur-rhythm` to check the actual tapered slur outline against
noteheads, stems and beam strips, including reduced-size staves.

Run `java -cp build org.scoreengraver.CurvePairAudit build/paths.txt` to
check curve-to-curve clearance on a separate score corpus. The audit uses
the filled and stroked paths produced by the renderer and records shared
tips separately. Append `--reflow` to check automatic system breaks.

## System and page breaks

Run `java -cp build org.scoreengraver.BreakAudit build/paths.txt` to compare
system and page starts with the imported measure boundaries. Append
`--staves=keep-first` to keep the full opening system and hide empty staves later.
For the two [fitting comparisons](../README.md#benchmarks), run once with `--staves=fit`
and once with `--staves=fit --fit-staff-mm=6.5`. Each check
excludes scores with no explicit breaks of that kind. Additional breaks
can be necessary when the music exceeds the available space.

Append `--reflow` to remove forced system and page breaks in memory for
a separate automatic layout test. It retains keep instructions and counts each paired curve once per system boundary it crosses.

The check also counts turns with at least a quarter note of shared silence.
In the [benchmark collection](../README.md#benchmarks), the rest preference improved
that count from four to five out of 55 automatic turns with written breaks retained.
No score changed page count in that comparison.

Use `--reflow` with InkAudit, SpanAudit or paged SlurAudit to check the
automatic layout. The same score list can test both the written and
automatic line breaks.

## Spans across systems

Run `java -cp build org.scoreengraver.SpanAudit build/paths.txt` to count
fragments independently for each system. It counts jazz inflections once per chord
and follows each row of figured bass. The check pairs imported endpoints
and includes continuations across line breaks. Authored timed cutaways may suppress a span fragment;
those omissions are reported separately while the audit still checks source endpoint balance and excess
printed fragments. Hairpins and octave lines
ending at the next downbeat close on the preceding system. The library
check covered 4,308 slur, 4,738 tie, 66 slide, 142 hairpin and 199 octave
fragments, plus one let-ring arc. No final-bar ties remained open.
The audit also checks pedal, trill and text line fragments.
The private library had none of these three types. Eight additional test
inputs covered eleven pedal, four trill and twenty text line fragments.
Counts alone cannot verify the shape or location of each span.

## Reference exports

Create a UTF-8 manifest named `build/references.tsv`. Use one row per score with
a **literal tab** between columns. Supply every reference page in reading order.
The sample row assumes that you exported two pages of `my-score.mscz` from MuseScore.

```text
my-score.mscz	build/reference-1.svg	build/reference-2.svg
```

Use `java -cp build org.scoreengraver.Reference score.mscz page-1.svg page-2.svg`
with MuseScore SVG exports of the same input. This compares counts of noteheads,
rests, dots, slurs, ties, grace slashes, flags, beams, articulations, ornaments, fermatas, breath marks, caesuras, fingerings,
slides, arpeggios,
note accidentals (including enclosure paths), dynamics, staff text, tempo paths, rehearsal marks, expressions, hairpins, tuplet labels and bracket strokes, staff brackets and octave labels.
The checker counts individual tremolo strokes, including multiple subpaths
in a single MuseScore path. It pairs opposing strokes with a shared span when MuseScore
exports an open hairpin as two lines. It counts lyric text separately from notes. Append `--pages` for
strict page count and per-page comparisons in the supplied order. Matching
counts do not establish placement, appearance or exact extender lengths.

Use `java -cp build org.scoreengraver.Reference --batch build/references.tsv`
to run both comparisons across a library. Give
paths relative to the working directory or use absolute paths. The checker
reports differences by one-based input number and returns a failure if any
file differs on any page. Aggregate counts can still agree when a different
page turn moves symbols between pages. Importers can also disagree about
the contents of the source. One MusicXML file has 33 written slides, of
which the MuseScore reference retains 29. Score Engraver retains all 33.

Use `java -cp build org.scoreengraver.ReferenceMatrix first=build/first.tsv second=build/second.tsv`
to compare multiple reference renderers and Score Engraver on the intersection of
their input paths. The pairwise matrix uses only the five symbol categories
shared by the reference formats (noteheads, slur and tie fragments, dynamics
and hairpin fragments). It reports page counts and both per-page and aggregate
agreement. These counts are a narrower measure than the full reference check
and do not establish visual equivalence.

## Slurs and ties

Use `java -cp build org.scoreengraver.SlurAudit build/paths.txt` to sample slur
centrelines against notehead ellipses, stem shafts and beam polygons. The audit also
checks for curvature reversals and flags an arch if the midpoint deviates
from the line between tips by more than half the horizontal span. This
threshold is a house style choice. Add `--pages` to exercise source paper sizes and compare
rendered slur counts with imported starts and continuations.

Run `python tools/slurs.py build/references.tsv` to compare slur shapes
with MuseScore SVGs. Each row reports medians for a range
of tip-to-tip distances in staff spaces. Lift is the distance from the chord
to the cubic midpoint. Angle averages the two endpoint tangent angles relative
to that chord, in degrees. Tip and middle include the outline stroke.
The tool checks both edges for reversals and reports unsupported paths separately.
Use `--matched` to pair curves on pages with equal staff note counts. The
comparison uses staff-relative endpoints, curve side and endpoint tolerances.
It reports paired and unpaired curves, median arch and span measurements, and
absolute errors in staff spaces. Dense nested curves can produce ambiguous pairs.
Add `--directions` to inspect the remaining curves separately using broader
normalized tip tolerances and adjacent staff rows. This approximate comparison
reports additional same-side and opposite-side pairs and remaining unpaired curves.
It cannot establish the logical identity of two spans.
A missing, unreadable or reversed output slur outline fails the shape check
when encountered. Use SpanAudit to detect omitted segments.

In the current 262-score run, all 6,845 slur outlines passed. Of the 4,361
slurs at least four spaces wide, none exceeded a mean tip angle of 50°.
The paired comparison against MuseScore measured a mean absolute arch-height error
of 0.084 staff spaces across 6,523 slurs on 1,248 comparable pages. The 211 slurs
spanning 40 or more spaces have a mean absolute error of 0.162 staff spaces. A high arch
can be necessary to clear intervening notes.

Use `python tools/slurs.py build/references.tsv --matched --ties` to compare paired tie
outlines without let-ring marks. Across the same 1,248 pages, 13,226 paired
ties have a mean absolute arch-height error of 0.046 staff spaces.
The broader direction audit pairs a further 57 slurs and 46 ties on the same
side. No opposite-side pairs or remaining unpaired curves were found on these
comparable pages.

Add `--ties` to the SlurAudit command to check ties instead. The tie audit also estimates clearance at
dot and accidental centres and flags level tie crests within 0.15 staff spaces
of a staff line. Use `SpanAudit` to check tie fragment counts. These checks
cannot establish optical quality or detect spans omitted during import.

## Staff and notehead geometry

Run `python tools/geometry.py --batch build/references.tsv` with the same
manifest as `Reference --batch`. Add `--fill=balanced` or another page fill
option to measure that layout against the same reference pages.
Use `--last-system=justify` for a full-width ending. Compile the Java tests first and use
`--classpath` if the classes are outside `build`. The checker streams SVG
pages from Java and reports each input, including files it cannot compare.
An incomplete comparison, different page turns, unmatched heads or close
pairs produce a nonzero exit status. Run `python tools/test_geometry.py`
for synthetic scale, ledger, rest-page and stream checks.

For five-line staves, run
`python tools/geometry.py build/score.svg build/reference.svg` with Python 3.10+.
For multiple pages append `--more-output page-2.svg page-3.svg` and
`--more-reference ref-2.svg ref-3.svg` in reading order. A different page turn
fails the comparison. Different system counts preclude row-by-row matching.
For scores with a constant staff roster, add `--trace-staves N` to report
the first differing notehead per staff across system and page breaks.
For mixed batches, use `--trace-staves auto` to get each score’s staff
count from the Java layout. Fixed-roster tracing requires both engines to
print the same ordered staff roster, and works across different line breaks.
For scores that hide staves, a separate trace compares sequences on aligned
visible staff rows. Both gather heads left to right, grouping centres within
a tenth of a staff space, then compare height and size class. The trace cannot
distinguish equivalent heights in different clefs, confirm rhythm or identify
hidden staves. The strict geometry comparison and exit status remain unchanged.

On aligned pages the tool measures the absolute difference in the position
of each top staff line from the page edge, in local staff spaces. When a
distant notehead misses the nearest staff grid, a complete chain of ledger
lines can identify the correct staff if only one candidate fits.

The tool compares written heights and relative horizontal positions against a
flattened MuseScore SVG. It measures glyph size relative to local staff
spacing, assuming MuseScore’s 1200 dpi SVG coordinates. Heads match by count
within each staff row, written height and size class. Horizontal errors are
reported separately, so a match does not establish rhythmic alignment or
note order. The tool estimates notehead centres from path bounds, assigns
ledger notes to nearby staff grids and flags close notehead pairs. These heuristics
can misidentify cross-staff notes, shared unisons and unusual SVG transforms.

## Stem and beam geometry

Run `python tools/stem_geometry.py build/references.tsv` with the same flattened
MuseScore SVG manifest after compiling the Java tests. Pass `--classpath` if the
classes are outside `build`. The checker streams an opt-in tagged SVG from Java;
normal SVG, PDF and Android output are unchanged.

It aligns comparable five-line staff rows and pairs vertical shafts through nearby
noteheads, in horizontal order. It reports shaft directions, the raw shaft length
and attachment base, isolated tips, and the centers of beam strips attached to
shaft tips. All geometry errors use local staff spaces. Direction and beam geometry
are measured only after matching the written pitch height. An attached strip can
be an inner beam in French-style beaming.

Rows with unequal shaft counts or substantially different horizontal positions,
unpaired pages, unsupported or clipped shapes, unattached shafts, differing pitches,
and close simultaneous neighbors are counted explicitly and excluded from the
corresponding statistics. Scores with different page counts are excluded from row pairing.
The raw shaft base is partly hidden in the printed head;
visible isolated tips and beam-strip centers are better measures of the printed
geometry. Voice identity, nonuniform staffs, and transformed reference primitives
are outside the measurement. The diagnostic reports sampled geometry and
returns failure when no pitch-matched pair can be measured.

## Notehead types and numeric tablature

Render the synthetic [standard heads](../tools/reference-fixtures/standard-heads.musicxml),
[cross heads](../tools/reference-fixtures/cross-heads.musicxml), and
[numeric frets](../tools/reference-fixtures/tab-frets.mscx) with the same MuseScore music and
tablature fonts used by the comparison scores. Export each as a flattened SVG. The controls
contain four rhythmic head types or 16 consecutive fret values. The checker matches normalized
outline coordinates, so translation and uniform scaling leave the classification unchanged.

```sh
python tools/head_types.py --batch build/pitched-references.tsv --standard build/standard-heads-1.svg --cross build/cross-heads-1.svg
python tools/tablature.py --batch-flat build/tab-references.tsv --control build/tab-frets-1.svg
```

For a library with multiple music fonts, repeat `--standard` and `--cross` with each font's
control exports. The manifest format is the same as for `tools/geometry.py`. The notehead
tool compares whole, half, filled and double-whole heads and their cross variants. Unclassified
or ambiguous outline shapes make the comparison fail. The separate tablature batch compares
every fret number from Java's printed scene with its reference string row and order. It requires
numeric tablature-only scores and the same reference fret font. Pass `--frets` when using a
control containing a different number of consecutive fret values beginning at zero. Lettered
tablature and other notation require different controls.

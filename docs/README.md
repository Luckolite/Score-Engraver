# Score Engraver guide

[Project](../README.md) · [Gallery](gallery/README.md) · [Notation](notation.md) · [Android](architecture.md#android-rendering) · [Verification](verification.md)

Use Score Engraver to make a scrolling score, print an edition or locate a note on a page.
The Java 17 engine runs offline and needs no external engraving program.

| I want to… | Start here |
| --- | --- |
| Render a first score | [Run locally](#run-locally) · [Output formats](#output-formats) |
| Prepare a printed part | [Vector PDF](#vector-pdf) · [Staff height](#staff-height) · [Empty staves](#empty-staves) |
| Adjust line and page breaks | [Reflow](#reflow) · [Page turns](#page-turns) · [Page fill](#page-fill) · [Final system width](#final-system-width) |
| Build a reader | [Java API](#java-api) · [Event coordinates](#event-coordinates) · [Android rendering](architecture.md#android-rendering) |
| Investigate a missing mark | [Notation reference](notation.md) · [Troubleshooting](#troubleshooting) · [Report a problem](../CONTRIBUTING.md) |

## Run locally

From the repository root, use a JDK with `javac` and `java` on your path.
Save [Bravura.otf](https://raw.githubusercontent.com/steinbergmedia/bravura/master/redist/otf/Bravura.otf)
in that directory. The font is needed for rendering. The compiler needs only the JDK.

```sh
javac --release 17 -encoding UTF-8 -sourcepath src -d build src/org/scoreengraver/Main.java
java -cp build org.scoreengraver.Main examples/phrases.musicxml Bravura.otf build/score.svg
```

Open `build/score.svg` in a browser. Compare it with the [violin example](gallery/README.md#violin).
The console reports one staff, eight measures and 64 event anchors.
To compile the test classes as well, follow [Build the test tools](verification.md#build-the-test-tools).

### Input files

Use trusted scores. The reader accepts plain MusicXML and MuseScore XML (`.mscx`).
For MXL and MSCZ archives it looks in `META-INF/container.xml` for the score member.
The score XML limit is 32 MiB. The SVG renderer embeds the supplied font.
Keep its license and copyright notice with distributed copies.

The MusicXML reader accepts both partwise and [timewise scores](../examples/timewise.musicxml),
including compressed MXL. In a timewise score, the part list sets staff order.
Each measure must contain every declared part once. Use an empty part for
silence. The reader reports the measure number for missing, unknown or
duplicate parts.

## Output formats

Give the CLI an input score, music font and output path, in that order.
Quote paths containing spaces and create the output directory first.

| Output | How to request it | Result |
| --- | --- | --- |
| Scrolling SVG | `build/score.svg` | One image with all systems |
| Paged SVG | `build/page.svg --pages` | `build/page-1.svg`, `build/page-2.svg` and so on |
| Print PDF | `build/score.pdf` | One document containing all pages |

```sh
java -cp build org.scoreengraver.Main examples/frame-pages.mscx Bravura.otf build/page.svg --pages
java -cp build org.scoreengraver.Main examples/frame-pages.mscx Bravura.otf build/score.pdf
```

The frame example produces four pages. Open `build/page-1.svg` or `build/score.pdf`.
Use a new prefix for each set of SVG pages. A shorter export leaves older files in place.
For a PDF, the filename extension selects page mode automatically.
Use paged output for `--staff-mm`, `--fit-staff-mm`, `--staves=fit`, `--turns=rests`
and any `--fill` mode other than `source`. Combine options according to what you want to change.

| Goal | Options |
| --- | --- |
| Keep line breaks and favor turns at rests | [`--reflow=pages --turns=rests`](#page-turns) |
| Fit an ensemble on fewer pages | [`--staves=fit --fit-staff-mm=6.5`](#staff-height) |
| Spread the last line to the right margin | [`--last-system=justify`](#final-system-width) |
| Leave natural gaps on the final page | [`--fill=ragged-last`](#page-fill) |
| Recalculate the whole layout without manual stretching | [`--reflow=all --reset-stretch`](#reflow) |

### Paper and margins

The planner reads MusicXML page layout and scaling, MuseScore inline style or
`score_style.mss`. It respects odd and even margins and uses US Letter defaults
for unspecified geometry.
Native scores without authored margins retain the native 15 mm margins and 1.75 mm
staff spaces. Modern native staff spacing defaults and saved-score measure widths
are used when their style fields are omitted.
The narrower printable width sets line breaks for both sides. Each side uses its
own top and bottom margins when choosing page turns. MuseScore `nobreak`
keeps adjacent measures on the same system. Explicit line and page breaks
take precedence. If a group is too wide, the planner minimizes the number
of splits before balancing the space between notes. For similarly spaced
alternatives, it prefers breaks that keep slurs, ties, slides and bends intact.
Call `Layout.pages(score, score.paper())` for page scenes, measure intervals and
page-local playback anchors. Pass a custom `Paper` to override the print geometry.
Oversized systems require a larger page or a smaller staff size.

### Headers, footers and page numbers

The default numbering uses the start of each system and alternating page
corners after page one. MusicXML can change the measure-numbering cadence by measure.
Native interval and system numbering retain authored font, alignment, position and side.
Automatic page numbers require at least three staff
spaces of top margin. MusicXML credits typed as `header`, `footer` or `page number`
appear on the specified page. Later-page attribution and unclassified credits are
retained. The engine respects explicit page coordinates and relative offsets.
Their text runs keep individual typefaces,
weights and relative sizes when the line scales to fit. MuseScore templates can use separate first-page
visibility and odd/even left, center and right fields.

| MuseScore field | Printed value |
| --- | --- |
| `$p` / `$P` | Page number after page one / on every page |
| `$N` / `$n` | Page number for multipage scores / total page count |
| `$C` / `$c` | Copyright on page one / on every page |
| `$:workTitle:` | Value of the named metadata tag |
| `$$` | Literal dollar sign |

Fields fit within the page margins. The renderer estimates text widths
and uses browser fonts for SVG and installed or Java logical fonts for PDF.
MusicXML words, lyrics and credits retain explicit font-family lists, and
MuseScore headers, footers, frame text, lyrics and rehearsal marks share
the same font and decoration settings. A page macro inherits the style
of its opening dollar sign, even across inline font changes.
MusicXML words, lyrics and credits preserve underline, overline and strike-through,
including parallel rules in PDF. SVG uses browser text decorations, rendering a
requested triple rule as a double rule. MuseScore inline underline and strike-through
are supported. [Text decorations](../examples/text-decorations.musicxml) illustrates these markings.
Font widths are estimated independently of the installed fonts. First-page MusicXML
titles and bylines use the first credit word’s page coordinates and alignment
where they fit. Individual text runs do not have independent positions.
MuseScore running text expands page counts, copyright, arbitrary metadata,
part names, source filename and path, creation and modification dates,
modification time and the source program version and revision. Unknown
placeholders remain literal.

## Vector PDF

A `.pdf` output filename selects a single multipage document at the score's
physical paper size. Choose actual size in the print dialog to keep staff spacing.
The desktop backend uses the JDK's `java.desktop` module and works headlessly.
It draws glyph outlines and stores each music symbol once per document.
A Unicode text layer lets readers search and copy titles, lyrics, chord
names, staff directions and other printed text. It excludes music glyphs.
Selection order and whitespace depend on the reader, especially for stacked
verses and closely spaced diagram labels. Installed fonts can change lyric
and title appearance. Check unusual scripts and symbols before printing.

The Java snippets here and under [Staff height](#staff-height) use the imports,
`score` and `font` from the [complete example](#java-api).

```java
var pages = Layout.pages(score, score.paper());
Files.write(Path.of("score.pdf"), Pdf.render(pages, font, score.paper().spaceMm()));
```

After [compiling the test tools](verification.md#build-the-test-tools), run
`java -cp build org.scoreengraver.PrintRegression Bravura.otf` to exercise
page dimensions, shared symbols, compressed drawing commands, Unicode
maps, right-to-left text, font switching and PDF offsets.

### Staff height

For PDF or paged SVG, `--staff-mm=7` sets the distance between the outer
rules of a five-line staff to 7 mm. Page size and margins stay fixed,
including separate even-page margins. In Java use
`paper.withStaffHeightMm(7)` for layout and pass the returned paper’s
`spaceMm()` to the renderer.

To reduce extra page turns, use `--fit-staff-mm=6.5` instead. The engraver
tries the original height first, then smaller sizes down to 6.5 mm. It keeps
the largest tested height with the fewest extra turns. It never enlarges a
smaller source. Without written page turns, it keeps the original height
unless a system cannot fit. The search uses tenths of a millimetre and
coarser steps for ranges over 3.2 mm. Each trial lays out the score again.

```java
var fit = StaffFit.fit(score, score.paper(), 6.5, Pagination.Fill.SOURCE, Pagination.Turns.SOURCE);
Files.write(Path.of("score.pdf"), Pdf.render(fit.pages(), font, fit.paper().spaceMm()));
```

### Individual staff sizes

MusicXML `staff-details/staff-size` sets the percentage size of a staff.
Native MuseScore `StaffType` small and magnification settings are also
read, including the small-staff multiplier from the score style.
[Small staff example](../examples/small-staff.musicxml) pairs a full-sized
flute with a 70% violin. Rules, heads, stems, accidentals, slurs and
dynamics share the smaller staff scale. Note timing and horizontal anchor
columns stay on the ensemble's shared grid. An explicit staff-size change at a measure boundary starts a new system.
A [change during a measure](../examples/timed-staff-size.musicxml) follows the written
beat and carries through subsequent measures without disrupting the shared timing grid.
Native measure-level StaffTypeChange records retain their string and line
geometry, notehead scheme, signature visibility and closing barline
visibility. A change in line count or spacing can remain inside one system.
The next segment begins at the measure boundary. Native pitched and
percussion rule distances scale note, ledger, clef, key and dot anchors
while retaining the physical size of their glyphs.

SVG uses a uniform transformed staff group, and PDF applies the same scale
to its local vector drawing. The score's anchor coordinates are in page
staff spaces. A native 56% staff example (small flag at 70%, magnification
at 80%) matched all 16 noteheads against MuseScore 4.7.5 by staff and written
height. MuseScore 4.7.5 did not retain the 70% size in
the separate MusicXML example. Scene consumers can inspect the
`Scaled` ink group and its transform, or use `Scene.leaves` for a symbol
inventory. Cross-staff beams use consistent thickness and secondary spacing based on
the largest note scale in the beam. Stems keep their own staff thickness,
and cross-staff slurs inspect the transformed glyphs, stems and existing
curves. The [mixed-scale piano example](../examples/mixed-cross.musicxml)
has a 65% bass staff. Both that score and a 125% variant passed stem and
slur clearance checks. Mid-measure size changes and broader visual
comparison of mixed-scale scores remain to be addressed.

### Empty staves

In [Relay](../examples/relay.musicxml), flute and cello take turns playing
alone. Keep both names on the opening system and omit each player's silent
staff during the other player's solo.

```sh
java -cp build org.scoreengraver.Main examples/relay.musicxml Bravura.otf build/relay.pdf --staves=keep-first
```

| Option | Behavior |
| --- | --- |
| `--staves=source` | Default. Use MuseScore’s score-wide style or MusicXML’s written staff visibility |
| `--staves=all` | Print every staff |
| `--staves=fit` | Collapse silent staves only on written pages that overflow |
| `--staves=keep-first` | Print every staff on the first system, then hide empty staves |
| `--staves=hide-empty` | Hide empty staves from the first system onward |

Use `score.withStaffVisibility(StaffVisibility.KEEP_FIRST_SYSTEM)` in Java.
The layout keeps at least one staff on every system. Notes, local directions,
lyrics, continuing curves and mid-measure signature changes keep a staff
visible. Native tempo marks, rehearsal marks, system text and return signs
follow the first printed staff at or below their authored row. Linked copies
that meet on the same row print once. Rest anchors remain available for
playback. The policy applies to individual staves, including each hand of a piano part.

For PDF or paged SVG, `--staves=fit` measures each written page after
ordinary spacing adjustments. When a page still exceeds its margins, the
engraver tries that page again without silent staves. It protects the
opening system, braced staves and explicit staff visibility settings.
With no written page turns it keeps all rows except explicit cutaways
and hidden staves. Use `StaffVisibility.FIT` in Java. Combine this option
with `--fit-staff-mm` to try smaller sizes if a page still overflows.

MusicXML `staff-details print-object="no"` can suppress a staff for a
system. With `print-spacing="no"` the row collapses. With spacing enabled
the rules, rests, signatures and names disappear while a blank row remains.
A later `print-object="yes"` restores the staff. The
[cutaway example](../examples/cutaway.musicxml) shows both styles and the
return of a silent violin. MuseScore 4.7.5 collapsed both hidden rows in
this example. Use `--staves=all` to restore the rows.
When a staff disappears between measures inside a system, its vertical
slot stays in place while the staff rules, note ink and barlines are
segmented. A returned staff receives a fresh clef, key and meter.
[Inline cutaway example](../examples/cutaway-inline.musicxml).
Local slurs and direction extensions continue through the hidden interval
as separate visible fragments. Cross-staff phrasing protects required rows.
MusicXML can also change visibility at a beat inside a measure. The
[timed cutaway example](../examples/timed-cutaway.musicxml) segments the
rules and printed notation at those boundaries while preserving every
written attack for playback.

### Reflow

By default, `--reflow=source` keeps the written system and page breaks.
Use `--reflow=pages` to keep the system boundaries while choosing new page
turns. Use `--reflow=all` to let the planner choose both. Keep-together
instructions, staff size changes and inter-system frames still contribute
to the layout. Page-specific credits remain tied to their original page numbers.

Add `--reset-stretch` to clear manual measure stretch factors independently
of the break policy. This can help when a measure was widened to fit a
different paper size. In Java, `Reflow.ALL.apply(score, true)` returns a
new score with automatic breaks and the stretch reset. Pass `false` to
keep the original stretch factors.

At a staff height of 13 mm, the four written systems in `relay.musicxml`
span two pages. Letting the engraver choose new breaks fits the music on one.

```sh
java -cp build org.scoreengraver.Main examples/relay.musicxml Bravura.otf build/reflow.pdf --staff-mm=13 --reflow=all --turns=rests
```

### Page turns

Use `--turns=rests` to favor automatic page turns where all staves have time
off. The planner adds the silence at the end of one measure to the silence
at the start of the next. Two quarter notes earn the full preference. Turns without silence leave the spacing score unchanged.
Held notes and tie continuations count as playing. The estimate uses written
durations and does not account for tempo, pedal or repeats.

Keep the written systems for a two-page example. The rest preference
only affects the choice between available turns.

```sh
java -cp build org.scoreengraver.Main examples/relay.musicxml Bravura.otf build/turns.pdf --staff-mm=13 --turns=rests --fill=balanced
```

In Java, use the same paper scale for layout and PDF export.

```java
var paper = score.paper().withStaffHeightMm(13);
var turns = Layout.pages(score, paper, Pagination.Fill.BALANCED, Pagination.Turns.RESTS);
Files.write(Path.of("turns.pdf"), Pdf.render(turns, font, paper.spaceMm()));
```

The default `--turns=source` uses spacing alone for automatic turns. Both
modes honor explicit breaks. Page counts can vary with the score.

### Page fill

For PDF or numbered SVG pages, choose how to distribute extra height between
systems. The default keeps the paper’s spread limits. Use `--fill=balanced` to carry
the spacing of a full page onto a short final page. Use `--fill=ragged-last`
for a more compact ending.

Compare the space between systems on the same two pages.

```sh
java -cp build org.scoreengraver.Main examples/relay.musicxml Bravura.otf build/balanced.pdf --staff-mm=13 --fill=balanced
java -cp build org.scoreengraver.Main examples/relay.musicxml Bravura.otf build/compact.pdf --staff-mm=13 --fill=ragged
```

| Command line | Java (`Pagination.Fill`) | Spacing |
| --- | --- | --- |
| `--fill=source` | `SOURCE` | Respect the paper’s limits on expansion. |
| `--fill=balanced` | `BALANCED` | Fill earlier pages and limit the last page’s expansion to the previous common system gap. |
| `--fill=justify` | `JUSTIFY` | Spread systems to fill every page, including sparse pages. |
| `--fill=ragged` | `RAGGED` | Keep natural gaps and leave extra space at the bottom. |
| `--fill=ragged-last` | `RAGGED_LAST` | Justify earlier pages and keep natural gaps on the last. |

Pass the mode as the third argument to `Layout.pages(score, score.paper(), Pagination.Fill.JUSTIFY)`.
All modes preserve page turns, horizontal positions and clearance around notation.
A single system stays at the top because there are no gaps to expand.
Balanced spacing skips those pages when looking for a previous gap. A single-page
score uses natural spacing. Written distances and ink clearance still take priority.

Native scores set the preferred distance between staff lines separately from
the minimum clearance between marks. On pages with written turns and no native
spacing style, the layout reserves half a space between facing marks. Notes at
the third ledger line or farther toward the other staff request at least two
spaces locally. Tight pages can still compress to preserve a written turn.

### Final system width

Choose how the last line of music uses the available **horizontal** space.
This works in continuous SVG, paged SVG and PDF. You can combine it with
any vertical page fill mode.

| Command line | Java | Effect |
| --- | --- | --- |
| `--last-system=source` | `score` | Keep the imported threshold or the default of 30%. |
| `--last-system=justify` | `score.withLastSystemFillLimit(0)` | Spread even a short ending to the right margin. |
| `--last-system=ragged` | `score.withLastSystemFillLimit(1)` | Keep natural spacing when the ending has spare room. |

The Java method returns an immutable score with the chosen threshold. Values
between 0 and 1 set the minimum occupied fraction for stretching the last
system. Dense endings still compress to fit.

```sh
java -cp build org.scoreengraver.Main examples/changes.musicxml Bravura.otf build/ending.pdf --last-system=ragged --fill=balanced
```

## Java API

Save this as `build/Export.java` after [compiling the engine](#run-locally).
The loop writes each page at the physical size specified by the score.

```java
import java.nio.file.Files;
import java.nio.file.Path;
import org.scoreengraver.*;

class Export {
    public static void main(String[] args) throws Exception {
        Score score = ScoreFiles.read(Path.of(args[0]));
        byte[] font = Files.readAllBytes(Path.of(args[1]));
        int number = 0;
        for (var page : Layout.pages(score, score.paper())) {
            Scene scene = page.scene();
            String svg = Svg.render(scene, font, score.paper().spaceMm());
            Files.writeString(Path.of("build/export-" + ++number + ".svg"), svg);
        }
    }
}
```

Run the source file directly with the JDK.

```sh
java -cp build build/Export.java examples/phrases.musicxml Bravura.otf
```

Open `build/export-1.svg` to inspect the first page.

### Event coordinates

Each page covers measures from `first()` inclusive to `end()` exclusive.
Use `Event.alteration()` for the effective pitch alteration in semitones,
including quarter tones. `writtenAlteration()` returns the MusicXML alteration
or the native spelling before applying a sign’s cent offset. The legacy
`alter()` requires an integral written alteration.

Inside the page loop, use each anchor’s zero-based indices to find the source event.

```java
for (var a : scene.anchors()) {
    var bar = score.staves().get(a.staff()).get(a.bar());
    var event = bar.events().get(a.index());
    System.out.printf("Bar %d, onset %s, position (%.2f, %.2f)%n",
            a.bar() + 1, event.onset(), a.headX(), a.y());
}
```

The printed bar label can differ from the sequential number in this example.
Coordinates use staff spaces from the upper left of the current page. Use `x()` for rhythmic alignment and `headX()`
for the printed head. Shared unisons can have two anchors at one head.

For a scrolling view, use `Layout.engrave(score, Layout.DEFAULT_WIDTH)`
and `Svg.render(scene, font)`.

## Design

The [notation reference](notation.md) describes the import and layout rules for individual markings.
The [architecture guide](architecture.md#follow-a-score-through-the-engine) maps each stage to the classes responsible.

## Coverage and limitations

The engine handles conventional G, F and C clefs, percussion and tablature.
It can omit unsupported markings. Check complex voice crossings, specialty
percussion heads, tablature and spans across page turns before using a score in performance.
Playback anchors follow written order. Your player handles repeats.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| `Missing score manifest` or `No score member in manifest` | Re-export the archive or try plain MusicXML. Renaming a ZIP file does not create a score manifest. |
| A system does not fit on the page | Try [fitting the staff height](#staff-height), [hiding silent staves](#empty-staves) or [reflowing the part](#reflow). |
| A page option is rejected | Use a PDF filename or add `--pages` for SVG. Choose only one of `--staff-mm` and `--fit-staff-mm`. |
| The SVG has no music symbols | Open it directly in a browser that allows embedded fonts. Verify the supplied file is the music font. |
| Printed staves have the wrong height | Print the PDF at actual size. Measure between the outer staff lines. |
| Extra SVG files appear after a second export | Use a fresh output prefix and compare the filenames with the reported page count. |

## Verification

[Run the regression suite](verification.md), [compare reference exports](verification.md#reference-exports)
or [inspect the benchmark results](../README.md#benchmarks). A match on symbol counts still leaves placement and appearance to review.

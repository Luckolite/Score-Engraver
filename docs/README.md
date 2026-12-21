# Score Engraver guide

An independent, offline music engraving engine in Java 17. Early development.
The source is licensed under Apache-2.0. No external engraving runtime is required.

The MusicXML reader accepts both partwise and [timewise scores](../examples/timewise.musicxml),
including compressed MXL. In a timewise score, the part list sets staff order.
Each measure must contain every declared part once. Use an empty part for
silence. The reader reports the measure number for missing, unknown or
duplicate parts.

## Run locally

From the repository root in PowerShell with JDK 17 or newer:

```powershell
javac --release 17 -d build (Get-ChildItem src,test -Recurse -Filter *.java)
java -cp build org.scoreengraver.Regression
java -cp build org.scoreengraver.Main input.musicxml Bravura.otf build/score.svg
java -cp build org.scoreengraver.Main input.mscz Bravura.otf build/page.svg --pages
java -cp build org.scoreengraver.Main input.mscz Bravura.otf build/score.pdf
```

The optional `--pages` flag writes numbered SVGs such as `page-1.svg`. Use a fresh
output prefix for each edition. SVG defaults to a continuous layout. Page mode reads
MusicXML page layout and scaling, MuseScore inline style or score_style.mss.
Page mode respects odd and even margins, with US Letter defaults for unspecified geometry.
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

The default numbering uses the start of each system and alternating page
corners after page one. MusicXML can change the measure-numbering cadence by measure.
Native interval and system numbering retain authored font, alignment, position and side.
Automatic page numbers require at least three staff
spaces of top margin. MusicXML credits typed as `header`, `footer` or `page number`
appear on the specified page. Later-page attribution and unclassified credits are
retained as well; explicit page coordinates and relative offsets are respected.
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

Supply a local [Bravura](https://github.com/steinbergmedia/bravura) font.
The SVG embeds the supplied font. Keep the font's license and copyright notice
with distributed copies. No fonts or third-party scores are included here.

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

```java
var pages = Layout.pages(score, score.paper());
Files.write(Path.of("score.pdf"), Pdf.render(pages, font, score.paper().spaceMm()));
```

Run `java -cp build org.scoreengraver.PrintRegression Bravura.otf` to exercise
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
columns stay on the ensemble's shared grid. A written staff-size change
at a measure boundary starts a new system.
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
The layout keeps at least one staff on every system. Notes, directions,
lyrics, continuing curves and mid-measure signature changes keep a staff
visible. Rest anchors remain available for playback. The policy applies
to individual staves, including each hand of a piano part.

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
this example. The
all-staves override also restores the rows.
When a staff disappears between measures inside a system, its vertical
slot stays in place while the staff rules, note ink and barlines are
segmented. A returned staff receives a fresh clef, key and meter.
[Inline cutaway example](../examples/cutaway-inline.musicxml).
Local slurs and direction extensions continue through the hidden interval
as separate visible fragments. Cross-staff phrases keep their required
staves visible. Mid-measure visibility changes remain unsupported.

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

```sh
java -cp build org.scoreengraver.Main input.mscz Bravura.otf build/part.pdf --reflow=all --turns=rests
```

### Page turns

Use `--turns=rests` to favor automatic page turns where all staves have time
off. The planner adds the silence at the end of one measure to the silence
at the start of the next. Two quarter notes earn the full preference. Turns without silence leave the spacing score unchanged.
Held notes and tie continuations count as playing. The estimate uses written
durations and does not account for tempo, pedal or repeats.

```sh
java -cp build org.scoreengraver.Main input.mscz Bravura.otf build/part.pdf --turns=rests --fill=balanced
```

The Java equivalent is `Layout.pages(score, score.paper(), Pagination.Fill.BALANCED, Pagination.Turns.RESTS)`.
The default `--turns=source` uses spacing alone for automatic turns. Both
modes honor explicit breaks. Page counts can vary with the score.

### Page fill

For PDF or numbered SVG pages, choose how to distribute extra height between
systems. The default keeps the paper’s spread limits. Use `--fill=balanced` to carry
the spacing of a full page onto a short final page. Use `--fill=ragged-last`
for a more compact ending.

```sh
java -cp build org.scoreengraver.Main input.mscz Bravura.otf build/part.pdf --fill=balanced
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
            Files.writeString(Path.of("page-" + ++number + ".svg"), svg);
        }
    }
}
```

Each page covers measures from `first()` inclusive to `end()` exclusive.
Use `Event.alteration()` for the effective pitch alteration in semitones,
including quarter tones. `writtenAlteration()` returns the MusicXML alteration
or the native spelling before applying a sign’s cent offset. The legacy
`alter()` requires an integral written alteration.

Index `score.staves().get(a.staff()).get(a.bar()).events().get(a.index())`
with a scene anchor `a` to recover its source event. Coordinates use staff
spaces from the upper left. Use `x()` for rhythmic alignment and `headX()`
for the printed head. Shared unisons can have two anchors at one head.

For a scrolling view, use `Layout.engrave(score, Layout.DEFAULT_WIDTH)`
and `Svg.render(scene, font)`.

## Design

* ScoreFiles dispatches plain and compressed MusicXML and MuseScore files.
  MusicXml and MuseScore share one score model with rational quarter-note time.
  Divisions converts decimal MusicXML durations and offsets to fractions,
  including changes of resolution within a measure. The reduced numerator
  and denominator must fit in signed 64-bit integers.
* BarlineStyle tracks native widths for light, heavy and double rules
  and the gaps between strokes and repeat dots. Older scores keep
  their narrower defaults. Dashed and dotted rules follow the stroke
  weight. Short barlines and ticks span only part of the staff.
* FormReader merges repeated staff markings into shared barlines and alternate
  endings. Barlines draws paired rules, repeat dots and ending fragments across
  systems and page turns. These symbols describe the printed score. Playback
  anchors follow written order without expanding repeats.
* MeasureRepeats draws staff-specific one-, two- and four-bar signs in MusicXML
  and native scores. Complete groups retain their source events. A rest under
  a repeat sign does not count as silence for page turns.
* Metronome reads MusicXML beat units from breve through 1024th, including
  multiple dots, parentheses and beat-to-beat equations. MuseScore tempo
  and staff text use the same note symbols. Both renderers switch fonts
  within a phrase. PDF selection maps music symbols to Unicode note values
  through 128th notes and spells out shorter values. The example includes
  a double-dotted sixteenth. The MusicXML importer in MuseScore 4.7.5 kept
  one dot when saving that example, so tests check both dots directly
  against the source. [Tempo example](../examples/tempo.musicxml)
* MetricModulation keeps the written rhythms on each side of a MusicXML
  metronome relation separate from the notes on the staff. MetricLayout
  uses the same beam, tie and tuplet drawing operations as the score.
  It reads explicit beam levels and hooks, tied beat units, brackets,
  ratio labels, parentheses and arrows. A group moves with the staff and
  reserves space above or below it without creating playback anchors.
  Nested pulse tuplets stack from the innermost group out. Adjacent
  groups share a row. Long equations wrap at the equals sign, then
  between independent beats. If a single beam, tie chain or tuplet
  exceeds the available width, the entire equation scales to fit.
  [Swing example](../examples/swing.musicxml) passed MusicXML 4.0 schema
  validation and was checked in SVG and PDF. The MuseScore 4.7.5 command-line
  import timed out, so there is no native reference comparison for this file.
* Navigation draws segno and coda signs from MusicXML directions and
  barlines, MuseScore markers and embedded staff symbols. It aligns return
  instructions such as D.S. al Coda and D.C. al Fine to the end of the bar.
  Mixed text and symbols share a baseline and reserve space together.
  MusicXML sound attributes alone add no printed instructions. Playback
  anchors stay in written order.
* InstrumentTrack indexes MuseScore instrument changes by measure and beat.
  Changes apply to every voice and staff in the part, even when the label
  is hidden or appears after affected notes in the XML. Written mode uses
  the instrument interval and the saved written spelling, clef and key.
  Concert mode keeps sounding pitches. System labels in both modes use
  the instrument active at the first beat. A change later in the bar
  updates the next system's abbreviation and indentation. An omitted
  abbreviation leaves that part unlabeled on subsequent systems.
  MusicXML already supplies written
  notes, keys and printed directions, so its playback transposition does
  not shift those notes again.
* Durations reads written note and rest values from whole through 1024th.
  [Short values](../examples/short-values.musicxml) shows both flag directions
  beside their matching rests. Additional flag strokes extend away from the head.
  Beamed stems make room for the stacked beams toward the head. Automatic
  beam direction follows the extremal pitch, then the majority of pitches
  in a balanced group. Written stem directions take priority.
* MeterReader preserves common and cut time in MusicXML and MuseScore files.
  A single additive numerator such as `3+2` over 8 controls the printed
  grouping and automatic beams. Written beams take precedence. MuseScore
  display labels must agree with the stored fraction to affect grouping.
  MusicXML can also combine fractions with distinct denominators. The
  layout prints each fraction and uses their combined duration for rhythmic
  spacing, with automatic beams following the component beats.
  [Composite meter example](../examples/composite-meter.musicxml) renders
  2/4 + 3/8 and 3/8 + 2/4. MuseScore 4.7.5 imported only the
  final fraction of each signature. Native meter labels can use numeric rows,
  addition, multiplication, parentheses, common fractions and common or cut time.
  Native time signatures also retain independent horizontal and vertical
  scaling, row separation and vertical offset.
  Unsupported text falls back to the stored meter. MusicXML single-number, note and dotted-note
  symbols and all five fraction separators are shown in the
  [meter display example](../examples/meter-display.musicxml). These
  presentation settings leave the metrical fraction and event timing intact.
  [Interchangeable meters](../examples/dual-meters.musicxml) pair a primary
  signature with an alternate display. The primary signature governs timing.
  Hidden signatures keep their timing without printing a warning or opening
  symbol. Empty senza-misura entries suppress the signature and retain the
  previous timing grid. Free-time playback is outside this support.
  Native MuseScore single-number signatures are also recognized. In the
  display example, MuseScore 4.7.5 preserved the first
  single number but did not preserve the note symbols or separators.
* SignatureTrack merges timed clef, key and meter changes across voices. Signatures
  reserves shared columns and draws cancellations and compact changes.
  MusicXML clefs with `additional="yes"` appear locally and leave the
  primary clef in effect. The display uses the sign's default line,
  vertical placement and authored size, including grace-cue scaling.
  A clef without a staff number applies to the first staff of its part.
  By default a new clef precedes an ordinary barline. The key and
  meter follow it, aligned across staves even when just one clef changes.
  Closing repeats precede these changes and opening repeats follow them.
  A clef marked for placement after the barline follows the opening repeat.
  At a line break it follows the outgoing full-size clef on the new line.
  MuseScore can suppress repeated header clefs and keys independently.
  Its key and meter settings select double barlines for every change,
  only for a printed warning, or never. Explicit barlines take precedence.
  At a system break, the warning clef precedes the barline and the upcoming
  key and meter follow it. A warning meter uses its own side bearings at
  the end of a line. When the clef changes on just one staff, [notes on a
  different staff](../examples/changes.musicxml) can use the same horizontal
  space inside a measure, at ordinary barlines, and at system breaks. Repeat signs retain
  their own space. Layout checks each affected chord before widening
  the rhythmic gaps, including on compressed lines. Lyrics and chord
  diagrams retain their end clearance. Beams and text use the full clef
  height, including octave numbers. Cancellation naturals appear once. MuseScore style
  settings and individual courtesy switches can suppress these warnings.
  [Clef registers](../examples/clef-registers.musicxml) include single and
  double octave shifts. Mid-system and courtesy clefs default to 80% of
  full size. MuseScore’s smallClefMag overrides that scale. Hidden clefs and keys still determine note heights
  and accidentals without consuming a column for the hidden sign.
  [Key changes](../examples/key-changes.musicxml) respect native keySigNaturals
  and MusicXML cancel placement on either side of the new key or before
  the barline. By default, a change to no sharps or flats prints naturals.
  [Custom keys](../examples/custom-keys.musicxml) preserve each sign and
  its written octave. The accidental applies to that note name in every
  octave until the next key change.
* LyricLayout carries syllables, word hyphens and sustained syllables across
  systems. A verse can override the note’s print-lyric setting, including
  on an invisible note. Underlay tracks each staff, voice, verse and side of the staff
  separately. Chord diagrams have their own rows. During line breaking and
  justification, only labels in the same row need to clear one another.
  The [two-verse example](../examples/verses.musicxml) shows how the rows
  share note positions. A centered syllable can extend below the staff
  header or into unused space before a barline. A hyphen carried across a
  break can share that margin with its syllable. Sustained syllables and
  chord diagrams retain their clearance. TextMetrics estimates
  Latin lyric advances by letter width. The same estimate positions hyphens,
  starts extension lines and reserves vertical clearance for the staff below.
* StyledText keeps changes of weight, italics and numeric point size within a
  syllable. MusicXML text and elision elements and MuseScore inline tags
  produce the same runs. SVG uses a single anchored text element with spans.
  PDF shapes the full syllable as one attributed string. The tallest run in
  each verse sets its clearance. MusicXML lyric-font defaults can select a
  verse by number or name. Native scores supply odd and even verse styles.
  Font family, size, weight, italics and text decorations follow the run
  styles. MusicXML lyric and text colors and native per-item colors are retained
  in SVG and PDF, including alpha and inline color changes.
* When MuseScore requests counted rests without storing display measures,
  RestGroups finds runs of full-measure silence and applies the minimum
  length and manual rest breaks. Explicit rest groups take priority.
  RestGroups checks silent spans against all staves, explicit breaks, signatures
  and repeat boundaries before folding them. MuseScore display measures do not
  advance the timeline. Each real measure retains its playback anchors.
* StaffMoves transfers native chords, rests and their attached marks between
  staves after reading both voices. PartPlacement uses numbered voice tracks
  and explicit staff distances to resolve MusicXML octave and rest placement.
  OctavePlacement follows the shifted voice when every pitched attack in
  a closed octave span moves to one unambiguous staff. Mixed passages
  keep their original bracket. Playback positions stay unchanged.
  LegacyBeams translates numbered groups into beam markers. BeamLinks keeps
  attacks together across piano staves. CrossBeams reserves space between
  the staves using the beam slope and minimum stem lengths. Each hand's
  contour contributes to the slope. Opposing contours give a level beam.
  [Piano example](../examples/cross-staff.musicxml)
* Curves pairs numbered MusicXML hammer-ons and pull-offs by voice and
  draws a single labelled arc when a slur joins the same two notes.
  A continuation clears the actual string count and repeats no label.
  Open strings and plucking fingers attach to their note.
* Bend reads positive MusicXML bend amounts in semitones and MuseScore
  `Bend` points in hundredths of a whole tone. BendLayout leaves room beside
  the fret for the arrow, hold or release and prints the amount in whole
  tones. Consecutive equal points share one level. This covers the printed
  shape only. Vibrato and exact point timing remain outside this reader.
* TabStyle keeps MuseScore string order, line distance, fret alphabet,
  line masking and rest visibility with each bar through reflow. The printed
  label leaves the numeric fret and playback pitch intact. Linked fret styles
  preserve the authored font family, size and flags with portable fallbacks.
  Rhythm stems can sit above or below the staff,
  start at the frets or stay hidden. Modern, French and Italian duration symbols
  retain repeated-value rules, dots, long values and their separate staffless rhythm rows.
  Native four- and six-string serif TAB clefs retain their distinct glyph shapes.
  Fret articulations, single and alternating tremolos, numeric ties and let-ring
  ends follow their own printed geometry.
* InstrumentDirection builds harp and accordion diagrams and places
  performance signs. Native text can mix music symbols with words.
  Written harp pedal changes keep the named pedals on their original rows.
  Percussion uses named music glyphs for instruments,
  beaters and playing positions, with text for unsupported combinations.
  ExtendedTechniques registers additional bowing, guitar, harp, percussion,
  wind, keyboard, vocal and accordion symbols. Note-attached symbols keep
  the event they belong to when two voices share an onset. Technical and instrument glyphs retain
  authored colors and sizes, including composite signs.
* SystemLayout applies the opening rule settings to the visible staves on
  each system. A single staff defaults to an open left edge.
* HorizontalLayout respects native density reductions, minimum measure widths, bar-to-note spacing
  and additional note clearance. MusicXML scores with authored page layout receive the imported
  minimum measure floor. Horizontal frames contribute fixed space during justification.
  HorizontalLayout reserves space for chord names before breaking systems.
  A measure that cannot fit at the preferred width can stack labels.
* GuitarBend pairs native MuseScore spanners by voice and string. Each
  chain uses the original pitch to label partial releases. Tablature keeps
  the rhythm stems, hides intermediate frets and shows the returning fret
  in parentheses. Standard staves use angled lines between noteheads.
  [Bend and release example](../examples/bends.mscx)
  [String technique example](../examples/strings.musicxml)
* VoicePlan sets stem preferences and rest positions, then separates conflicting heads.
  VoiceMarks puts accidentals from simultaneous voices into common columns,
  prints matching signs once and aligns automatic dots beyond the rightmost
  head. Shared unisons retain a playback anchor for each voice.
  When two voices play different alterations of one written note, the
  second sign sits between the heads. Both notes use the accidental state
  from before that beat. The next attack restates its spelling once.
  Within a chord, the two heads sit on opposite sides of the same stem.

  In the [unison example](../examples/unisons.musicxml), the 20 event
  pitches and timings match the MuseScore import. The first bar prints
  an explicit natural beside the simultaneous F♯. The third bar shares
  one head for the two F♯ voices. MuseScore’s SVG omits that first
  natural and draws two overlapping paths for the shared head.

  MuseScore chord, notehead, dot, stem and arpeggio positions accept both `offset`
  and legacy `pos` coordinates in staff spaces. Manual shifts move the printed
  symbols and note anchors while preserving pitch and the shared onset grid.
  Native `mirror` chooses a notehead side independently of stem direction.
  MuseScore `dotPosition` and MusicXML dot placement choose the space above
  or below a staff line. A dot on a space note stays in that space.
  Adjacent voices retain their horizontal order with minimum head clearance.
* [Feathered beams](../examples/feathered-beams.musicxml) interpolate the gap
  along the full primary strip, including across breaks and hooks. MusicXML
  `fan` and native `growLeft` and `growRight` change printed geometry only.
  Native groups also honor stem direction and `noSlope`. On a single staff
  the centre of a manually positioned beam follows the saved fragment heights.
* [Beams over rests](../examples/beamed-rests.musicxml) follow explicit
  MusicXML beam tags and native rest beam modes. Rests reserve space under
  the beam without receiving a stem. An unmarked rest breaks the group.
  The printed span includes explicitly marked leading and trailing rests,
  even when a MusicXML importer discards those endpoint instructions.
* BeamPlan resolves shared stem direction before Chord places heads and marks.
  In 4/4, an attack sustained across beat three can complete a group of
  eighth notes on either side. Notation collects articulations across the
  visible notes of a chord and prints shared marks once.
* Free stems shorten near the middle line. Inward stems from distant ledger
  notes reach at least the middle line. Downward flags fit the
  space between the stem tip and the lowest head. Upward flags reserve
  horizontal space before the next attack. Mixed percussion heads align
  their edges to the shaft attached to the outermost head.
  MuseScore `userLen` moves a free tip and its flag together. A shared beam
  determines its own stem tips. A beam group moves as a unit to clear
  accidentals and inline clefs, retaining its slope and strip spacing.
* MusicXML appearance defaults set staff, ledger, light and heavy barline
  widths. Native scores also specify how far ledger lines extend beyond
  each notehead. Ledger lines on the same row join across simultaneous voices. Adjacent
  attacks shorten the overhang on each side of a crowded gap. A following
  ledger can also give space to an upward flag, including on a grace note.
* Tremolo stores the stroke count separately from note duration. BeamPlan
  pairs consecutive attacks in the same voice. MuseScore marks
  the first chord of a pair. MusicXML supplies both endpoints. TremoloLayout
  leaves space for flags and beams and draws strokes as filled polygons,
  including on stemless whole notes. Buzz rolls use the SMuFL buzz glyph.
  [Cross-staff tremolos](../examples/cross-tremolos.musicxml) use the
  space between opposing stems. The layout reserves room for the full
  stack of strokes and keeps whole notes stemless. On one staff, BarlineGroups
  carries alternating tremolos and explicitly joined beams across barlines
  within a system. Automatic wrapping keeps these groups together when
  space and written breaks permit. A rest, voice change or forced system
  break ends the connection.
* Breath places four breath marks and four caesura styles at note releases.
  The widest simultaneous sign sets the gap across staves. Grace notes
  retain their order and the pause adds no beats to the measure.
* Fermata maps eight shapes across MusicXML and MuseScore, including the
  two Henze variants and the curlew. Holds follow their note or rest, or
  centre over a barline excluding repeat dots. Matching holds at the same
  position on one side of a chord share a single printed sign.
* ChordLine draws [jazz inflections](../examples/inflections.musicxml).
  Scoops and plops approach the note. Doits and falloffs leave it.
  Horizontal spacing accounts for the requested line length.
* Articulations fits marks after the measure’s voices have drawn their
  stems and beams. Simultaneous voices place articulations on the stem
  side unless the score specifies a side. Short marks such as staccato
  dots and tenuto strokes can sit between the staff lines when clear
  of nearby notes and beams. Supported ornaments include
  turns, inverted and slashed turns, vertical turns in both orientations,
  short and long mordents with approach and departure strokes, shakes
  and Haydn ornaments. Delayed turns use the next attack in the same
  voice or the barline. Soft accents, spiccato, stress and combined marks
  use their own glyphs. Their widths and heights
  also inform slur clearance and text placement. [Ornament accidentals](../examples/ornament-accidentals.musicxml)
  stack above or below their own sign without changing the note’s pitch.
* Curves pairs endpoints across systems. SlurFit adjusts tapered cubic curves to
  clear noteheads, stems, beams, articulations and nested spans. Longer phrases
  use proportionally shorter control arms to keep the endpoints rounded.
  The slur widens perpendicular to the line between tips so steep slurs
  retain their weight. Solid slurs taper to 0.05 staff spaces at the
  tips. Their midpoint grows from 0.20 at a span of one space to 0.29
  at four spaces and stays at that weight on longer phrases.
  MusicXML appearance settings can override the tip and middle widths.
  Native scores also control dotted and dashed stroke widths. Their dash
  lengths and gaps scale with the stroke.
  On steep stem-side slurs the fitter can move a tip
  nearer its stem end and recalculate both shoulders against the obstacles.
  Once the tips clear a beam, a second fit checks whether the stems still
  require extra height. A crest near a staff line can move together with
  both tips if the new attachments stay clear of the staff lines.
  Explicit MusicXML let-ring ties and native LaissezVib marks taper into
  open space. Outer arcs fan away from a chord and inner arcs clear the
  dots. A visible tie start on the final MusicXML attack also produces a
  release arc when there is no following attack or repeat instruction.
  Automatic grace slurs curve below the notes, preserving the source-to-target
  pitch slope and a rounded arch. Phrases with opposing stem directions
  prefer an upper arc, including across systems. Authored placements override
  the default.
  TieFit keeps
  ties near their pitch. Exposed heads can take a tie directly above or
  below them. At a system break an incoming tie can use the empty
  part of the header gap after the clef and key. Stems constrain each
  attachment separately. Other tips move beyond wide heads, dots and
  accidentals. Automatic ties fan outward from the median pitch of the
  chord. Automatic ties between single notes curve above if either stem points
  down, including across system boundaries. Written endpoint direction and voice
  placement take priority. Cross-staff ties retain the connected pitch and
  voice in MusicXML and native staff moves, including split systems. Native
  manual tie control points and legacy offsets are retained.
  TieFit moves
  blocked attachments around other voices. Only automatic ties within one
  system can switch sides. Tie weights follow their own MusicXML tip
  and middle widths or native end, middle and dotted settings. Longer
  ties rise gradually to maintain rounded shoulders.
* Slurs and ties retain authored color, including transparency, across systems.
  Hidden native curves are omitted while their endpoints remain paired.
* StrokePattern carries [dotted and dashed slurs and ties](../examples/threads.musicxml)
  through system breaks. Both SVG and PDF draw the fitted centerline with
  round dots or square-ended dashes. MusicXML dash and space lengths use
  tenths of a staff space. MuseScore line types 1, 2 and 3 select dots,
  short dashes and long dashes. The pattern restarts on each system.
* DiagramReader converts MusicXML frames and MuseScore fret diagrams into
  a common string order and fret range. The layout shares lyric spacing
  constraints with diagrams and reserves vertical space for each chord box.
  DiagramPainter draws string markers, fingering dots, barres and first fret
  numbers in SVG, PDF and Android. MusicXML open and stopped fingering labels
  retain individual fonts, sizes, colors, relative offsets and alternate indications. Native
  per-string fingering labels retain
  their visibility, string order and font size; MusicXML open-string fingers
  also print independently of the fret dots. Individual open and stopped
  finger labels preserve relative offsets and independent note/staff-relative
  default coordinates. MusicXML barres match typed
  endpoints by string rather than file order and retain authored colors.
  MuseScore diagrams inherit the score's
  `fretOrientation` unless a diagram specifies its own `orientation`.
  Horizontal grids place the nut on the left and keep labels upright.
  The layout reserves each side of the board separately so a position
  label uses space only on the side where it appears.
  Native diagrams preserve straight or arched barres, their width and the
  alignment of the chord name against the left, center or right of the grid.
  The default string and fret intervals are .7 staff spaces, with .5-space
  stops and a .3-space nut. Native version 2 and 3 diagrams retain .8-space
  fret intervals. Authored frame dimensions and native magnification remain
  independent. Native grid offsets, manual placement and orientation-specific
  anchors survive reflow. A combined below-staff chord name appears under
  the board, and the board retains its own foreground color and fret-number
  typography.
  See [the four-chord example](../examples/frames.musicxml).
* Tuplets keeps MusicXML sounding durations separate from printed ratios and
  scales native notes by each enclosing group's ratio. TupletLayout joins
  same-system fragments, stacks inner brackets first and leaves continuation
  hooks open at line breaks. Brackets follow a shared beam on the stem side
  or the outside notes of the group. Labels stay level. Open fragments and
  groups with a rest at either end use horizontal brackets. Native tuplets
  retain the style or per-tuplet number mode, bracket visibility and side,
  together with bracket width, hook height, label typography, slope limits,
  and the authored stem, head and staff clearance. Music-font numeric ratios
  use the standard engraved digit and colon glyphs at staff-relative size.
  Number-only tuplets clear the beam at the printed label and nearby ink. Cross-staff tuplets
  follow the logical voice through native staff moves and MusicXML staff changes,
  retaining one label and suppressing automatic brackets over a continuous beam. [Nested example](../examples/tuplets.musicxml)
* [Four-voice rests](../examples/rest-voices.musicxml) shows how simultaneous
  rests occupy separate rows. MusicXML rest display steps follow the current
  clef. Native rest offsets, legacy positions and dot offsets move the printed
  symbols while retaining their rhythmic anchors.
* [Figured bass](../examples/continuo.musicxml) attaches to the next regular
  note on its staff. Stacks can change during a sustained bass. Figures
  accept accidentals, slashes and parentheses. MusicXML and MuseScore
  continuation lines stay on their own figure rows across system breaks.
  Native figures preserve the voice position, tick duration across measure
  boundaries, independent local clearance and continuation geometry, staff offset,
  size, row height, vertical alignment and color. MusicXML figure prefixes,
  numbers and suffixes can each retain their own font, size, color and relative
  coordinates, including note/staff-relative default positions, separately
  styled overstrikes and aligned continuation
  lines. Native figured-bass styles
  select raised numeral forms, while explicit MusicXML slash directions use
  the corresponding SMuFL combinations or a fitted stroke. MusicXML figure
  offsets, font size and color also affect the printed glyphs and held lines.
* Harmony displays MusicXML chord kinds, symbols, degree modifications and
  inversions. An explicit bass takes precedence over an inferred bass.
  [Chord symbols](../examples/chord-symbols.musicxml) share spacing between
  the staff and fret diagrams. HarmonyLayout raises accidentals and extensions
  while keeping the root and slash bass aligned. Authored horizontal, vertical
  and diagonal polychords and bass arrangements share one composite layout
  with the fretboard legend, including nested groups, custom separators and
  the alignment of individual chords in horizontal and vertical groups.
  Native chord symbols retain manual baselines, the vertical alignment style,
  and score-wide or local minimum clearance, plus authored horizontal chord
  spacing. Authored SMuFL tall chord
  parentheses retain their glyph rendering and baseline scale. Native capo
  display adds the correctly transposed fingering chord and spelled slash
  bass alongside the original symbol, without changing its semantic pitch.
  MusicXML chord and fretboard anchors may be positioned independently,
  while relative harmony offsets carry an otherwise unpositioned frame.
  Individual MusicXML components preserve their own family, size, weight,
  posture, color and relative offsets, including altered degrees and bass separators.
  Component default positions use the actual note and staff origins, with
  measured horizontal reservation and adjusted collision bounds.
  Explicit chord-quality symbols use the shared SMuFL glyph registry, with
  independent appearance in stacked degrees and Roman functions.
  Explicit native standard descriptors preserve serif text on a single baseline
  with measured optical ink bounds. Shared automatic chord baselines are
  constrained by notation at occupied chord spans.
  Native jazz descriptors select a handwritten font preference with baseline
  principal extensions, compound 6/9 spellings, compact suspensions and raised
  altered degrees. Installed and generic font
  fallbacks remain available.
  [Stacked degrees](../examples/stacked-degrees.musicxml) can use
  parentheses or brackets. The scene retains the chord text and the ranges
  that form each stack. Unrecognized names keep their original text.
  [Functional harmony](../examples/functional-harmony.musicxml) prints
  explicit Roman functions such as V7/ii with stacked inversion figures.
  Fractional roots, bass notes, Nashville numbers and stacked degrees use
  matching microtonal music glyphs when their alterations have an exact sign;
  unsupported tunings retain their written numeric value.
  [Number charts](../examples/number-chart.musicxml) raise chord extensions
  above numeric roots. Local major and minor keys apply to their own
  numeral group. Native chord labels center on the attack. MusicXML can
  request left, center or right alignment. Centered and right-aligned
  names may extend over a barline when there is room in the preceding
  measure. HarmonyFonts reads separate native family, size, weight,
  italics and color for standard and alternate chord symbols, Roman
  numerals and number charts. HarmonyPositions follows native above- and
  below-staff offsets. Underlines, strike-throughs and circular or rectangular
  frames also apply to raised chord extensions. Native chord alterations such
  as 7b9 use the flat or sharp sign.
  MusicXML harmony elements retain font attributes, color, alignment and
  default and relative position coordinates across raised extensions.
* [Fingerings](../examples/fingering.musicxml) preserve ordinary digits as
  searchable PDF text. Music symbols show plucking fingers, substitutions
  and alternate choices. These groups retain their label in the scene but
  print as outlines without a PDF text layer. Standalone string numbers
  appear in circles. A string paired with a fret supplies tablature instead.
  TAB clefs appear on the first system by default. Use print-object="yes"
  on the MusicXML clef or set hideTabClefAfterFirst to 0 in MuseScore
  to repeat the clef on later systems.
  MusicXML notation groups with print-object="no" leave sibling groups
  and note durations intact. The print-dot and print-leger attributes
  control dots and ledger lines independently of the notehead. Hiding
  a dot preserves the written rhythm and beam grouping.
* [Instrument techniques](../examples/techniques.musicxml) share note placement
  with string signs. Top and left half-closed holes use a generic half-open
  sign. Top and bottom half mutes use the left-half symbol.
* [StringTechnique](../examples/string-techniques.musicxml) uses the music
  font for bowing, harmonics, thumb position, snap pizzicato and stopped
  notes. An open string and a harmonic on the same note can share a circle.
* DrumMap reads staff positions, stem directions and notehead shapes from
  MuseScore instrument definitions. Kit changes use the active map across all
  voices, with line positions relative to each staff. Clefs follow explicit
  clef changes in the file. MusicXML unpitched display steps use the
  same centered grid. A native drumset without an instrument map uses
  standard positions for MIDI pitches 27 through 87. Explicit maps can select
  separate whole, half and filled symbols. They take precedence, with unspecified
  hits on the center line.
  The display step on an unpitched event does not identify its MIDI sound.
* Notehead selects duration-specific normal, X, circled X, plus, diamond,
  square, triangle, inverted triangle, rounded ti, slash and slashed glyphs.
  Shape notes include do, re, mi, both fa orientations, sol, la and ti.
  Other shapes include arrows, circled heads, circle dots, left triangles
  and historic diamonds. MusicXML `none` hides a head while retaining the
  stem and attack position. Custom kit symbols include slash X, ornate X
  and heavy X with a hat.
  MusicXML stem suppression and native `noStem` also remove flags and break
  beam groups. A MusicXML slash passage displays one slash per chord with
  optional stems. Native fixed lines position the head independently of
  pitch. Both paths preserve event durations and keep rests visible.
  [Cue notes](../examples/cue-notes.musicxml) retain their written duration.
  MusicXML cue notes and cue-sized types use the score's appearance percentage
  (70% by default). Native small chords, rests and individual heads honor
  `smallNoteMag`. A mixed chord shares one stem at the larger size.
  A MusicXML notehead with `parentheses="yes"` or a native ghost note
  draws parentheses around the head, its accidentals and its dots.
  Native `NoteParenGroup` members share a pair. Legacy left and right
  symbols are read separately. Parentheses on an accidental alone remain
  independent of the head.
  Stems attach to the head edges, with space reserved for projecting strokes.
  The slur fitter and geometry
  checks use the same head widths as the renderer. With Bravura, the
  standard filled head spans 1.27 staff spaces. Half and filled heads use
  108% of the base glyph size and whole heads use 105%. For aligned thirds,
  the engraver keeps that width and limits height to 98% of the original
  glyph so the outlines stay separate. The chord layout centres each head
  on its pitch and moves the stem to the outer edge.
  Flags, staff rules and stem thickness keep their original weight.
* Arpeggios reserves a shared column for rolled chords, then joins the marked
  notes across staves after vertical placement. MusicXML numbers are local
  to the part. Native spans are measured in voice tracks. Directional arrows
  and non-arpeggiation brackets use the same column as a plain roll.
  The music font supplies complete waves and arrow tips, fitted to
  the chord span. Native adjustments can lengthen or shorten each end
  independently. Spacing accounts for the width of arrows and hooks.
* Slides and glissandi keep their direction across system breaks. Labels follow
  the line on its first segment when there is space. The [gesture example](../examples/gestures.musicxml)
  shows the MusicXML forms. Native slides follow individual note links
  when several start on one chord. Trills and wavy glissandos repeat
  music-font segments. MusicXML dash lengths and gaps apply to slides,
  glissandos and jazz inflections. Dashed and dotted slides fit whole marks between
  the noteheads. The slide follows the pitch slope while clearing flags,
  displaced chord heads, dots and accidental columns at its endpoints.
* Accidentals resolves written changes across voices in musical time on the
  destination staff after staff moves.
  A tie into a new bar carries the pitch without repeating an automatic sign.
  The next attack restates the alteration or cancels it with a natural.
  Explicit reminders retain their parentheses or brackets. Custom color, size and offsets
  are preserved separately from spelling and tuning; avoiding a collision reserves the necessary width. Chord spacing
  accounts for the enclosure, ledger lines and wide whole-note heads.
  The [microtone example](../examples/microtones.musicxml) combines
  arrow accidentals, quarter tones, Turkish comma signs and Persian koron
  and sori. Native cent offsets stay separate from written spellings.
  MusicXML notes and custom keys keep fractional semitones. Provide an
  explicit sign for a tuning without an exact built-in spelling.
  Use `KeyStep.alteration()` for fractional keys. The older `quarterSteps()`
  accessor requires a whole number of quarter steps.
* Chord plans displaced seconds, accidental columns and dot positions.
  Accidentals use individual glyph widths and include enclosure space.
  Ledger lines can shorten their left overhang to clear nearby signs.
* Credits and Heading select first-page titles and bylines, with catalogue
  metadata as a fallback. MusicXML credit words and MuseScore title blocks
  keep bold, italic and point-size changes within a line. Heading converts
  points to staff spaces for the selected paper, wraps at whitespace and
  scales an oversized word as a unit. Titles default to regular weight.
  MusicXML `default-x` and `default-y` include corresponding relative offsets.
  The page margins constrain horizontal placement. Upper-half anchors reserve
  room above the music, and overlapping lines move down to clear earlier text.
  Font families still depend on the output device. Rights text follows
  the final system.
* [MuseScore frames](../examples/sections.mscx) on the first staff use
  `VBox` and `TBox` positions in the measure sequence. A frame between
  measures starts a system and stays with its opening notes across page
  turns unless a frame requests a page turn. Independent title, interlude
  and closing pages preserve their order and participate in page numbering.
  Closing frames without a page turn stay with the last system. Stacked frames keep
  their order. Frame margins use millimetres and ordinary frame gaps use staff spaces.
  Modern native title text keeps physical offsets, independent alignment, fixed or staff-dependent font sizes, and its nominal page frame height when music staff size changes.
  Native horizontal frames interrupt the staff without adding a measure. Their fixed widths and
  gaps participate in system breaking, optional headers restart the clef and key, and
  text or images occupy the frame. Zero and negative widths retain authored overlays.
  Horizontal frames nested inside a vertical frame share its bounds and preserve the frame-to-system clearance; leading, trailing,
  break-ending and mixed frame sequences retain source order and page breaks.
  Fixed vertical frames reserve at least their requested height. Auto-sized frames
  fit the text and use the saved height as a spacing preference. Native 2.x frames
  keep separate leading and trailing gaps. Native 3.x adjacent frame gaps add,
  while native 4.x adjacent gaps use the larger authored value. Modern empty
  auto-sized frames use the format's ten-space default, and explicit fixed heights
  remain intact. Inline
  raster images in native frames and timed image directions accept PNG or JPEG
  assets beside the score, inside a compressed score or as inline image data.
  Images retain authored sizes and offsets, with SVG embedding and PDF image masks.
  MusicXML credit images follow their page number and page-relative coordinates. External
  URLs and paths outside the score directory are not loaded.
* [Staff groups](../examples/staff-groups.musicxml) use braces, hooked brackets,
  square brackets or straight lines. Nested symbols reserve room beside the
  instrument names. MusicXML `group-barline` values of `yes` and `no` control
  joins between parts independently of the symbol. The engraver preserves
  joins within a piano part. `Mensurstrich` puts ordinary barlines in the gaps
  between staves, leaving repeat signs and explicit closing rules on the staff.
* PartNames handles full instrument names and abbreviations. Numbering keeps printed
  measure labels independent of zero-based event indices.
* HorizontalLayout uses current and legacy MuseScore measure stretch. MuseScore reads
  `measureSpacing` from embedded and packaged styles. Doubling a duration
  multiplies its nominal gap by this ratio, from uniform spacing (1) to
  proportional spacing (2). The default is 1.5. In tight written
  systems, it reserves space for short notes before distributing the remaining
  width. At a plain single barline ending a justified system, the last
  beat shares the pulse of the preceding notes. The adjustment protects
  the minimum gap and leaves compact lines, courtesy signs and the final
  system alone. On compact automatic lines it usually keeps 20% of the flexible
  space and a margin of 15% above the minimum rhythmic width. If the average
  column is narrower than a quarter note, the flexible share rises to 30%.
  A complete passage between meter changes can use more of that space while
  keeping the minimum widths for noteheads and signs. A run of whole-measure rests can contract while keeping each bar
  separately numbered and playable. On the final system, instrument names,
  signatures and music count toward MuseScore’s `lastSystemFillLimit`
  (default 0.3 of the printable width). Shorter lines keep a natural
  quarter-note gap of 3.5 staff spaces. The final barline can absorb
  trailing space while retaining clearance for the last note.
* StaffVisibility reads MuseScore’s empty-staff and first-system settings.
  Staff labels and brackets follow the visible staves. A hidden rest keeps
  its event coordinates on a visible staff for playback. Open slurs,
  hairpins, octave lines and lyric continuations keep their staff visible.
* Skyline compares overlapping columns of notation to determine staff and
  system clearance. The page planner can reduce whitespace before moving a
  system to the next page. On crowded written pages a second pass shares the
  shortfall across visible staves and system gaps, checking ink clearance
  again without changing the paper size or music scale. If staff clearance
  limits prevent some of that adjustment, one final pass distributes the
  residual over the system gaps on the affected pages. Automatic turns
  favor fuller early pages and discourage a final group that would leave
  over half a page blank. On automatically paginated multi-page scores
  without native staff spacing, each gap receives at most one extra fill
  allowance in source mode. On a sparse final page, only the extra weight
  above one share per inner staff gap contributes to system expansion.
  Written distances and clearance still apply.
* MuseScore page layout reads `staffDistance` and `akkoladeDistance` for
  ordinary and braced pairs. Vertical spread bounds these preferences with
  `minStaffSpread`, `maxStaffSpread` and `maxAkkoladeDistance`. On pages with written turns,
  `spreadSystem` can tighten ordinary and braced gaps together to leave
  more room between systems, up to `maxSystemSpread`. On roomier written
  pages in either format, unbraced staves without a written distance share
  spare height with the system gaps. A piano brace keeps its preferred
  distance even when the soloist above it gains more room. Ink clearance
  can widen a pair beyond its preferred gap. Grouped ensemble spread distributes weighted shares across ordinary, bracketed and braced staves, respecting visible staff rows, authored turns and the source page fill limit. Native `distOffset` shifts the
  default gap above a staff. The largest `vspacerDown` or `vspacerUp` within a
  system sets a minimum. A `vspacerFixed` replaces the preferred gap, subject
  to clearance for headers and music. When space is tight, the planner
  can reduce the upper and lower staff borders to preserve system spacing.
* Pitched staves support one to seven lines. Changes to the line count
  move ledger lines, rests and barline ends with the visible staff.
  StaffRules preserves individual MusicXML line widths and hidden
  lines, including dotted and dashed patterns. Native invisible staves can hide rules and ledgers while
  leaving notes and clefs in place.
* Layout shares horizontal positions across staves and balances system widths.
  When a key signature leads directly into the music at a system opening,
  the first attack can use half a staff space of extra separation, plus
  the difference in glyph width when the key ends in a sharp.
  Opening accidentals and grace notes can use some of this space. Initial
  time signatures contribute their own right margin. Later meter changes
  and opening repeats retain their clearance. The adjustment redistributes
  space after line breaks are chosen.
  On expanded lines, short tuplets and thirty-second notes follow the
  rhythmic ratio once the gap clears the noteheads. The minimum clearance
  stays fixed as the line stretches.
  Accidentals and dots share part of the rhythmic gap. On an even run
  with room for an accidental, the sign fits inside the beat. Narrow
  gaps expand to protect the sign and the preceding head. When the next
  attack is more than a quarter note away, the gap absorbs more of the
  first dot, including at a barline.
  When another voice enters before the shortest note at the previous
  attack ends, the gap uses the elapsed fraction of that note’s width.
  Dots can share space with notes on a separate staff. When a line is
  tight, neighboring notes that share a ledger line get a larger share
  of the available space without forcing an extra system.
  Grace notes use part of the preceding beat so that the main notes stay
  aligned with the pulse. Tight lines preserve the gap into the grace group.
  The minimum space for symbols stays reserved. A single barline also
  receives room for the half of its stroke inside the measure.
  Where a warning time signature is visible, automatic breaks favor starting
  a line in the new meter. The planner discourages a single changed measure
  followed immediately by another warning at the end of the line.
  SystemLayout reads MusicXML system margins, top and inter-system distances,
  and gaps between staves. A print override applies to the system beginning
  at that measure. The next system uses the score defaults again. Margins
  leave room for instrument names. Page layout treats vertical distances
  as preferences, expanding for ink clearance and tightening on crowded pages.
  With written page turns, a note on or beyond the third ledger line requests
  extra clearance only where its head faces the neighboring staff. Text and
  notes elsewhere in the system keep their own spacing.
* Pagination balances whole systems between explicit page breaks, preserving
  slur continuations, brackets and playback coordinates. On scores without
  written page turns it considers outer staff margins and the requested
  distance between staff rules when choosing turns. A shorter final page
  can avoid crowding earlier pages. It reserves room for
  ink above and below the outer staves, then distributes spare page height
  to even out system gaps within the score’s spacing limits.
* Missing MusicXML note types can be recovered from an exact duration,
  including dots and tuplet ratios. Timing stays in the original divisions.
  MusicXml respects the exporter's beam declaration. When it is absent,
  a complete primary beam marks that voice as explicitly beamed throughout
  the part. Untagged short notes in that voice retain individual flags.
  Grace groups and other voices can still use automatic beaming.
* Notation shortens outward stems and reserves room for flags and inner beams.
* ExtensionReader pairs MusicXML trill marks with wavy lines, connects words
  to dashes within a direction and reads pedal signs, brackets and changes.
  [Direction brackets](../examples/bracket-lines.musicxml) use a separate
  numbering sequence from dashes. Their start and stop independently select
  up, down, both, arrow or no end mark. DirectionLine keeps the opening
  stroke across systems and allows custom hook lengths and dash spacing.
  The final dash fits against the closing mark. Explicit changes of style
  on a MusicXML continuation are ignored.
  ExtensionReader also reads modern MuseScore Pedal, Trill and TextLine spanners. Adjacent
  slanted pedal hooks at one beat become a single change notch.
  ExtensionLines tracks numbered MusicXML spans per staff. It reserves space
  around the music, prints the label once and carries the line through system
  and page breaks. A wavy-line stop includes the attached note. Native
  text lines use linked musical locations to pair overlapping spans. Their
  vertical, slanted and double hooks and open or filled arrows appear only
  at the original endpoints. Continuation and end labels are independent
  of the opening words. Hiding the stroke retains its labels. A short line
  can move its words to a separate row to preserve the hooks. Labels
  wider than the system wrap at word boundaries. A single oversized
  word scales down to stay inside the margins.
  NativeSpanners pairs pedals, trills and text lines by their linked musical
  positions, so overlapping spans on one staff can end independently.
  [Pedal hooks](../examples/pedal-hooks.mscx) demonstrates vertical, slanted,
  double and open ends. Native lines keep their hook lengths, stroke width
  and dash pattern. At a page turn, the line continues without a new hook.
  [Pedal Study](../examples/pedal-study.musicxml) shows MusicXML damper and
  sostenuto signs in full and abbreviated forms. A release star can replace
  the closing hook. Discontinue and resume leave the line open without a
  lift or downstroke. These are print instructions and do not alter playback.
  [See the four-measure example](../examples/echoes.musicxml).
* Directions imports timed expressions, staff text and system text. NativeText
  shares MuseScore inline formatting with lyrics. Adjacent MusicXML words
  with boundary whitespace or explicit whitespace preservation are treated
  as one phrase unless the next word has its own position. SVG and PDF
  retain bold, italic and size changes. Expressions preserves explicit line breaks.
  Adjacent staff directions can reuse a row once the preceding label clears.
  Staff words, expressions, plain tempo labels, rehearsal marks and system text
  honor MusicXML measure-relative horizontal anchors, staff-relative vertical
  anchors, relative offsets and alignment, as well as native per-item offsets
  and alignment. Placement still clears the notation. A rehearsal
  mark at an opening repeat is centered over the repeat sign.
  Instrument symbols use the same spacing rule in a separate set of rows.
  Long, unframed single-line directions near the right edge wrap at word boundaries
  to keep the first line close to its beat. A wrapped Scene.Label retains its
  original content and stores the display rows and line spacing separately.
  Dynamics, hairpins, pedal and instruction lines, trill extensions and octave shifts retain authored colors.
  Native octave lines retain explicit start and continuation labels, stroke widths, dash styles, hooks, music symbol size, line visibility and the final horizontal anchor offset.
  Expressions reserves space for the entire block and splits hairpins
  across systems. Each segment keeps a full opening on its wide side
  and leaves the narrow end open at a break. MusicXML wedge endpoints
  honor explicit measure/staff coordinates and relative offsets, including
  diagonal wedges. Native hairpins retain style positioning and per-system
  fragment offsets, endpoint lengths, vertical alignment and automatic placement.
  Continuation directions retain their spread, color and
  line appearance across system or intermediate segment boundaries. Octave shifts use SMuFL signs
  for 8, 15 and 22 above or below the staff. Numbered MusicXML octave ranges track each
  voice independently, including written-time offsets and nested scopes. A hidden scope still
  determines written pitch without printing its bracket. MusicXML dash lengths, gap lengths,
  symbol size and authored coordinates are retained. MuseScore's ottavaNumbersOnly
  style and each sign's numbersOnly override control suffixes. Native continuations repeat their style label and retain authored overrides. Explicit MusicXML continuation directions also repeat the opening label. Each dashed line fits whole dashes between its ends, so the
  final dash meets the closing hook. Octave lines ending on
  a downbeat close before the barline and any courtesy clef. System
  numbers reserve space above the staff for overlapping rehearsal marks.
* Enclosure reads the MusicXML shape on rehearsal marks and ordinary words.
  MuseScore rehearsal marks inherit the score's font and frame settings.
  Individual marks and staff text can override the frame type, padding,
  stroke width and corner rounding. TextFrame measures the whole block,
  including styled lines, so layout, SVG and PDF share one outline.
  [Rehearsal marks](../examples/rehearsals.musicxml) shows each enclosure
  and an italic instruction below the staff.
* DynamicGlyph shares 30 SMuFL symbols between layout and drawing. Rounded
  Bravura ink bounds include left overhangs and descenders. Between joined
  staves, a dynamic clears the opening rule while retaining its original
  onset for alignment with hairpins and expression text. Native dynamic placement,
  appearance size and authored color are retained. MusicXML dynamics retain
  font size, explicit position and relative offsets. Hairpins leave
  0.9 staff spaces beside a dynamic by default. Native scores can specify
  a different gap. The arms clear intervening barlines and align with
  lowercase letters when the notes allow. A short wedge can move to a
  separate row to keep both signs legible. Other fonts may need different
  bounds. Unrecognized dynamics use bold italic text.
* WedgeStyle preserves the open height, circled tip and dashed or dotted
  arms of a hairpin, including native wavy strokes. A split wedge carries the circle only on its closed
  end. Native text crescendos and diminuendos keep their labels and
  continuation lines.
* StaffShift moves notation
  and anchors together for vertical clearance.
* Scene stores vector primitives and anchors indexed by staff, measure and event.
* Drawing converts a scene into paths and styled text shared by Svg and PdfDrawing.
  Pdf writes the page tree, compressed streams and reusable symbol outlines.
  If the first available font in an authored list lacks a character,
  PdfDrawing checks the remaining families and a logical font for
  that character, retaining the surrounding text in its original face.
  PdfText maps grapheme clusters to Unicode and uses the advances from the
  same shaped text as the outlines. Its Type 3 glyphs add no visible ink.

Regression accepts additional trusted local score paths to check event coverage,
anchor bounds and rhythmic alignment. Keep private scores and renders outside Git.

## Coverage and limitations

The prototype supports conventional G, F and C
clefs, basic signatures, notes, chords, rests, grace spacing, ledger lines,
selected articulations, explicit or inferred beams, grace slashes, slurs and ties. Unsupported markings can
currently be omitted. Use trusted input only. Do not use for performance editions yet.

## Verification

Run `python -B tools/check_polyphony.py --font Bravura.otf` after compiling the test
classes to generate 660 deterministic multivoice scores, including cross-staff beams, mixed
tuplets, dotted rhythms, grace notes and cues, and audit their notehead, rest,
flag, stem and beam ink. Same-direction coincident shafts and
flags attached to the same printed shaft are recorded as shared contacts;
other outline intersections fail the audit. The same run compares all slur
and tie outlines in the generated scores.

Run `java -cp build org.scoreengraver.CurvePairAudit build/paths.txt` to
check curve-to-curve clearance on a separate score corpus. The audit uses
the filled and stroked paths produced by the renderer and records shared
tips separately. Append `--reflow` to check automatic system breaks.

Use `java -cp build org.scoreengraver.Compare reference.musicxml score.mscz score.mxl`
to compare staff signatures, written pitches, notehead shapes, tuplet boundaries and ratios, onset times, durations and grace order.
This also checks lyric text and onset, barlines, repeats, endings, chord names,
chord offsets, fret diagrams and staff grouping independently of layout, voice numbering and
note order.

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
to run both comparisons across a library. Each UTF-8 row contains the input
path followed by its SVG page paths in page order, separated by tabs. Give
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

Use `java -cp build org.scoreengraver.Corpus build/paths.txt` for a private UTF-8
list of input paths, one per line. This checks parsing, event anchors, bounds and
simultaneous timing, page boundaries and preservation of drawing operations.
It checks printed augmentation dots against notehead ellipses within each
system. The library replay covered 9,621 dots. The check ignores stems, flags
and other symbols near the dot. It does not compare to a reference.
Append `JUSTIFY` or `RAGGED` to exercise a final system override. Both
in an earlier run passed on all 184 files with 155,587 anchors and 709 pages each.

Run `java -cp build org.scoreengraver.InkAudit Bravura.otf build/paths.txt`
to check printed outlines in page coordinates. The audit compares noteheads,
accidentals, rests, augmentation dots, flags and stems against each other
and against vertical rules at least 1.9 spaces tall and 0.15 spaces thick.
It permits stem attachments at head edges and flag origins, and contact
between two heads only inside a shared stem. The audit also compares beam
polygons with glyphs (including clefs) and short horizontal ledger rules
with each other, upward flags and accidentals. It does not check text or
the distance between nonintersecting shapes.

Run `java -cp build org.scoreengraver.BreakAudit build/paths.txt` to compare
system and page starts with the imported measure boundaries. Append
`--staves=keep-first` to check the compact layout. Each check
excludes scores with no explicit breaks of that kind. Additional breaks
can be necessary when the music exceeds the available space.

Append `--reflow` to remove forced system and page breaks in memory for
a separate automatic layout test. It retains keep instructions and counts
each paired curve once per system boundary it crosses. Across 184 private
scores, automatic reflow produced 3,224 systems and 287 curve crossings
on 521 pages, with 155,587 event anchors. The normal import preserves written breaks.

Both runs also compare automatic turns with at least a quarter note of
shared silence. With written breaks retained, the rest preference improved
the count from 0 to 1 out of 28 automatic turns. In the reflow test, it
improved from 13 to 45. The original layout had 337 automatic turns.
Neither run changed page counts when the rest preference was enabled.

Use `--reflow` with InkAudit, SpanAudit or paged SlurAudit to check the
automatic layout. The same score list can test both the written and
automatic line breaks.

Run `java -cp build org.scoreengraver.SpanAudit build/paths.txt` to count
fragments independently for each system. It counts jazz inflections once per chord
and follows each row of figured bass. The check pairs imported endpoints
and includes continuations across line breaks. Hairpins and octave lines
ending at the next downbeat close on the preceding system. The library
check covered 4,308 slur, 4,738 tie, 66 slide, 142 hairpin and 199 octave
fragments, plus one let-ring arc. No final-bar ties remained open.
The audit also checks pedal, trill and text line fragments.
The private library had none of these three types. Eight additional test
inputs covered eleven pedal, four trill and twenty text line fragments.
Counts alone cannot verify the shape or location of each span.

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
A missing, unreadable or reversed output slur outline fails the shape check
when encountered. Use SpanAudit to detect omitted segments.

In the current 184-score run, all 4,308 slur outlines passed. Of the 2,239
slurs at least four spaces wide, none exceeded a mean tip angle of 50°.
The paired comparison against MuseScore measured a mean arch-height error
of 0.091 staff spaces across 3,931 slurs on 696 comparable pages. A high arch
can be necessary to clear intervening notes.

Use `python tools/slurs.py build/references.tsv --ties` to compare tie
outlines without let-ring marks. Across the same 696 pages, 4,305 paired
ties have a mean arch-height error of 0.045 staff spaces.

Add `--ties` to the SlurAudit command to check ties instead. The tie audit also estimates clearance at
dot and accidental centres and flags level tie crests within 0.15 staff spaces
of a staff line. Use `SpanAudit` to check tie fragment counts. These checks
cannot establish optical quality or detect spans omitted during import.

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
count from the Java layout. The trace skips scores that hide staves and
reports how many files it could trace. The reference must also use a fixed
staff roster in the same order. The trace sorts heads
left to right, grouping centres rounded to a tenth of a staff space, then
compares height and size class. It cannot distinguish equivalent heights in
different clefs, confirm rhythm or identify hidden staves. It leaves the
strict row comparison and exit status unchanged for a valid roster.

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

MuseScore import covers written and concert pitches, including legacy direct measure
events, and numbered tablature with explicit strings and frets. For MuseScore
2 files, LegacySlurs pairs chord references by ID on each staff. Same-voice
slurs can overlap and continue across systems. The importer honors explicit
`up` and `down` directions, skips unmatched endpoints and fits the curve
to the current layout.
[Manual slur example](../examples/manual-slur.mscx) applies native
`SlurSegment` offset data to the current layout. The two tips and two
Bézier controls can move independently in staff spaces. Segment translation
and fragment indices are preserved, including a legacy position field.
The rendered curve uses independent control arms, so its collision
geometry follows its final centerline. These relative offsets can produce
a different absolute shape if the score reflows or the automatic curve
differs from MuseScore's. If offsets reverse the endpoints or controls in
a new layout, the engraver keeps the curve left to right.
In a controlled MuseScore 4.7.5 SVG comparison, a one-space offset to the
left control point and a one-space translation each produced the same
relative coordinate changes in both engines. [MusicXML authored slurs](../examples/xml-slur-coordinates.musicxml)
sample absolute and relative tip positions, separate incoming and outgoing
Bézier controls, orientation, and an intermediate point inside a system.
The same coordinate model applies to ties. Controls use tenths relative
to their respective tips, with positive MusicXML y directed upward.
An explicit intermediate point joins adjacent curves and inherits the
preceding line style when unspecified. Plain continuation tags retain the
logical slur without adding a point.

Deprecated division-based Bézier offsets are converted to quarter-note
distances and interpolated on the printed rhythmic grid, including
across measures. Explicit `bezier-x` values take precedence. A
continuation on the opening downbeat of a new system supplies its incoming
control to the previous system's closing curve and its outgoing control
to the next system's opening curve. The two fragments retain their staff
coordinates without adding a tiny arc at the first note.
[System continuation example](../examples/xml-continued.musicxml).
NativeSpanners matches modern slur endpoints using the saved voice and
measure offsets, fractional time and grace note index. This lets two slurs
cross, start together or share a destination. When location data is absent,
the most recent open slur in the same voice ends first.

[Answering Voices](../examples/voices.musicxml) shows a slur in each direction
between two voices on one staff. Native and MusicXML imports follow musical
time even when the second voice is stored after the end of the first. Isolated flags
clear displaced heads, augmentation dots, split accidentals and neighboring shafts;
coincident same-direction stems retain the shared visual stroke. Automatic rests clear neighboring isolated shafts and flags while retaining written offsets, and displaced noteheads, shafts, flags, and split accidentals clear adjacent voices. In polyphonic passages, beam stacks can move in either direction to clear neighboring heads, rests, dots, isolated flags and other sloped beam stacks while maintaining stem clearance, including a measured inter-staff corridor for cross-staff beam groups, and automatic rests follow the final shaft geometry with their dots and rhythmic anchors.
MusicXML slurs use the written number and prefer a matching voice if that
number is reused simultaneously. [Changing Hands](../examples/hands.musicxml) moves
each phrase between piano staves. CrossSlurs pairs the ends within each part
in musical order and fits the curves after staff spacing. MuseScore can encode
the change with a staff move or a link to a different staff. Both are covered
by synthetic tests. Dense crossings and legacy markings still need visual review.
Compressed files require a container manifest. Score XML is limited to 32 MiB.

All 497 written page breaks remain in place across the current 168 comparable
scores. The default layout matches the written turns on 150 scores with 34
additional turns. With `--staves=fit`, 151 scores match and the additional
turns decrease to 24. Combining `--staves=fit` with `--fit-staff-mm=6.5`
matches 161 scores and leaves 13 additional turns. These counts compare
against the source instructions and can be reproduced with `BreakAudit`.
Automatic system breaks can change page counts. One legacy piano score
without authored breaks spans six pages in both engines, with 29 systems
here and 27 in MuseScore.

Remaining work includes complex voice crossings, additional
spanners, specialty percussion heads and advanced tablature. Parity requires both structural checks and visual comparison with
MuseScore on representative scores.

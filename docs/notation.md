# Notation reference

[Guide](README.md) · [Examples](../examples) · [Engine architecture](architecture.md) · [Tests](verification.md)

Find a marking, open its example and follow the linked Java classes to see how it is read or drawn.
The examples follow written order. Consult the [layout guide](README.md#output-formats) for settings that affect the whole page.

| Topic | Jump to |
| --- | --- |
| Reading a score | [Time](#score-files-and-musical-time) · [Repeats](#barlines-endings-and-measure-repeats) · [Tempo](#tempo-and-navigation) · [Instruments](#instruments-and-durations) · [Meter](#time-signatures) · [Clefs and keys](#clefs-and-signature-changes) |
| Rhythm | [Voices and beams](#voices-stems-and-beams) · [Tremolos](#line-weights-and-tremolos) · [Tuplets and rests](#tuplets-and-rests) · [Staff moves](#counted-rests-and-staff-moves) |
| Pitches and technique | [Accidentals](#accidentals-and-chords) · [Articulations](#breaths-fermatas-and-articulations) · [Fingerings](#fingerings-and-playing-techniques) · [Drums](#drums-and-noteheads) |
| Lines and expression | [Slurs and ties](#slurs-and-ties) · [Authored offsets](#authored-curves-and-cross-staff-phrases) · [Slides](#arpeggios-and-slides) · [Pedals and trills](#pedals-trills-and-text-lines) · [Octaves](#octave-shifts) · [Directions](#directions-and-expressions) · [Dynamics](#enclosures-dynamics-and-hairpins) |
| Voice and harmony | [Lyrics](#lyrics-and-styled-text) · [Chords](#chord-symbols) · [Figured bass](#figured-bass) |
| Guitar | [Tablature](#guitar-bends-and-tablature) · [Bends](#guitar-spanners) · [Fretboards](#fretboard-diagrams) · [Instrument diagrams](#instrument-diagrams-and-system-layout) |
| Layout | [Titles and frames](#titles-credits-and-frames) · [Staff groups](#staff-groups-and-part-names) · [Horizontal spacing](#horizontal-spacing-and-visibility) · [Vertical spacing](#vertical-spacing-and-staff-size) · [Pagination](#page-breaks-and-inferred-durations) · [Drawing](#scene-coordinates-and-drawing) |

## Score files and musical time

[`ScoreFiles`](../src/org/scoreengraver/ScoreFiles.java) dispatches plain and compressed
MusicXML and MuseScore files. MusicXml and MuseScore share one score model with rational
quarter-note time. Divisions converts decimal MusicXML durations and offsets to fractions,
including changes of resolution within a measure. The reduced numerator and denominator must fit
in signed 64-bit integers.

## Barlines, endings and measure repeats

[`BarlineStyle`](../src/org/scoreengraver/BarlineStyle.java) tracks native widths for light,
heavy and double rules and the gaps between strokes and repeat dots. Older scores keep their
narrower defaults. Dashed and dotted rules follow the stroke weight. Short barlines and ticks
span only part of the staff.

[`FormReader`](../src/org/scoreengraver/FormReader.java) merges repeated staff markings into
shared barlines and alternate endings. Barlines draws paired rules, repeat dots and ending
fragments across systems and page turns. These symbols describe the printed score. Playback
anchors follow written order without expanding repeats.

[`MeasureRepeats`](../src/org/scoreengraver/MeasureRepeats.java) draws staff-specific one-, two-
and four-bar signs in MusicXML and native scores. Complete groups retain their source events. A
rest under a repeat sign does not count as silence for page turns.

## Tempo and navigation

[`Metronome`](../src/org/scoreengraver/Metronome.java) reads MusicXML beat units from breve
through 1024th, including multiple dots, parentheses and beat-to-beat equations. MuseScore tempo
and staff text use the same note symbols. Both renderers switch fonts within a phrase. PDF
selection maps music symbols to Unicode note values through 128th notes and spells out shorter
values. The [tempo example](../examples/tempo.musicxml) includes a double-dotted sixteenth. The MusicXML importer in MuseScore 4.7.5
kept one dot when saving that example, so tests check both dots directly against the source.

[`MetricModulation`](../src/org/scoreengraver/MetricModulation.java) keeps the written rhythms
on each side of a MusicXML metronome relation separate from the notes on the staff. MetricLayout
uses the same beam, tie and tuplet drawing operations as the score. It reads explicit beam
levels and hooks, tied beat units, brackets, ratio labels, parentheses and arrows. A group moves
with the staff and reserves space above or below it without creating playback anchors.

**Nested tuplets.** Nested pulse tuplets stack from the innermost group out. Adjacent groups
share a row.

**Line breaks.** Long equations wrap at the equals sign, then between independent
beats. If a single beam, tie chain or tuplet exceeds the available width, the entire equation
scales to fit. [Swing example](../examples/swing.musicxml) passed MusicXML 4.0 schema validation
and was checked in SVG and PDF. The MuseScore 4.7.5 command-line import timed out, so there is
no native reference comparison for this file.

[`Navigation`](../src/org/scoreengraver/Navigation.java) draws segno and coda signs from
MusicXML directions and barlines, MuseScore markers and embedded staff symbols. MusicXML direction
signs and return instructions keep their written beat, color and positioning. Barline signs use
full-size repeat glyphs. Native markers and jumps preserve named text styles, local offsets,
frames and literal music signs. Marker types retain their opening or closing
barline placement. Files written before native format 4.60 infer the type from the saved label;
modern untyped markers attach to the closing barline. Mixed text and
symbols follow their authored formatting and reserve space together. MusicXML sound attributes
alone add no printed instructions. Playback anchors stay in written order.

## Instruments and durations

[`InstrumentTrack`](../src/org/scoreengraver/InstrumentTrack.java) indexes MuseScore instrument
changes by measure and beat. Changes apply to every voice and staff in the part, even when the
label is hidden or appears after affected notes in the XML. Written mode uses the instrument
interval and the saved written spelling, clef and key. Concert mode keeps sounding pitches.
System labels in both modes use the instrument active at the first beat. A change later in the
bar updates the next system's abbreviation and indentation. An omitted abbreviation leaves that
part unlabeled on subsequent systems. MusicXML already supplies written notes, keys and printed
directions, so its playback transposition does not shift those notes again.

[`Durations`](../src/org/scoreengraver/Durations.java) reads written note and rest values from
whole through 1024th. [Short values](../examples/short-values.musicxml) shows both flag
directions beside their matching rests. Additional flag strokes extend away from the head.
Beamed stems make room for the stacked beams toward the head. Automatic beam direction follows
the extremal pitch, then the signed distances of distinct staff positions in a balanced group.
Repeated notes do not add weight. Written stem directions take priority.

## Time signatures

[`MeterReader`](../src/org/scoreengraver/MeterReader.java) preserves common and cut time in
MusicXML and MuseScore files. A single additive numerator such as `3+2` over 8 controls the
printed grouping and automatic beams. Written beams take precedence.

**Display labels.** MuseScore display labels must agree with the stored fraction to affect
grouping. MusicXML can also combine fractions with distinct denominators. The layout prints each
fraction and uses their combined duration for rhythmic spacing, with automatic beams following
the component beats. [Composite meter example](../examples/composite-meter.musicxml) renders 2/4
+ 3/8 and 3/8 + 2/4. MuseScore 4.7.5 imported only the final fraction of each signature.

**Native meter labels.** Labels can use numeric rows, addition, multiplication,
parentheses, common fractions and common or cut time. Native time signatures also retain
independent horizontal and vertical scaling, row separation and vertical offset. Unsupported
text falls back to the stored meter. MusicXML single-number, note and dotted-note symbols and
all five fraction separators are shown in the
[meter display example](../examples/meter-display.musicxml). These presentation settings leave
the metrical fraction and event timing intact.

**Interchangeable and hidden meters.** [Interchangeable meters](../examples/dual-meters.musicxml) pair a primary signature with an
alternate display. The primary signature governs timing. Hidden signatures keep their timing
without printing a warning or opening symbol. Empty senza-misura entries suppress the signature
and retain the previous timing grid. Free-time playback is outside this support.

**Single numbers.** Native MuseScore single-number signatures are also recognized. In the
[meter display example](../examples/meter-display.musicxml), MuseScore 4.7.5 preserved the first single number but did not preserve the note
symbols or separators.

## Clefs and signature changes

[`SignatureTrack`](../src/org/scoreengraver/SignatureTrack.java) merges timed clef, key and
meter changes across voices. Signatures reserves shared columns and draws cancellations and
compact changes. MusicXML clefs with `additional="yes"` appear locally and leave the primary
clef in effect. The display uses the sign's default line, vertical placement and authored size,
including grace-cue scaling. A clef without a staff number applies to the first staff of its
part. Modern native scores with an implicit opening meter keep its timing
without printing an unauthored time signature. A later explicit meter can print the same fraction.

**Order at a barline.** By default a new clef precedes an ordinary barline. The key and meter
follow it, aligned across staves even when just one clef changes. Closing repeats precede these
changes and opening repeats follow them. A clef marked for placement after the barline follows
the opening repeat. At a line break it follows the outgoing full-size clef on the new line.

**Repeated signs.** MuseScore can suppress repeated header clefs and keys independently. Its key
and meter settings select double barlines for every change, only for a printed warning, or
never. Explicit barlines take precedence.

**Courtesy signs.** At a system break, the warning clef precedes the barline and the upcoming
key and meter follow it. A warning meter uses its own side bearings at the end of a line. When
the clef changes on just one staff, [notes on a different staff](../examples/changes.musicxml)
can use the same horizontal space inside a measure, at ordinary barlines, and at system breaks.
Repeat signs retain their own space.

**Clearance.** Layout checks each affected chord before widening the rhythmic gaps, including on
compressed lines. Lyrics and chord diagrams retain their end clearance. Beams and text use the
full clef height, including octave numbers. Cancellation naturals appear once. MuseScore style
settings and individual courtesy switches can suppress these warnings.

**Clef size and register.** [Clef registers](../examples/clef-registers.musicxml) include single
and double octave shifts. Mid-system and courtesy clefs default to 80% of full size. MuseScore’s
smallClefMag overrides that scale. Hidden clefs and keys still determine note heights and
accidentals without consuming a column for the hidden sign.

### Key changes

[Key changes](../examples/key-changes.musicxml) respect native keySigNaturals
and MusicXML cancel placement on either side of the new key or before the barline. By default, a
change to no sharps or flats prints naturals. [Custom keys](../examples/custom-keys.musicxml)
preserve each sign and its written octave. The accidental applies to that note name in every
octave until the next key change.

## Lyrics and styled text

[`LyricLayout`](../src/org/scoreengraver/LyricLayout.java) carries syllables, word hyphens and
sustained syllables across systems. A verse can override the note’s print-lyric setting,
including on an invisible note. Underlay tracks staff, verse and side. Alternating native voices
can share a verse row when their sung intervals do not overlap, including timed extenders
through a barline or system break. A hyphen connects its own voice, and a syllable from another
voice on the shared row can terminate that connection. Coincident voice streams retain separate
rows. Missing native verse
ordinals reserve their row space. Lyrics on centered measure rests follow the printed rest.
Chord diagrams have their own rows.

**Syllable spacing.** During line breaking and justification, only labels in the same row need
to clear one another. The [two-verse example](../examples/verses.musicxml) shows how the rows
share note positions. A centered syllable can extend below the staff header or into unused space
before a barline. A hyphen carried across a break can share that margin with its syllable.
Native syllables with internal line breaks form a centered block with a single enclosing frame.
Long syllables may use the free space at the beginning of the next bar on the same system.
Identical chord-member lyrics share one printed caption. Distinct words on the same chord
retain their source order and receive separate rows.

**Extenders.** Sustained syllables and chord diagrams retain their clearance. Native integer
and fractional melisma durations end on the last applicable sung attack, with connection colors
inherited from the originating syllable. A native hyphenated syllable can use melisma alignment
when an intervening sung attack has no syllable. Native unforced extenders reserve space at the
lyric endpoints and preserve intermediate attacks. Forced extenders retain their minimum line
length. MusicXML explicit and legacy untyped extenders can end at the last applicable sung
attack before a new syllable without padding the following bare attack. Explicit extender colors
are kept independently of lyric text color. TextMetrics estimates Latin lyric advances by
letter width, positions hyphens and
reserves vertical clearance for the staff below.

[`StyledText`](../src/org/scoreengraver/StyledText.java) keeps changes of weight, italics and
numeric point size within a syllable. MusicXML text and elision elements and MuseScore inline
tags produce the same runs. SVG uses a single anchored text element with spans. PDF shapes the
full syllable as one attributed string. The tallest run in each verse sets its clearance.
MusicXML elisions retain written text and whitespace or use the named SMuFL elision glyph.
Native inline music glyphs retain verse-specific musical-symbol size and per-lyric overrides
independently of the lyric's ordinary text size.
MusicXML lyric-font defaults can select a verse by number or name. Native scores supply odd and
even verse styles, including legacy named odd/even text styles. Font family, size, weight,
italics and text decorations follow the run
styles. MusicXML lyric and text colors and native per-item colors are retained in SVG and PDF,
including alpha and inline color changes.
A MusicXML lyric without explicit placement uses a positive sum of default and relative vertical coordinates to
select the above-staff row. Explicit placement continues to select its authored side.

## Counted rests and staff moves

When MuseScore requests counted rests without storing display measures, RestGroups finds runs of
full-measure silence and applies the minimum length and manual rest breaks. Explicit rest groups
take priority. RestGroups checks silent spans against all staves, explicit breaks, signatures
and repeat boundaries before folding them. MuseScore display measures do not advance the
timeline. Each real measure retains its playback anchors.

[`StaffMoves`](../src/org/scoreengraver/StaffMoves.java) transfers native chords, rests and
their attached marks between staves after reading both voices. PartPlacement uses numbered voice
tracks and explicit staff distances to resolve MusicXML octave and rest placement.
OctavePlacement follows the shifted voice when every pitched attack in a closed octave span
moves to one unambiguous staff. Mixed passages keep their original bracket. Playback positions
stay unchanged. LegacyBeams translates numbered groups into beam markers. BeamLinks keeps
attacks together across piano staves. CrossBeams reserves space between the staves using the
beam slope and minimum stem lengths. Each hand's contour contributes to the slope. Opposing
contours give a level beam. [Piano example](../examples/cross-staff.musicxml)

## Guitar bends and tablature

[`Curves`](../src/org/scoreengraver/Curves.java) pairs numbered MusicXML hammer-ons and
pull-offs by voice and draws a single labelled arc when a slur joins the same two notes. A
continuation clears the actual string count and repeats no label. Open strings and plucking
fingers attach to their note.

[`Bend`](../src/org/scoreengraver/Bend.java) reads positive MusicXML bend amounts in semitones
and MuseScore `Bend` points in hundredths of a whole tone. BendLayout leaves room beside the
fret for the arrow, hold or release and prints the amount in whole tones. Consecutive equal
points share one level. This covers the printed shape only. Vibrato and exact point timing
remain outside this reader.

[`TabStyle`](../src/org/scoreengraver/TabStyle.java) keeps MuseScore string order, line
distance, fret alphabet, line masking and rest visibility with each bar through reflow. The
printed label leaves the numeric fret and playback pitch intact. Linked fret styles preserve the
authored font family, size and flags with portable fallbacks.

[Tablature rhythm](../examples/tab-rhythm.mscx) shows duration symbols above a stemless staff.
Rhythm stems can sit above or below the staff, start at the frets or stay hidden. Modern, French
and Italian duration symbols retain repeated-value rules, dots, long values and their separate
staffless rhythm rows. Native four- and six-string serif TAB clefs retain their distinct glyph
shapes. Fret articulations, single and alternating tremolos, numeric ties and let-ring ends
follow their own printed geometry.

## Instrument diagrams and system layout

[`InstrumentDirection`](../src/org/scoreengraver/InstrumentDirection.java) builds harp and
accordion diagrams and places performance signs. Native text can mix music symbols with words.
Written harp pedal changes keep the named pedals on their original rows. Percussion uses named
music glyphs for instruments, beaters and playing positions, with text for unsupported
combinations. ExtendedTechniques registers additional bowing, guitar, harp, percussion, wind,
keyboard, vocal and accordion symbols. Note-attached symbols keep the event they belong to when
two voices share an onset. Technical and instrument glyphs retain authored colors and sizes,
including composite signs.

[`NativeSymbol`](../src/org/scoreengraver/NativeSymbol.java) preserves literal staff and note-attached glyphs without creating rhythmic events. Explicit MusicXML notation symbols and native mixed text use a lazy fallback for the 2,899 visible SMuFL v1.4 glyphs in Bravura 1.482. Specialized signs retain their own engraving rules. See [SMuFL data provenance](smufl-provenance.md) for the pinned sources and generation method.

[`SystemLayout`](../src/org/scoreengraver/SystemLayout.java) applies the opening rule settings
to the visible staves on each system. A single staff defaults to an open left edge.

[`HorizontalLayout`](../src/org/scoreengraver/HorizontalLayout.java) respects native density
reductions, minimum measure widths, bar-to-note spacing and additional note clearance. MusicXML
scores with authored page layout receive the imported minimum measure floor. Horizontal frames
contribute fixed space during justification. HorizontalLayout reserves space for chord names
before breaking systems. A measure that cannot fit at the preferred width can stack labels.

## Guitar spanners

[`GuitarBend`](../src/org/scoreengraver/GuitarBend.java) pairs native MuseScore spanners by
voice and string. Each chain uses the original pitch to label partial releases. Tablature keeps
the rhythm stems, hides intermediate frets and shows the returning fret in parentheses. Standard
staves use angled lines between noteheads. [Bend and release example](../examples/bends.mscx)
[String technique example](../examples/strings.musicxml)

## Voices, stems and beams

[`VoicePlan`](../src/org/scoreengraver/VoicePlan.java) sets stem preferences and rest positions,
then separates conflicting heads. VoiceMarks puts accidentals from simultaneous voices into
common columns, prints matching signs once and aligns automatic dots beyond the rightmost head.
Shared unisons retain a playback anchor for each voice.
Voice sides apply to overlapping sounding notes or visible rests. A beam that passes through
an occupied second voice carries that direction over the whole group. Hidden notes and rests
leave the ordinary stem direction available.

**Unisons and accidentals.** When two voices play different alterations of one written note, the
second sign sits between the heads. Both notes use the accidental state from before that beat.
The next attack restates its spelling once. Within a chord, the two heads sit on opposite sides
of the same stem.

**Two voices on one pitch.** In the [unison example](../examples/unisons.musicxml), the 20 event
pitches and timings match the MuseScore import. The first bar prints an explicit natural beside
the simultaneous F♯. The third bar shares one head for the two F♯ voices. MuseScore’s SVG omits
that first natural and draws two overlapping paths for the shared head.

**Manual positioning.** MuseScore chord, notehead, dot, stem and arpeggio positions accept both
`offset` and legacy `pos` coordinates in staff spaces. Manual shifts move the printed symbols
and note anchors while preserving pitch and the shared onset grid. Native `mirror` chooses a
notehead side independently of stem direction.

**Dots.** MuseScore `dotPosition` and MusicXML dot placement choose the space above or below a
staff line. A dot on a space note stays in that space. Adjacent voices retain their horizontal
order with minimum head clearance.

[Feathered beams](../examples/feathered-beams.musicxml) interpolate the gap along the full
primary strip, including across breaks and hooks. MusicXML `fan` and native `growLeft` and
`growRight` change printed geometry only. Native groups also honor stem direction and `noSlope`.
On a single staff the centre of a manually positioned beam follows the saved fragment heights.

[Beams over rests](../examples/beamed-rests.musicxml) follow explicit MusicXML beam tags and
native rest beam modes. Rests reserve space under the beam without receiving a stem. An unmarked
rest breaks the group. The printed span includes explicitly marked leading and trailing rests,
even when a MusicXML importer discards those endpoint instructions.

[`BeamPlan`](../src/org/scoreengraver/BeamPlan.java) resolves shared stem direction before Chord
places heads and marks. In 4/4, an attack sustained across beat three can complete a group of
eighth notes on either side. Notation collects articulations across the visible notes of a chord
and prints shared marks once.
Single-note tremolo strokes can sit on an ordinary beam without taking that attack out of the group.

Free stems shorten near the middle line. Conventional pitched beams flatten when an interior
head reaches their beamward extreme. The horizontal beam span limits the maximum tilt, and
inward beams from distant ledger notes flatten further as their stacked strip count increases.
Flat and ordinary outward-sloped beams use calibrated staff-relative stem lengths and beam centers.
Authored fragment heights and nonstandard spacing retain their own geometry. Downward flags fit the
space between the stem tip and the lowest head. Upward
flags reserve horizontal space before the next attack. Mixed percussion heads align their edges
to the shaft attached to the outermost head. MuseScore `userLen` moves a free tip and its flag
together. A shared beam determines its own stem tips. A beam group moves as a unit to clear
accidentals and inline clefs, retaining its slope and strip spacing.

## Line weights and tremolos

[`MusicXML`](../src/org/scoreengraver/MusicXML.java) appearance defaults set staff, ledger,
light and heavy barline widths. Native scores also specify how far ledger lines extend beyond
each notehead. Ledger lines on the same row join across simultaneous voices. Adjacent attacks
shorten the overhang on each side of a crowded gap. A following ledger can also give space to an
upward flag, including on a grace note.

[`Tremolo`](../src/org/scoreengraver/Tremolo.java) stores the stroke count separately from note
duration. BeamPlan pairs consecutive attacks in the same voice. MuseScore marks the first chord
of a pair. MusicXML supplies both endpoints. TremoloLayout leaves space for flags and beams and
draws strokes as filled polygons, including on stemless whole notes. Buzz rolls use the SMuFL
buzz glyph.

[Cross-staff tremolos](../examples/cross-tremolos.musicxml) use the space between
opposing stems. The layout reserves room for the full stack of strokes and keeps whole notes
stemless. On one staff, BarlineGroups carries alternating tremolos and explicitly joined beams
across barlines within a system. Automatic wrapping keeps these groups together when space and
written breaks permit. A rest, voice change or forced system break ends the connection.

## Breaths, fermatas and articulations

[`Breath`](../src/org/scoreengraver/Breath.java) places four breath marks and four caesura
styles at note releases. The widest simultaneous sign sets the gap across staves. Grace notes
retain their order and the pause adds no beats to the measure.

[`Fermata`](../src/org/scoreengraver/Fermata.java) maps eight shapes across MusicXML and
MuseScore, including the two Henze variants and the curlew. Holds follow their note or rest, or
centre over a barline excluding repeat dots. Matching holds at the same position on one side of
a chord share a single printed sign.

[`ChordLine`](../src/org/scoreengraver/ChordLine.java) draws
[jazz inflections](../examples/inflections.musicxml). Scoops and plops approach the note. Doits
and falloffs leave it. Horizontal spacing accounts for the requested line length.

[`Articulations`](../src/org/scoreengraver/Articulations.java) fits marks after the measure’s
voices have drawn their stems and beams. Simultaneous voices place articulations on the stem
side unless the score specifies a side. Short marks such as staccato dots and tenuto strokes can
sit between the staff lines when clear of nearby notes and beams. Supported ornaments include
turns, inverted and slashed turns, vertical turns in both orientations, short and long mordents
with approach and departure strokes, shakes and Haydn ornaments.

**Delayed turns.** Delayed turns use the next attack in the same voice or the barline. Soft
accents, spiccato, stress and combined marks use their own glyphs. Their widths and heights also
inform slur clearance and text placement.
[Ornament accidentals](../examples/ornament-accidentals.musicxml) stack above or below their own
sign without changing the note’s pitch.

## Slurs and ties

[`Curves`](../src/org/scoreengraver/Curves.java) pairs endpoints across systems. SlurFit adjusts
tapered cubic curves to clear noteheads, stems, beams, articulations and nested spans. Longer
phrases use proportionally shorter control arms to keep the endpoints rounded. The slur widens
perpendicular to the line between tips so steep slurs retain their weight.

**Slur weight.** Solid slurs taper to 0.05 staff spaces at the tips. Their midpoint grows from
0.20 at a span of one space to 0.29 at four spaces and stays at that weight on longer phrases.
MusicXML appearance settings can override the tip and middle widths. Native scores also control
dotted and dashed stroke widths. Their dash lengths and gaps scale with the stroke.

**Clearance.** On steep stem-side slurs the fitter can move a tip nearer its stem end and
recalculate both shoulders against the obstacles. Once the tips clear a beam, a second fit
checks whether the stems still require extra height. A crest near a staff line can move together
with both tips if the new attachments stay clear of the staff lines.
Long stem-side phrases can move their tips beyond obstructing stem ends before refitting the arc.
This keeps broad phrases from gaining excessive height even when their endpoint angles are shallow.

**Let-ring ties.** Explicit MusicXML let-ring ties and native LaissezVib marks taper into open
space. Outer arcs fan away from a chord and inner arcs clear the dots. A visible tie start on
the final MusicXML attack also produces a release arc when there is no following attack or
repeat instruction.

**Slur direction.** Automatic connections from a grace group to its principal note curve below
the notes, preserving the pitch slope and a rounded arch. A phrase extending beyond that principal
note follows the phrase's stems. An automatic upper arc can follow a down-stem attack anywhere
within the same voice, including across systems. Simultaneous voices retain their outward phrase
direction even when an individual stem has its own written direction. Authored placements override the default.

### Tie endpoints

TieFit keeps ties near their pitch. Exposed heads can take a tie directly
above or below them. At a system break an incoming tie can use the empty part of the header gap
after the clef and key. Stems constrain each attachment separately. Other tips move beyond wide
heads, dots and accidentals.

**Tie direction.** Simultaneous ties fan outward from the median pitch of the tied chord members.
A single tied chord member also considers the other heads of its chord. An unassigned middle
tie follows the outgoing stem direction, with the curve opposite that stem. Automatic ties
between single notes curve above if either stem points down, including across system boundaries.
Written endpoint direction and voice placement take priority.

**Cross-staff and manual ties.** Cross-staff ties retain the connected pitch and voice in
MusicXML and native staff moves, including split systems. Native manual tie control points and
legacy offsets are retained. TieFit moves blocked attachments around other voices. Only
automatic ties within one system can switch sides.

**Tie weight.** Ties use their own MusicXML tip and middle widths or native end,
middle and dotted settings. Longer ties rise gradually to maintain rounded shoulders.

Slurs and ties retain authored color, including transparency, across systems. Hidden native
curves are omitted while their endpoints remain paired.

[`StrokePattern`](../src/org/scoreengraver/StrokePattern.java) carries
[dotted and dashed slurs and ties](../examples/threads.musicxml) through system breaks. Both SVG
and PDF draw the fitted centerline with round dots or square-ended dashes. MusicXML dash and
space lengths use tenths of a staff space. MuseScore line types 1, 2 and 3 select dots, short
dashes and long dashes. The pattern restarts on each system.

## Fretboard diagrams

[`DiagramReader`](../src/org/scoreengraver/DiagramReader.java) converts MusicXML frames and
MuseScore fret diagrams into a common string order and fret range. The layout shares lyric
spacing constraints with diagrams and reserves vertical space for each chord box. DiagramPainter
draws string markers, fingering dots, barres and first fret numbers in SVG, PDF and Android.

**Finger labels.** MusicXML open and stopped fingering labels retain individual fonts, sizes,
colors, relative offsets and alternate indications. Native per-string fingering labels retain
their visibility, string order and font size. MusicXML open-string fingers also print
independently of the fret dots. Individual open and stopped finger labels preserve relative
offsets and independent note/staff-relative default coordinates.

**Barres and orientation.** MusicXML barres match typed endpoints by string rather than file
order and retain authored colors. MuseScore diagrams inherit the score's `fretOrientation`
unless a diagram specifies its own `orientation`. Horizontal grids place the nut on the left and
keep labels upright. The layout reserves each side of the board separately so a position label
uses space only on the side where it appears.

**Grid dimensions.** Native diagrams preserve straight or arched barres, their width and the
alignment of the chord name against the left, center or right of the grid. The default string
and fret intervals are .7 staff spaces, with .5-space stops and a .3-space nut. Native version 2
and 3 diagrams retain .8-space fret intervals. Authored frame dimensions and native
magnification remain independent.

**Positioning.** Native grid offsets, manual placement and orientation-specific anchors survive
reflow. A combined below-staff chord name appears under the board, and the board retains its own
foreground color and fret-number typography. See
[the four-chord example](../examples/frames.musicxml).

## Tuplets and rests

[`Tuplets`](../src/org/scoreengraver/Tuplets.java) keeps MusicXML sounding durations separate
from printed ratios and scales native notes by each enclosing group's ratio. TupletLayout joins
same-system fragments, stacks inner brackets first and leaves continuation hooks open at line
breaks. Brackets follow a shared beam on the stem side or the outside notes of the group. Labels
stay level.

**Continuation and numbering.** Open fragments and groups with a rest at either end use
horizontal brackets. Native tuplets retain the style or per-tuplet number mode, bracket
visibility and side, together with bracket width, hook height, label typography, slope limits,
and the authored stem, head and staff clearance. Music-font numeric ratios use the standard
engraved digit and colon glyphs at staff-relative size. Number-only tuplets clear the beam at
the printed label and nearby ink.

Cross-staff tuplets follow the logical voice through native staff moves
and MusicXML staff changes, retaining one label and suppressing automatic brackets over a
continuous beam. [Nested example](../examples/tuplets.musicxml)

[Four-voice rests](../examples/rest-voices.musicxml) shows how simultaneous rests occupy
separate rows. MusicXML rest display steps follow the current clef. Native rest offsets, legacy
positions and dot offsets move the printed symbols while retaining their rhythmic anchors.

## Figured bass

[Figured bass](../examples/continuo.musicxml) attaches to the next regular note on its staff.
Stacks can change during a sustained bass. Figures accept accidentals, slashes and parentheses.
MusicXML and MuseScore continuation lines stay on their own figure rows across system breaks.

**Native figures.** The importer preserves the voice position, tick duration across measure
boundaries, independent local clearance and continuation geometry, staff offset, size, row
height, vertical alignment and color. MusicXML figure prefixes, numbers and suffixes can each
retain their own font, size, color and relative coordinates, including note/staff-relative
default positions, separately styled overstrikes and aligned continuation lines. Native
figured-bass styles select raised numeral forms, while explicit MusicXML slash directions use
the corresponding SMuFL combinations or a fitted stroke. MusicXML figure offsets, font size and
color also affect the printed glyphs and held lines.

## Chord symbols

[`Harmony`](../src/org/scoreengraver/Harmony.java) displays MusicXML chord kinds, symbols,
degree modifications and inversions. An explicit bass takes precedence over an inferred bass.
[Chord symbols](../examples/chord-symbols.musicxml) share spacing between the staff and fret
diagrams.

**Accidentals and layout.** HarmonyLayout raises accidentals and extensions while keeping the
root and slash bass aligned. Authored horizontal, vertical and diagonal polychords and bass
arrangements share one composite layout with the fretboard legend, including nested groups,
custom separators and the alignment of individual chords in horizontal and vertical groups.
Native chord symbols retain manual baselines, the vertical alignment style, and score-wide or
local minimum clearance, plus authored horizontal chord spacing. Authored SMuFL tall chord
parentheses retain their glyph rendering and baseline scale.
Ordinary automatic MusicXML letter chords share a staff-relative baseline. Their measured
ink rise and drop let the row move only as far as nearby music requires.

**Capos and anchor points.** Native capo display adds the correctly transposed fingering chord
and spelled slash bass alongside the original symbol, without changing its semantic pitch.
MusicXML chord and fretboard anchors may be positioned independently, while relative harmony
offsets carry an otherwise unpositioned frame. Individual MusicXML components preserve their own
family, size, weight, posture, color and relative offsets, including altered degrees and bass
separators. Component default positions use the actual note and staff origins, with measured
horizontal reservation and adjusted collision bounds.

**Chord styles.** Explicit chord-quality symbols use the shared SMuFL glyph registry, with
independent appearance in stacked degrees and Roman functions. Explicit native standard
descriptors preserve serif text on a single baseline with measured optical ink bounds. Shared
automatic chord baselines are constrained by notation at occupied chord spans. Native jazz
descriptors select a handwritten font preference with baseline principal extensions, compound
6/9 spellings, compact suspensions and raised altered degrees. Installed and generic font
fallbacks remain available.

**Degree labels.** [Stacked degrees](../examples/stacked-degrees.musicxml) can use parentheses
or brackets. The scene retains the chord text and the ranges that form each stack. Unrecognized
names keep their original text.

### Functional harmony

[Functional harmony](../examples/functional-harmony.musicxml) prints
explicit Roman functions such as V7/ii with stacked inversion figures. Fractional roots, bass
notes, Nashville numbers and stacked degrees use matching microtonal music glyphs when their
alterations have an exact sign; unsupported tunings retain their written numeric value.
[Number charts](../examples/number-chart.musicxml) raise chord extensions above numeric roots.
Local major and minor keys apply to their own numeral group.

**Alignment.** Native chord labels center on the attack. MusicXML can request left, center or
right alignment. Centered and right-aligned names may extend over a barline when there is room
in the preceding measure.

**Type and decoration.** HarmonyFonts reads separate native family, size, weight, italics and
color for standard and alternate chord symbols, Roman numerals and number charts.
HarmonyPositions follows native above- and below-staff offsets. Underlines, strike-throughs and
circular or rectangular frames also apply to raised chord extensions. Native chord alterations
such as 7b9 use the flat or sharp sign. MusicXML harmony elements retain font attributes, color,
alignment and default and relative position coordinates across raised extensions.

## Fingerings and playing techniques

[Fingerings](../examples/fingering.musicxml) preserve ordinary digits as searchable PDF text.
Music symbols show plucking fingers, substitutions and alternate choices. These groups retain
their label in the scene but print as outlines without a PDF text layer. Standalone string
numbers appear in circles. A string paired with a fret supplies tablature instead. Native
left-hand guitar fingers reserve note-side lanes and right-hand fingers follow their above-staff
text style. Percussion sticking uses its own placement and font. Native named text styles can
set the scale of embedded music glyphs independently of ordinary letters.

TAB clefs
appear on the first system by default. Use print-object="yes" on the MusicXML clef or set
hideTabClefAfterFirst to 0 in MuseScore to repeat the clef on later systems. MusicXML notation
groups with print-object="no" leave sibling groups and note durations intact. The print-dot and
print-leger attributes control dots and ledger lines independently of the notehead. Hiding a dot
preserves the written rhythm and beam grouping.

[Instrument techniques](../examples/techniques.musicxml) share note placement with string signs.
Top and left half-closed holes use a generic half-open sign. Top and bottom half mutes use the
left-half symbol.

[StringTechnique](../examples/string-techniques.musicxml) uses the music font for bowing,
harmonics, thumb position, snap pizzicato and stopped notes. An open string and a harmonic on
the same note can share a circle.

## Drums and noteheads

[`DrumMap`](../src/org/scoreengraver/DrumMap.java) reads staff positions, stem directions and
notehead shapes from MuseScore instrument definitions. Kit changes use the active map across all
voices, with line positions relative to each staff. Clefs follow explicit clef changes in the
file. MusicXML unpitched display steps use the same centered grid. A native drumset without an
instrument map uses standard positions for MIDI pitches 27 through 87. Explicit maps can select
separate whole, half and filled symbols. They take precedence, with unspecified hits on the
center line. Kit stem preferences apply to automatic beam groups; isolated hits use their
printed positions and explicit stem directions. For MusicXML with a declared multi-instrument MIDI drum kit,
the displayed hit at the start of the beam determines its default side. The display step on an
unpitched event does not identify its MIDI sound.

[`Notehead`](../src/org/scoreengraver/Notehead.java) selects duration-specific normal, X,
circled X, plus, diamond, square, triangle, inverted triangle, rounded ti, slash and slashed
glyphs. [Pitch names](../examples/named-heads.musicxml) uses MusicXML `notehead-text` for letter
names. Shape notes include do, re, mi, both fa orientations, sol, la and ti. Other shapes
include arrows, circled heads, circle dots, left triangles and historic diamonds. MusicXML
`none` hides a head while retaining the stem and attack position. Custom kit symbols include
slash X, ornate X and heavy X with a hat.

**Stems and slash notation.** MusicXML stem suppression and native `noStem` also remove flags
and break beam groups. A MusicXML slash passage displays one slash per chord with optional
stems. Native fixed lines position the head independently of pitch. Both paths preserve event
durations and keep rests visible.

**[Cue notes](../examples/cue-notes.musicxml).** These retain their written duration.
MusicXML cue notes and cue-sized types use the score's appearance percentage (70% by default).
Native small chords, rests and individual heads honor `smallNoteMag`. A mixed chord shares one
stem at the larger size.

**Parentheses.** A MusicXML notehead with `parentheses="yes"` or a native ghost note draws
parentheses around the head, its accidentals and its dots. Native `NoteParenGroup` members share
a pair. Legacy left and right symbols are read separately. Parentheses on an accidental alone
remain independent of the head.

### Head geometry

Stems attach to the head edges, with space reserved for projecting strokes.
The slur fitter and geometry checks use the same head widths as the renderer. With Bravura, the
standard filled head spans 1.27 staff spaces. Half and filled heads use 108% of the base glyph
size and whole heads use 105%. For aligned thirds, the engraver keeps that width and limits
height to 98% of the original glyph so the outlines stay separate. The chord layout centres each
head on its pitch and moves the stem to the outer edge. Flags, staff rules and stem thickness
keep their original weight.

## Arpeggios and slides

[`Arpeggios`](../src/org/scoreengraver/Arpeggios.java) reserves a shared column for rolled
chords, then joins the marked notes across staves after vertical placement. MusicXML numbers are
local to the part. Native spans are measured in voice tracks. Directional arrows and
non-arpeggiation brackets use the same column as a plain roll. The music font supplies complete
waves and arrow tips, fitted to the chord span. Native adjustments can lengthen or shorten each
end independently. Spacing accounts for the width of arrows and hooks.

Slides and glissandi keep their direction across system breaks. Labels follow the line on its
first segment when there is space. The [gesture example](../examples/gestures.musicxml) shows
the MusicXML forms. Native slides follow individual note links when several start on one chord.
Trills and wavy glissandos repeat music-font segments. MusicXML dash lengths and gaps apply to
slides, glissandos and jazz inflections. Dashed and dotted slides fit whole marks between the
noteheads. The slide follows the pitch slope while clearing flags, displaced chord heads, dots
and accidental columns at its endpoints.

## Accidentals and chords

[`Accidentals`](../src/org/scoreengraver/Accidentals.java) resolves written changes across
voices in musical time on the destination staff after staff moves. A tie into a new bar carries
the pitch without repeating an automatic sign. The next attack restates the alteration or
cancels it with a natural. Explicit reminders retain their parentheses or brackets.

**Sign size and spacing.** Custom color, size and offsets are preserved separately from spelling
and tuning. Avoiding a collision reserves the necessary width. Chord spacing accounts for the
enclosure, ledger lines and wide whole-note heads. The
[microtone example](../examples/microtones.musicxml) combines arrow accidentals, quarter tones,
Turkish comma signs and Persian koron and sori.

**Fractional pitches.** Native cent offsets stay separate from written spellings. MusicXML notes
and custom keys keep fractional semitones. Provide an explicit sign for a tuning without an
exact built-in spelling. Use `KeyStep.alteration()` for fractional keys. The older
`quarterSteps()` accessor requires a whole number of quarter steps.

[`Chord`](../src/org/scoreengraver/Chord.java) plans displaced seconds, accidental columns and
dot positions. Accidentals use individual glyph widths and include enclosure space. Ledger lines
can shorten their left overhang to clear nearby signs.

## Titles, credits and frames

[`Credits`](../src/org/scoreengraver/Credits.java) and Heading select first-page titles and
bylines, with catalogue metadata as a fallback. MusicXML credit words and MuseScore title blocks
keep bold, italic and point-size changes within a line. Heading converts points to staff spaces
for the selected paper, wraps at whitespace and scales an oversized word as a unit. Titles
default to regular weight. MusicXML `default-x` and `default-y` include corresponding relative
offsets. The page margins constrain horizontal placement. Upper-half anchors reserve room above
the music, and overlapping lines move down to clear earlier text. MusicXML credit symbols and
native title or running-field music glyphs retain their individual point sizes, colors and
placement alongside ordinary text. Running fields also preserve bold, italic and size changes.
Native superscript and subscript text retain their scaled baseline, including independent
music-glyph sizing. Styled MusicXML credit text follows its written script styling.
Font families still depend on the output device. Rights text follows the final system.

[MuseScore frames](../examples/sections.mscx) on the first staff use `VBox` and `TBox` positions
in the measure sequence. A frame between measures starts a system and stays with its opening
notes across page turns unless a frame requests a page turn. Independent title, interlude and
closing pages preserve their order and participate in page numbering. Closing frames without a
page turn stay with the last system. Stacked frames keep their order.

**Margins and title placement.** Frame margins use millimetres and ordinary frame gaps use staff
spaces. Modern native title text keeps physical offsets, independent alignment, fixed or
staff-dependent font sizes, and its nominal page frame height when music staff size changes.
Title captions retain authored rectangular or circular enclosures, with padding and stroke size
scaled according to the text style. A circle can expand its frame to keep the entire border on the page.

**Horizontal frames.** Native horizontal frames interrupt the staff without adding a measure.
Their fixed widths and gaps participate in system breaking, optional headers restart the clef
and key, and text or images occupy the frame. Zero and negative widths retain authored overlays.
Rich music glyphs, scripts and rectangular or circular text enclosures share the title-caption
optical measurements.
Horizontal frames nested inside a vertical frame share its bounds and preserve the
frame-to-system clearance. Leading, trailing, break-ending and mixed frame sequences retain
source order and page breaks.

**Vertical frames.** Fixed vertical frames reserve at least their requested height. Auto-sized
frames fit the text and use the saved height as a spacing preference. Native 2.x frames keep
separate leading and trailing gaps. Native 3.x adjacent frame gaps add, while native 4.x
adjacent gaps use the larger authored value. Modern empty auto-sized frames use the format's
ten-space default, and explicit fixed heights remain intact.

### Images

Inline raster images in native frames and timed image directions accept PNG or JPEG
assets beside the score, inside a compressed score or as inline image data. Images retain
authored sizes and offsets, with SVG embedding and PDF image masks. MusicXML credit images
follow their page number and page-relative coordinates. External URLs and paths outside the
score directory are not loaded.

## Staff groups and part names

[Staff groups](../examples/staff-groups.musicxml) use braces, hooked brackets, square brackets
or straight lines. Nested symbols reserve room beside the instrument names. MusicXML
`group-barline` values of `yes` and `no` control joins between parts independently of the
symbol. The engraver preserves joins within a piano part. `Mensurstrich` puts ordinary barlines
in the gaps between staves, leaving repeat signs and explicit closing rules on the staff.

[`PartNames`](../src/org/scoreengraver/PartNames.java) handles full instrument names and
abbreviations. Numbering keeps printed measure labels independent of zero-based event indices.
Native measure labels preserve local alternate styles, framed numbers and alignment to the
barline or the measure content. Automatic label placement clears group hooks, opening signs and
nearby notation, including labels below the staff. Running page headers and footers can frame
individual fields; multiline borders reserve vertical clearance for the music. Authored running
text offsets follow the field's physical or score-dependent font scope. Native linked system
objects follow their designated printed staff, and duplicate links arriving on the same staff
share one printed mark.

## Horizontal spacing and visibility

[`HorizontalLayout`](../src/org/scoreengraver/HorizontalLayout.java) uses current and legacy
MuseScore measure stretch. MuseScore reads `measureSpacing` from embedded and packaged styles.
Doubling a duration multiplies its nominal gap by this ratio, from uniform spacing (1) to
proportional spacing (2). The default is 1.5. Whole-measure rests and isolated sustained
notes use their natural duration springs while preserving the written minimum measure width.
A centered measure rest contributes its full footprint to the final-system fill decision and
retains the duration spring when a written minimum limits compression. A conventional final
rule fits within the rest measure of a ragged system.
[`SustainedAttackSpacing`](../src/org/scoreengraver/SustainedAttackSpacing.java) accounts for
ordinary noteheads, augmentation dots, and standard native accidental and bar clearances.
Native `spacingDensity` contracts or expands the natural rhythmic springs, including authored
values above one. Physical notehead and dot minima remain in dense systems. A sustained
polyphonic dot can share unused horizontal room with the following voice, using the printed
head, stem and ledger bounds to retain clearance.

**Tight systems.** On crowded lines with written breaks, the engraver reserves space for short notes before
distributing the remaining width. At a plain single barline ending a justified system, the last
beat shares the pulse of the preceding notes. The adjustment protects the minimum gap and leaves
compact lines, courtesy signs and the final system alone.

**Automatic spacing.** On compact lines the engraver usually keeps 20% of the flexible space and
a margin of 15% above the minimum rhythmic width. If the average column is narrower than a
quarter note, the flexible share rises to 30%. A complete passage between meter changes can use
more of that space while keeping the minimum widths for noteheads and signs. A run of
whole-measure rests can contract while keeping each bar separately numbered and playable.

**Final system.** On the final system, instrument names, signatures and music count toward
MuseScore’s `lastSystemFillLimit` (default 0.3 of the printable width). Shorter lines keep a
natural quarter-note gap of 3.5 staff spaces. The final barline can absorb trailing space while
retaining clearance for the last note.

[`StaffVisibility`](../src/org/scoreengraver/StaffVisibility.java) reads MuseScore’s empty-staff
and first-system settings. Staff labels and brackets follow the visible staves. A hidden rest
keeps its event coordinates on a visible staff for playback. Open slurs, hairpins, octave lines
and lyric continuations keep their staff visible.
[`TimedStaffDisplay`](../src/org/scoreengraver/TimedStaffDisplay.java) preserves MusicXML
staff-details visibility and spacing changes at their written rhythmic positions. MusicXML
exports from MuseScore that contain only empty-system display hints recover automatic
empty-staff placement, so later music returns even when a matching show hint is absent. Explicit
cutaway spacing and intentional display choices retain their authored scope. A partially
printed staff retains the allocated row, its full musical timing and playback anchors, with
separate staff-rule runs and visible attack groups. Local slurs, hairpins, octave and other
line fragments retain their shapes with ink clipped across the hidden intervals. See [Between the Lines](../examples/timed-cutaway.musicxml).
Individual MusicXML notes marked invisible with `print-spacing="no"` keep their playback anchors
without adding rhythmic spacing columns. Explicit printed dots, ledger lines and lyrics remain
available. Forward elements preserve authored elapsed time, including trailing forwards in short or empty measures.

[`Skyline`](../src/org/scoreengraver/Skyline.java) compares overlapping columns of notation to
determine staff and system clearance. The page planner can reduce whitespace before moving a
system to the next page. On crowded written pages a second pass shares the shortfall across
visible staves and system gaps, checking ink clearance again without changing the paper size or
music scale. If staff clearance limits prevent some of that adjustment, one final pass
distributes the residual over the system gaps on the affected pages.

**Page turns.** Automatic turns favor fuller early pages and discourage a final group that would
leave over half a page blank. On automatically paginated multi-page scores without native staff
spacing, each gap receives at most one extra fill allowance in source mode. On a sparse final
page, only the extra weight above one share per inner staff gap contributes to system expansion.
Written distances and clearance still apply.

## Vertical spacing and staff size

[`MuseScore`](../src/org/scoreengraver/MuseScore.java) page layout reads `staffDistance` and
`akkoladeDistance` for ordinary and braced pairs. Vertical spread bounds these preferences with
`minStaffSpread`, `maxStaffSpread` and `maxAkkoladeDistance`. On pages with written turns,
`spreadSystem` can tighten ordinary and braced gaps together to leave more room between systems,
up to `maxSystemSpread`. On roomier written pages in either format, unbraced staves without a
written distance share spare height with the system gaps.

**Staff groups.** A piano brace keeps its preferred distance even when the soloist above it
gains more room. Ink clearance can widen a pair beyond its preferred gap. Grouped ensemble
spread distributes weighted shares across ordinary, bracketed and braced staves, respecting
visible staff rows, authored turns and the source page fill limit. Native `distOffset` shifts
the default gap above a staff.

**Spacers.** The largest `vspacerDown` or `vspacerUp` within a system sets a minimum. A
`vspacerFixed` replaces the preferred gap, subject to clearance for headers and music. When
space is tight, the planner can reduce the upper and lower staff borders to preserve system
spacing.

Pitched staves support one to seven lines. Changes to the line count move ledger lines, rests
and barline ends with the visible staff. StaffRules preserves individual MusicXML line widths
and hidden lines, including dotted and dashed patterns. Native invisible staves can hide rules
and ledgers while leaving notes and clefs in place. MusicXML line counts and individual
rule overrides can also change during a measure. The [Shifting Staves](../examples/timed-staff-lines.musicxml)
example preserves these rhythmic transitions, joins unchanged rules and places ledger lines
against the active profile.

MusicXML staff magnification can change at a written beat and carry into later measures.
The [Changing Perspective](../examples/timed-staff-size.musicxml) example preserves the
shared timing columns while resizing staff rules, notes, stems and local notation.
A beam remains continuous across differently sized attacks. Staff and barline extents follow
the active size and line count, including when a staff is temporarily hidden.

[`Layout`](../src/org/scoreengraver/Layout.java) shares horizontal positions across staves and
balances system widths. When a key signature leads directly into the music at a system opening,
the first attack can use half a staff space of extra separation, plus the difference in glyph
width when the key ends in a sharp. Opening accidentals and grace notes can use some of this
space. Initial time signatures contribute their own right margin.

**Meter changes and repeats.** Later meter changes and opening repeats retain their clearance.
The adjustment redistributes space after line breaks are chosen. On expanded lines, short
tuplets and thirty-second notes follow the rhythmic ratio once the gap clears the noteheads. The
minimum clearance stays fixed as the line stretches. A fully justified, unobstructed line at
high density can recover the original springs of ordinary short subdivisions when their heads
still clear the minimum collision distances.

**Accidental and dot spacing.** Accidentals and dots share part of the rhythmic gap. On an even
run with room for an accidental, the sign fits inside the beat. Narrow gaps expand to protect
the sign and the preceding head. When the next attack is more than a quarter note away, the gap
absorbs more of the first dot, including at a barline.

**Overlapping voices.** When another voice enters before the shortest note at the previous
attack ends, the gap uses the elapsed fraction of that note’s width. Dots can share space with
notes on a separate staff. When a line is tight, neighboring notes that share a ledger line get
a larger share of the available space without forcing an extra system. Grace notes use part of
the preceding beat so that the main notes stay aligned with the pulse.

**Grace notes and barlines.** Tight lines preserve the gap into the grace group. Consecutive
beamed grace notes use a smaller internal gap, while independent flags and the principal note
retain their own space. The minimum space for symbols stays reserved. A single barline also receives room for the half of its stroke
inside the measure. Where a warning time signature is visible, automatic breaks favor starting a
line in the new meter.

**System breaks and overrides.** The planner discourages a single changed measure followed
immediately by another warning at the end of the line. SystemLayout reads MusicXML system
margins, top and inter-system distances, and gaps between staves. A print override applies to
the system beginning at that measure. The next system uses the score defaults again.
A saved continuation page with an authored top and every inter-system distance retains those
gaps in source mode, with clearance for colliding ink and compression on crowded pages.

**Margins and page turns.** Margins leave room for instrument names. Page layout treats vertical
distances as preferences, expanding for ink clearance and tightening on crowded pages. With
written page turns, a note on or beyond the third ledger line requests extra clearance only
where its head faces the neighboring staff. Text and notes elsewhere in the system keep their
own spacing.

## Page breaks and inferred durations

[`Pagination`](../src/org/scoreengraver/Pagination.java) balances whole systems between explicit
page breaks, preserving slur continuations, brackets and playback coordinates. On scores without
written page turns it considers outer staff margins and the requested distance between staff
rules when choosing turns. A shorter final page can avoid crowding earlier pages. It reserves
room for ink above and below the outer staves, then distributes spare page height to even out
system gaps within the score’s spacing limits.

Missing MusicXML note types can be recovered from an exact duration, including dots and tuplet
ratios. Timing stays in the original divisions. MusicXml respects the exporter's beam
declaration. When it is absent, a complete primary beam marks that voice as explicitly beamed
throughout the part. Untagged short notes in that voice retain individual flags. Grace groups
and other voices can still use automatic beaming.

[`Notation`](../src/org/scoreengraver/Notation.java) shortens outward stems and reserves room
for flags and inner beams.

## Pedals, trills and text lines

[`ExtensionReader`](../src/org/scoreengraver/ExtensionReader.java) pairs MusicXML trill marks
with wavy lines, connects words to dashes within a direction and reads pedal signs, brackets and
changes.

**[Direction brackets](../examples/bracket-lines.musicxml).** These use a separate
numbering sequence from dashes. Their start and stop independently select up, down, both, arrow
or no end mark. DirectionLine keeps the opening stroke across systems and allows custom hook
lengths and dash spacing. The final dash fits against the closing mark. Explicit changes of
style on a MusicXML continuation are ignored.

**Trills and linked spans.** ExtensionReader also reads modern MuseScore Pedal, Trill and
TextLine spanners. Adjacent slanted pedal hooks at one beat become a single change notch.
ExtensionLines tracks numbered MusicXML spans per staff. It reserves space around the music,
prints the label once and carries the line through system and page breaks. A wavy-line stop
includes the attached note.

**Text lines.** Native text lines use linked musical locations to pair overlapping spans. Their
vertical, slanted and double hooks and open or filled arrows appear only at the original
endpoints. Continuation and end labels are independent of the opening words. Hiding the stroke
retains its labels.

**Long labels.** A short line can move its words to a separate row to preserve the hooks. Labels
wider than the system wrap at word boundaries. A single oversized word scales down to stay
inside the margins.

### MuseScore pedals

NativeSpanners pairs pedals, trills and text lines by their linked musical
positions, so overlapping spans on one staff can end independently.
[Pedal hooks](../examples/pedal-hooks.mscx) demonstrates vertical, slanted, double and open
ends. Native lines keep their hook lengths, stroke width and dash pattern. At a page turn, the
line continues without a new hook.

### MusicXML pedals

[Pedal Study](../examples/pedal-study.musicxml) shows MusicXML damper and
sostenuto signs in full and abbreviated forms. A release star can replace the closing hook.
Discontinue and resume leave the line open without a lift or downstroke. These are print
instructions and do not alter playback.
[See the four-measure example](../examples/echoes.musicxml).

## Directions and expressions

[`Directions`](../src/org/scoreengraver/Directions.java) imports timed expressions, staff text
and system text. NativeText shares MuseScore inline formatting with lyrics. Adjacent MusicXML
words with boundary whitespace or explicit whitespace preservation are treated as one phrase
unless the next word has its own position. SVG and PDF retain bold, italic and size changes.

**Text layout.** Expressions preserves explicit line breaks. Adjacent staff directions can reuse
a row once the preceding label clears. Staff words, expressions, plain tempo labels, rehearsal
marks and system text honor MusicXML measure-relative horizontal anchors, staff-relative
vertical anchors, relative offsets and alignment, as well as native per-item offsets and
alignment. Placement still clears the notation.
Native plain expressions default below the staff, anchored to the left edge of the note. An
automatic expression at the same beat as a dynamic can sit beside that sign while retaining
its musical onset. Manually placed expressions preserve their authored offsets.
Native tempo text uses the printed meter's left edge when both share a beat, including opening
and inline meters. Otherwise it follows the left edge of the note. Authored tempo offsets
retain their spacing and the musical beat remains unchanged.
[`NativeTextAdvance`](../src/org/scoreengraver/NativeTextAdvance.java) supplies measured advances
for supported native staff text and numeric tempo runs. SVG, PDF and Android share those advances
so the placement and printed width agree when the local text face differs from the source face.

**Rehearsal marks and labels.** A rehearsal mark at an opening repeat is centered over the
repeat sign. Instrument symbols use the same spacing rule in a separate set of rows. Long,
unframed single-line directions near the right edge wrap at word boundaries to keep the first
line close to its beat. A wrapped Scene.Label retains its original content and stores the
display rows and line spacing separately. Native staff text on a short final system can use
the available printable width beyond the last barline before wrapping.

**Lines and clearance.** Dynamics, hairpins, pedal and instruction lines, trill extensions and
octave shifts retain authored colors. Native octave lines retain explicit start and continuation
labels, stroke widths, dash styles, hooks, music symbol size, line visibility and the final
horizontal anchor offset. Expressions reserves space for the entire block and splits hairpins
across systems. Each segment keeps a full opening on its wide side and leaves the narrow end
open at a break.

**Hairpins.** MusicXML wedge endpoints honor explicit measure/staff coordinates and relative
offsets, including diagonal wedges. Native hairpins retain style positioning and per-system
fragment offsets, endpoint lengths, vertical alignment and automatic placement. Continuation
directions retain their spread, color and line appearance across system or intermediate segment
boundaries.

### Octave shifts

Octave shifts use SMuFL signs for 8, 15 and 22 above or below the staff.
Numbered MusicXML octave ranges track each voice independently, including written-time offsets
and nested scopes. A hidden scope still determines written pitch without printing its bracket.
MusicXML dash lengths, gap lengths, symbol size and authored coordinates are retained.

**Octave labels.** MuseScore's ottavaNumbersOnly style and each sign's numbersOnly override
control suffixes. Native continuations repeat their style label and retain authored overrides.
Explicit MusicXML continuation directions also repeat the opening label. Each dashed line fits
whole dashes between its ends, so the final dash meets the closing hook.

**Line endings and system numbers.** Octave lines ending on a downbeat close before the barline
and any courtesy clef. System numbers reserve space above the staff for overlapping rehearsal
marks.

## Enclosures, dynamics and hairpins

[`Enclosure`](../src/org/scoreengraver/Enclosure.java) reads the MusicXML shape on rehearsal
marks and ordinary words. MuseScore rehearsal marks inherit the score's font and frame settings.
Individual marks and staff text can override the frame type, padding, stroke width and corner
rounding. TextFrame measures the whole block, including styled lines, so layout, SVG and PDF
share one outline. [Rehearsal marks](../examples/rehearsals.musicxml) shows each enclosure and
an italic instruction below the staff.

[`DynamicGlyph`](../src/org/scoreengraver/DynamicGlyph.java) shares 30 SMuFL symbols between
layout and drawing. Rounded Bravura ink bounds include left overhangs and descenders. Between
joined staves, a dynamic clears the opening rule while retaining its original onset for
alignment with hairpins and expression text. Native dynamic placement, appearance size and
authored color are retained. MusicXML dynamics retain font size, explicit position and relative
offsets.

Hairpins leave 0.9 staff spaces beside a dynamic by default. Native scores can specify
a different gap. The arms clear intervening barlines and align with lowercase letters when the
notes allow. A short wedge can move to a separate row to keep both signs legible. Other fonts
may need different bounds. Unrecognized dynamics use bold italic text.

[`WedgeStyle`](../src/org/scoreengraver/WedgeStyle.java) preserves the open height, circled tip
and dashed or dotted arms of a hairpin, including native wavy strokes. A split wedge carries the
circle only on its closed end. Native text crescendos and diminuendos keep their labels and
continuation lines.

## Scene coordinates and drawing

[`StaffShift`](../src/org/scoreengraver/StaffShift.java) moves notation and anchors together for
vertical clearance.

[`Scene`](../src/org/scoreengraver/Scene.java) stores vector primitives and anchors indexed by
staff, measure and event.

[`Drawing`](../src/org/scoreengraver/Drawing.java) converts a scene into paths and styled text
shared by Svg and PdfDrawing. Pdf writes the page tree, compressed streams and reusable symbol
outlines. If the first available font in an authored list lacks a character, PdfDrawing checks
the remaining families and a logical font for that character, retaining the surrounding text in
its original face. PdfText maps grapheme clusters to Unicode and uses the advances from the same
shaped text as the outlines. Its Type 3 glyphs add no visible ink.

## Authored curves and cross-staff phrases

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
Matching vertical handles also establish the attachment side when orientation is omitted.
A slur with written handles and free vertical tips can move its attachments outward to clear
a neighboring tie while keeping the handle offsets. The same coordinate model applies to ties. Controls use tenths relative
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
time even when the second voice is stored after the end of the first.

Isolated flags clear displaced heads, augmentation dots, split accidentals and neighboring shafts.
Stems that coincide and point the same way share a stroke. Automatic rests retain their written
offsets and move with their dots and rhythmic anchors to clear the final stem positions.
Beam stacks can move up or down to clear heads, rests, dots, flags and other beams.
For cross-staff beams the engine measures the available space between staves.

MusicXML slurs use the written number and prefer a matching voice if that
number is reused simultaneously. [Changing Hands](../examples/hands.musicxml) moves
each phrase between piano staves. CrossSlurs pairs the ends within each part
in musical order and fits the curves after staff spacing. MuseScore can encode
the change with a staff move or a link to a different staff. Both are covered
by synthetic tests. Dense crossings and legacy markings still need visual review.

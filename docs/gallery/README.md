# Score gallery

[Score Engraver](../../README.md) / Gallery

Select a preview to open its MusicXML. Each example is short enough to edit by hand.
[Render your own variation](#render-an-example) with the same font and layout.

[Violin](#violin) · [Piano](#piano) · [Voice](#voice) · [Drums](#drums) · [Harmony](#harmony) · [Tempo](#tempo)

## Violin

The [cover](../../README.md) uses the first four bars of this study.

[![Lines in D minor, two systems of beamed eighth notes and slurs](phrases.png)](../../examples/phrases.musicxml)

[Lines in D minor](../../examples/phrases.musicxml) opens with short slurs below the staff.
Compare them with the long arch above the first three measures of the second line.

## Piano

[![Between the staves, a piano passage with beams crossing the grand staff](cross-staff.png)](../../examples/cross-staff.musicxml)

[Between the staves](../../examples/cross-staff.musicxml) splits a single rhythmic figure
between two hands. The beam stays between the staves as the stem directions change.

## Voice

[![Evening Song with two verses, chord symbols and fret diagrams](verses.png)](../../examples/verses.musicxml)

[Evening Song](../../examples/verses.musicxml) fits two lines of lyrics below the same
melody, with guitar diagrams above. Try changing a syllable and rendering again.

## Drums

[![Backbeat, drum kit with crossed cymbal heads and lower drum notes](backbeat.png)](../../examples/backbeat.musicxml)

[Backbeat](../../examples/backbeat.musicxml) puts the hi-hat above the kick and snare.
Look for the different noteheads sharing the same beat.

## Harmony

[![Open Voicings with accidentals, extensions and slash chords](chord-symbols.png)](../../examples/chord-symbols.musicxml)

[Open Voicings](../../examples/chord-symbols.musicxml) pairs sustained notes with
chord symbols. Compare the superscript extensions with the bass notes after the slash.

## Tempo

[![Flute line with a swing indication, beamed tempo marks and a metronome value](swing.png)](../../examples/swing.musicxml)

[Flute example](../../examples/swing.musicxml) shows a swing indication and changes of pulse.
The small notes above the staff are part of the tempo instructions.

## More scores to try

| Score | What to look for |
| --- | --- |
| [Native guitar tab](../../examples/tab-rhythm.mscx) | Duration symbols above the strings in a MuseScore file |
| [Pitch names](../../examples/named-heads.musicxml) | Letter names printed inside noteheads |
| [Pedal study](../../examples/pedal-study.musicxml) | Changes, releases and interruptions along a pedal line |
| [Page frames](../../examples/frame-pages.mscx) | Titles and text frames in a paged export |

## Render an example

After the [quick start](../../README.md#install--use), run this from the repository root.

```sh
java -cp build org.scoreengraver.Main examples/cross-staff.musicxml Bravura.otf build/piano.svg
```

The six previews above show continuous SVG output with [Bravura](https://github.com/steinbergmedia/bravura), rendered in Chrome at 912 CSS pixels wide and double pixel density. The main README uses double-resolution PNGs of the [Nocturne cover](masthead.svg) and three monochrome excerpts so browsers can display them without restyling individual SVG elements.
Open the generated SVG to zoom in on the notation.

[Browse all example scores](../../examples) · [Read the engraving guide](../README.md)

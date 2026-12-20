package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Native percussion with implicit, partial and staff-only instrument definitions. */
public final class DrumMapTest {
    private DrumMapTest() {}

    private static Score read(int lines, String instrument) throws Exception {
        String source = """
                <museScore version="4.0"><Score><Part><Staff id="1">
                  <StaffType group="percussion"><lines>%d</lines></StaffType>
                </Staff><Instrument>%s</Instrument></Part><Staff id="1"><Measure><voice>
                  <Chord><durationType>quarter</durationType><Note><pitch>36</pitch></Note></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>38</pitch></Note></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>42</pitch></Note></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>46</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """.formatted(lines, instrument);
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
    }

    public static void main(String[] args) throws Exception {
        NoteheadTest.run();
        String kit = "<useDrumset>1</useDrumset>";
        var standard = new DrumMap(Xml.parse(new ByteArrayInputStream(
                ("<Instrument>" + kit + "</Instrument>").getBytes(StandardCharsets.UTF_8))));
        var special = java.util.Map.of(27, Notehead.SLASH, 28, Notehead.SLASH_X, 37, Notehead.SLASHED,
                52, Notehead.HEAVY_X_HAT, 58, Notehead.TI, 62, Notehead.ORNATE_X, 75, Notehead.SQUARE,
                79, Notehead.BACK_SLASHED, 86, Notehead.SLASH_X, 87, Notehead.SLASH);
        special.forEach((pitch, expected) -> {
            if (standard.lookup(pitch, 5, 4).head() != expected)
                throw new AssertionError("Incorrect standard head at pitch " + pitch);
        });
        String symbols = """
                <Drum pitch="42"><head>diamond</head><noteheads>
                  <whole>noteheadSlashX</whole><half>noteheadXOrnate</half>
                  <quarter>noteheadHeavyXHat</quarter>
                </noteheads><line>-3</line></Drum>
                """;
        var mixed = new DrumMap(Xml.parse(new ByteArrayInputStream(
                ("<Instrument>" + symbols + "</Instrument>").getBytes(StandardCharsets.UTF_8))));
        if (mixed.lookup(42, 5, 1).head() != Notehead.SLASH_X
                || mixed.lookup(42, 5, 2).head() != Notehead.ORNATE_X
                || mixed.lookup(42, 5, 16).head() != Notehead.HEAVY_X_HAT)
            throw new AssertionError("Custom kit heads must follow written value");
        var customHead = read(5, kit + symbols).staves().get(0).get(0).events().get(2);
        if (customHead.style().head() != Notehead.HEAVY_X_HAT)
            throw new AssertionError("Custom percussion symbol lost");
        for (int lines : new int[]{1, 5}) {
            var score = read(lines, kit);
            var events = score.staves().get(0).get(0).events();
            var heads = events.stream().map(event -> event.style().head()).toList();
            if (!heads.equals(List.of(Notehead.NORMAL, Notehead.NORMAL, Notehead.CROSS, Notehead.CIRCLE_X)))
                throw new AssertionError("Unexpected kit heads " + heads);
            var anchors = Layout.engrave(score, 100).anchors();
            int[] rows = {7, 3, -1, -1};
            for (int i = 0; i < rows.length; i++) {
                var a = anchors.get(i);
                if (Math.abs(a.y() - a.top() - (5 - lines + rows[i]) * .5) > .001)
                    throw new AssertionError("Incorrect kit position " + i);
            }
        }
        var custom = read(5, kit + "<Drum pitch='42'><line>2</line><head>diamond</head><stem>up</stem></Drum>")
                .staves().get(0).get(0).events();
        if (custom.get(0).step() != DrumMap.CENTER || custom.get(2).step() != DrumMap.CENTER + 2
                || custom.get(2).style().head() != Notehead.DIAMOND || custom.get(2).stem() != 1)
            throw new AssertionError("Explicit map must replace the standard kit");
        if (read(5, "").staves().get(0).get(0).events().stream().anyMatch(e -> e.step() != DrumMap.CENTER))
            throw new AssertionError("A percussion clef alone does not select a drum kit");
        System.out.println("Drum map checks passed");
    }
}

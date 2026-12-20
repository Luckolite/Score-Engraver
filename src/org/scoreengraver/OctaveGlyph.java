package org.scoreengraver;

/** SMuFL octave signs. Advances are measured in staff spaces at the printed size. */
enum OctaveGlyph {
    EIGHT("8", 0xe510, 1.24), EIGHT_ABOVE("8va", 0xe511, 2.84), EIGHT_BELOW("8vb", 0xe51c, 2.55),
    FIFTEEN("15", 0xe514, 2.14), FIFTEEN_ABOVE("15ma", 0xe515, 4.21), FIFTEEN_BELOW("15mb", 0xe51d, 3.94),
    TWENTY_TWO("22", 0xe517, 2.4), TWENTY_TWO_ABOVE("22ma", 0xe518, 4.57), TWENTY_TWO_BELOW("22mb", 0xe51e, 4.28);

    static final double SIZE = 3.2;
    // Ink bounds at SIZE from the music glyph baseline.
    static final double ASCENT = 1.482, DESCENT = .033;
    private final String label;
    final int code;
    final double width;

    OctaveGlyph(String label, int code, double width) {
        this.label = label;
        this.code = code;
        this.width = width;
    }

    static OctaveGlyph find(String label) {
        for (var glyph : values()) if (glyph.label.equals(label)) return glyph;
        return null;
    }

    static double width(String label) {
        var glyph = find(label);
        return glyph == null ? TextMetrics.ems(label) * Score.TextStyle.standard(Score.Mark.OCTAVE).size() : glyph.width;
    }
}

package org.scoreengraver;

import static org.scoreengraver.Score.TextStyle;

/** Native Edwin advances in font ems. Bold values come from independently rendered repeated-glyph controls. */
final class NativeEdwinAdvance {
    private NativeEdwinAdvance() {}

    private static final String CHARACTERS = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz:.?,/-!()[]+;='\"&%$#@";
    private static final double[] BOLD = {
        .2873, .5796, .5796, .5796, .5796, .5796, .5796, .5796, .5796, .5796,
        .5796,
        .8215, .7862, .7761, .8416, .7660, .7257, .8416, .8769, .4485, .6552,
        .8215, .7257, .9878, .8416, .8416, .7509, .8416, .8416, .6854, .7509,
        .8416, .7660, 1.0180, .7257, .7257, .6753,
        .6148, .6552, .5594, .6703, .5796, .3729, .6048, .6904, .3729, .3528,
        .6904, .3528, .9727, .6904, .6148, .6703, .6552, .5443, .5090, .4233,
        .6904, .6148, .8971, .6148, .6148, .5393,
        .2822, .2822, .5040, .2822, .3125, .3377, .2973, .3931, .3931, .3931,
        .3931, .6098, .2822, .6098, .2419, .3377, .8568, .8416, .5796, .5796,
        .7509,
    };

    static boolean supports(TextStyle style) {
        return !(style.bold() && style.italic()) && style.script() == TextStyle.Script.NONE
                && !style.enclosure().visible() && !style.decoration().visible() && !style.families().isEmpty()
                && style.families().get(0).equalsIgnoreCase("Edwin");
    }

    static double ems(char character, TextStyle style) {
        if (style.bold()) return boldEms(character);
        return style.italic() ? NativeFrameMetrics.italicAdvance(character) : NativeFrameMetrics.regularAdvance(character);
    }

    static double boldEms(char character) {
        int index = CHARACTERS.indexOf(character);
        return index < 0 ? 0 : BOLD[index];
    }
}

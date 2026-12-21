package org.scoreengraver;

import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.InstrumentDirection.Symbol;

/** A single music glyph printed as an authored native text annotation. */
record NativeTextSymbol(Inline optical, SymbolRole role, int color) {
    static int singleCode(StyledText text) {
        String value = text.value().strip();
        if (value.length() != 1) return -1;
        int code = value.charAt(0);
        if (code < 0xe000 || code > 0xf8ff) return -1;
        return SmuflGlyphs.find(code) == null && InstrumentDirection.glyph(code) == null ? -1 : code;
    }

    static NativeTextSymbol of(Direction d) {
        if (d.placement().minimumDistance() == null || d.style().enclosure().visible()) return null;
        var role = switch (d.mark()) {
            case WORDS -> SymbolRole.STAFF_TEXT;
            case SYSTEM_TEXT -> SymbolRole.SYSTEM_TEXT;
            case EXPRESSION -> SymbolRole.EXPRESSION;
            case PLAY_TECHNIQUE -> SymbolRole.PLAY_TECHNIQUE;
            default -> null;
        };
        if (role == null) return null;
        int code = singleCode(d.content());
        if (code < 0) return null;
        var geometry = inline(code, d.mark() == Mark.PLAY_TECHNIQUE, d.content().musicScale());
        TextStyle appearance = d.content().runs().size() == 1 ? d.content().runs().get(0).style() : d.style();
        geometry = geometry.shifted(d.content().glyphScriptShift(appearance));
        return new NativeTextSymbol(geometry, role, appearance.argb());
    }

    record Inline(Symbol metrics, double scale, double verticalScale, double baselineShift, double advance) {
        double fontSize() { return 4 * verticalScale; }
        double aspect() { return scale / verticalScale; }
        double width() { return metrics.width() * scale; }
        double rise() { return (metrics.height() - metrics.descent()) * verticalScale - baselineShift; }
        double drop() { return metrics.descent() * verticalScale + baselineShift; }
        Inline shifted(double offset) {
            return offset == 0 ? this : new Inline(metrics, scale, verticalScale, baselineShift + offset, advance);
        }
    }

    static Inline inline(int code, boolean playTechnique) { return inline(code, playTechnique, 1); }

    static Inline inline(int code, boolean playTechnique, double factor) {
        if (code < 0xe000 || code > 0xf8ff) return null;
        var metrics = SmuflGlyphs.find(code);
        if (metrics == null) metrics = InstrumentDirection.glyph(code);
        if (metrics == null) return null;
        String name = SmuflGlyphs.name(code);
        Mark mark = playTechnique ? Mark.PLAY_TECHNIQUE : Mark.WORDS;
        double scale = nativeScale(name, code, mark);
        var optical = playTechnique ? null : aspect(name);
        double x = optical == null ? scale : optical.horizontal();
        double y = optical == null ? scale : optical.vertical();
        double advance = optical == null ? metrics.width() : optical.advance();
        return new Inline(metrics, x * factor, y * factor, baselineShift(name, scale, mark) * factor,
                advance * x * factor);
    }

    static Inline creditInline(int code, double fontSize) {
        if (code < 0xe000 || code > 0xf8ff) return null;
        var metrics = SmuflGlyphs.find(code);
        if (metrics == null) return null;
        double scale = fontSize / 4;
        return new Inline(metrics, scale, scale, 0, metrics.width() * scale);
    }

    /** Native page text uses a dedicated musical-text font size and origin. */
    static Inline nativePageInline(int code, double fontSize) {
        var metrics = SmuflGlyphs.find(code);
        if (metrics == null) return null;
        String name = SmuflGlyphs.name(code);
        double unit = fontSize / 4;
        double x = .8, y = .8;
        double shift = switch (name) {
            case "gClef" -> -.86;
            case "fClef" -> -2.46;
            case "metNoteQuarterUp" -> -.26;
            case "accidentalSharp", "restQuarter" -> -1.66;
            default -> -.06;
        };
        switch (name) {
            case "accidentalSharp" -> { x = .787; y = .765; }
            case "noteheadBlack" -> { x = .891; y = .896; }
            case "metNoteQuarterUp" -> { x = .771; y = .750; }
            case "dynamicForte" -> { x = 1.78; y = 1.97; shift = .247; }
            default -> {}
        }
        return new Inline(metrics, x * unit, y * unit, shift * unit, metrics.width() * x * unit);
    }

    static Inline navigationInline(int code, double factor, double fontSize) {
        if (code < 0xe047 || code > 0xe04b) return repeatLiteral(code, factor, fontSize);
        var metrics = SmuflGlyphs.find(code);
        if (metrics == null) return null;
        double horizontal = switch (code) {
            case 0xe047 -> .721;
            case 0xe048 -> .732;
            default -> .725;
        };
        double advance = switch (code) {
            case 0xe047 -> 1.586;
            case 0xe048 -> 2.783;
            case 0xe049 -> 2.388;
            default -> 1.163;
        };
        double shift = (code >= 0xe04a ? .718 : .332) * factor - .3625 * (fontSize - 2 * factor);
        return new Inline(metrics, horizontal * factor, .725 * factor, shift, advance * factor);
    }

    /** Repeat-text music uses a larger music-font em than ordinary staff text. */
    private static Inline repeatLiteral(int code, double factor, double fontSize) {
        var ordinary = inline(code, false, 1.795 * factor);
        if (ordinary == null) return null;
        String name = SmuflGlyphs.name(code);
        if (name == null) return ordinary;
        double baseline = switch (name) {
            case "gClef" -> -.092;
            case "fClef" -> -1.441;
            case "cClef" -> -.732;
            case "accidentalFlat" -> -.799;
            case "accidentalNatural" -> -.983;
            case "accidentalSharp" -> -.969;
            case "noteheadBlack", "noteheadHalf", "noteheadWhole" -> -.732;
            case "restQuarter" -> -.913;
            case "restHalf" -> -1.245;
            case "restWhole" -> -1.439;
            case "fermataAbove" -> -.982;
            case "articStaccatoAbove" -> -1.331;
            case "articAccentAbove" -> -1.102;
            case "ornamentTrill" -> .267;
            case "ornamentTurn" -> -.158;
            case "ornamentMordent" -> -.085;
            case "dynamicPiano" -> -.271;
            case "dynamicForte" -> .314;
            case "dynamicMezzo" -> .075;
            case "metNoteQuarterUp" -> .010;
            case "keyboardPedalPed" -> .543;
            case "stringsDownBow" -> -.266;
            case "pictChimes" -> .834;
            case "brassMuteClosed" -> -.333;
            case "wiggleArpeggiatoUp" -> -.557;
            case "flag8thUp" -> -1.893;
            case "repeat1Bar" -> -1.052;
            default -> ordinary.baselineShift() / factor;
        };
        double x = ordinary.scale(), y = ordinary.verticalScale(), advance = ordinary.advance();
        if (name.equals("accidentalNatural") || name.equals("accidentalSharp")) {
            x = (name.equals("accidentalNatural") ? .740 : .714) * factor;
            y = (name.equals("accidentalNatural") ? .695 : .694) * factor;
            advance *= x / ordinary.scale();
        }
        double shift = baseline * factor - .3625 * (fontSize - 2 * factor);
        return new Inline(ordinary.metrics(), x, y, shift, advance);
    }

    /** Optical dimensions measured in text role against printed controls; advance is Bravura's font metric. */
    private record Aspect(double horizontal, double vertical, double advance) {}
    private static Aspect aspect(String name) {
        if (name == null) return null;
        return switch (name) {
            case "dynamicPiano" -> new Aspect(.870, .981, 1.460);
            case "dynamicForte" -> new Aspect(.901, .995, 1.456);
            case "dynamicMezzo" -> new Aspect(.782, .852, 1.748);
            case "dynamicRinforzando" -> new Aspect(.775, .881, 1.108);
            case "dynamicSforzando" -> new Aspect(.869, .903, .916);
            case "dynamicZ" -> new Aspect(.984, .894, .976);
            case "dynamicPP" -> new Aspect(.861, .982, 2.908);
            case "dynamicFF" -> new Aspect(.932, .995, 2.436);
            case "dynamicMF" -> new Aspect(.820, .995, 3.188);
            case "dynamicMP" -> new Aspect(.798, .981, 3.304);
            case "dynamicForzando" -> new Aspect(.887, .995, 1.988);
            case "dynamicFortePiano" -> new Aspect(.914, .995, 2.476);
            case "keyboardPedalPed" -> new Aspect(.630, .647, 4.076);
            case "keyboardPedalP" -> new Aspect(.591, .647, 1.972);
            case "keyboardPedalE" -> new Aspect(.586, .662, .848);
            case "keyboardPedalD" -> new Aspect(.574, .618, .988);
            case "keyboardPedalDot" -> new Aspect(.634, .710, .344);
            case "noteheadDiamondBlack" -> new Aspect(.412, .358, .980);
            case "accidentalDoubleSharp" -> new Aspect(.450, .441, 1);
            case "accidentalDoubleFlat" -> new Aspect(.365, .415, 1.652);
            case "accidentalFlat" -> new Aspect(.364, .414, .904);
            case "csymAccidentalFlat" -> new Aspect(.541, .565, 1.136);
            case "csymAccidentalNatural" -> new Aspect(.711, .597, .736);
            case "csymAccidentalSharp" -> new Aspect(.594, .585, 1.24);
            case "metNoteWhole" -> new Aspect(.314, .381, 1.836);
            case "metNoteHalfUp" -> new Aspect(.378, .378, 1.364);
            case "metNoteQuarterUp" -> new Aspect(.389, .379, 1.328);
            case "metNote8thUp" -> new Aspect(.403, .389, 2.136);
            case "metNote16thUp" -> new Aspect(.412, .395, 2.088);
            case "metNote32ndUp" -> new Aspect(.400, .374, 2.152);
            default -> null;
        };
    }

    private static double nativeScale(String name, int code, Mark mark) {
        if (mark == Mark.PLAY_TECHNIQUE) return 1;
        if (name == null) return code == 0xe650 ? .64 : .404;
        if (name.startsWith("figbass")) return .934;
        if (name.startsWith("pict") || name.startsWith("accdn")) return .505;
        return switch (name) {
            case "noteheadBlack", "noteheadHalf" -> .451;
            case "noteheadWhole", "noteheadDoubleWhole" -> .44;
            case "ornamentTrill", "ornamentTurn", "ornamentMordent" -> .733;
            case "keyboardPedalUp" -> .531;
            case "keyboardPedalHalf" -> .656;
            case "dynamicCrescendoHairpin", "dynamicDiminuendoHairpin", "dynamicHairpinParenthesisLeft",
                    "dynamicHairpinParenthesisRight", "dynamicHairpinBracketLeft", "dynamicHairpinBracketRight" -> .833;
            case "metAugmentationDot" -> .515;
            default -> .404;
        };
    }

    private static double baselineShift(String name, double scale, Mark mark) {
        if (mark == Mark.PLAY_TECHNIQUE || name == null) return 0;
        // Specialty glyphs use the musical text fallback's baseline, two glyph spaces higher.
        if (name.equals("gClef")) return -scale;
        if (name.startsWith("fClef")) return -3 * scale;
        if (name.equals("csymAccidentalFlat")) return .09;
        if (name.equals("csymAccidentalNatural")) return .205;
        if (name.equals("csymAccidentalSharp")) return .12;
        if (name.equals("metNoteWhole")) return -.076;
        if (name.equals("metNoteQuarterUp") || name.equals("metNoteHalfUp") || name.equals("metNote8thUp")
                || name.equals("metNote16thUp") || name.equals("metNote32ndUp")) return -.1;
        if (name.equals("metNote64thUp") || name.equals("metNote128thUp") || name.equals("metNote1024thUp")) return -.242;
        if (name.equals("metAugmentationDot")) return -.093;
        if (name.startsWith("notehead")) return switch (name) {
            case "noteheadBlack", "noteheadHalf", "noteheadWhole", "noteheadDoubleWhole" -> 0;
            default -> -2 * scale;
        };
        return name.startsWith("chant") || name.startsWith("mensural") || name.startsWith("kievan")
                || name.startsWith("accSagittal") || name.startsWith("accidental") || name.startsWith("rest")
                || name.startsWith("artic") || name.startsWith("fermata") || name.startsWith("cClef") ? -2 * scale : 0;
    }

    double width() { return optical.width(); }
    double rise() { return optical.rise(); }
    double drop() { return optical.drop(); }

    SymbolMark mark(double left, double y) {
        var metrics = optical.metrics();
        var glyph = new Glyph(metrics.code(), left - metrics.left() * optical.scale(), y + optical.baselineShift(),
                optical.scale(), false, optical.verticalScale(), color);
        return SmuflGlyphs.mark(glyph, metrics, role);
    }
}

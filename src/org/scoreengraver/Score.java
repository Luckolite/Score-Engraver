package org.scoreengraver;

import java.math.BigInteger;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.Set;

/** Sounding time and written duration are independent, particularly for tuplets. */
public record Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                    List<Credits.Entry> credits, Numbering numbering, PartNames names, StaffVisibility visibility,
                    double spacingRatio, double lastSystemFillLimit, SystemLayout systemLayout,
                    Set<Integer> mensurstriche, HorizontalStyle horizontalStyle, Map<Integer, Time> forwardExtents) {
    public Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                 List<Credits.Entry> credits, Numbering numbering, PartNames names, StaffVisibility visibility,
                 double spacingRatio, double lastSystemFillLimit, SystemLayout systemLayout,
                 Set<Integer> mensurstriche, HorizontalStyle horizontalStyle) {
        this(staves, groups, joinedBarlines, paper, form, credits, numbering, names, visibility, spacingRatio,
                lastSystemFillLimit, systemLayout, mensurstriche, horizontalStyle, Map.of());
    }

    public Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                 List<Credits.Entry> credits, Numbering numbering, PartNames names, StaffVisibility visibility,
                 double spacingRatio, double lastSystemFillLimit, SystemLayout systemLayout, Set<Integer> mensurstriche) {
        this(staves, groups, joinedBarlines, paper, form, credits, numbering, names, visibility, spacingRatio,
                lastSystemFillLimit, systemLayout, mensurstriche, HorizontalStyle.DEFAULT);
    }
    public Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                 List<Credits.Entry> credits, Numbering numbering, PartNames names, StaffVisibility visibility,
                 double spacingRatio, double lastSystemFillLimit, SystemLayout systemLayout) {
        this(staves, groups, joinedBarlines, paper, form, credits, numbering, names, visibility, spacingRatio,
                lastSystemFillLimit, systemLayout, Set.of());
    }

    public static final double DEFAULT_SPACING_RATIO = 1.5;
    public static final double DEFAULT_LAST_SYSTEM_FILL = .3;

    /** Change the empty-staff policy without altering events, breaks or the source score. */
    public Score withStaffVisibility(StaffVisibility policy) {
        if (policy == visibility) return this;
        return new Score(staves, groups, joinedBarlines, paper, form, credits, numbering, names,
                java.util.Objects.requireNonNull(policy), spacingRatio, lastSystemFillLimit, systemLayout, mensurstriche, horizontalStyle, forwardExtents);
    }

    /** Override the occupied fraction below which the last system keeps natural spacing.
     * Zero justifies even short endings. One keeps spare room at the right margin. */
    public Score withLastSystemFillLimit(double fraction) {
        if (fraction == lastSystemFillLimit) return this;
        return new Score(staves, groups, joinedBarlines, paper, form, credits, numbering, names,
                visibility, spacingRatio, fraction, systemLayout, mensurstriche, horizontalStyle, forwardExtents);
    }

    public Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                 List<Credits.Entry> credits, Numbering numbering, PartNames names, StaffVisibility visibility,
                 double spacingRatio, double lastSystemFillLimit) {
        this(staves, groups, joinedBarlines, paper, form, credits, numbering, names, visibility, spacingRatio,
                lastSystemFillLimit, SystemLayout.EMPTY);
    }

    public Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                 List<Credits.Entry> credits, Numbering numbering, PartNames names, StaffVisibility visibility,
                 double spacingRatio) {
        this(staves, groups, joinedBarlines, paper, form, credits, numbering, names, visibility, spacingRatio,
                DEFAULT_LAST_SYSTEM_FILL);
    }

    public Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                 List<Credits.Entry> credits, Numbering numbering, PartNames names, StaffVisibility visibility) {
        this(staves, groups, joinedBarlines, paper, form, credits, numbering, names, visibility, DEFAULT_SPACING_RATIO);
    }

    public Score(List<List<Bar>> staves, List<Group> groups, Set<Integer> joinedBarlines, Paper paper, Form form,
                 List<Credits.Entry> credits, Numbering numbering, PartNames names) {
        this(staves, groups, joinedBarlines, paper, form, credits, numbering, names, StaffVisibility.ALL);
    }

    public enum Join {
        BRACE(.356), BRACKET(.45), LINE(.376), SQUARE(.5);

        final double gap;

        Join(double gap) { this.gap = gap; }

        double width(int span) {
            return switch (this) {
                case BRACE -> switch (span) {
                    case 1 -> .36;
                    case 2 -> .905;
                    case 3 -> 1.30;
                    default -> 1.563;
                };
                case BRACKET -> .45;
                case LINE -> .302;
                case SQUARE -> .11;
            };
        }
    }
    public record Group(int first, int last, Join join, double width, double gap) {
        public Group(int first, int last, Join join) {
            this(first, last, join, join.width(last - first + 1), join.gap);
        }

        public Group {
            if (!(width > 0 && gap >= 0 && Double.isFinite(width + gap)))
                throw new IllegalArgumentException("Invalid staff group geometry");
        }
    }

    boolean braced(int above, int below) {
        for (var group : groups)
            if (group.join == Join.BRACE && group.first <= above && group.last >= below) return true;
        return false;
    }

    public Score(List<List<Bar>> staves) {
        this(staves, List.of(), Set.of(), Paper.LETTER, Form.plain(staves.isEmpty() ? 0 : staves.get(0).size()),
                List.of(), Numbering.defaults(List.of()), new PartNames(List.of()));
    }

    public Score {
        java.util.Objects.requireNonNull(systemLayout);
        java.util.Objects.requireNonNull(horizontalStyle);
        if (!(spacingRatio >= 1 && spacingRatio <= 2))
            throw new IllegalArgumentException("Spacing ratio must be between uniform and proportional");
        if (!(lastSystemFillLimit >= 0 && lastSystemFillLimit <= 1))
            throw new IllegalArgumentException("Last system fill limit must be a fraction");
        credits = List.copyOf(credits);
        joinedBarlines = Set.copyOf(joinedBarlines);
        for (int index : joinedBarlines)
            if (index < 0 || index + 1 >= staves.size()) throw new IllegalArgumentException("Invalid barline span");
        mensurstriche = Set.copyOf(mensurstriche);
        for (int index : mensurstriche)
            if (index < 0 || index + 1 >= staves.size() || joinedBarlines.contains(index))
                throw new IllegalArgumentException("Invalid inter-staff barline");
        groups = List.copyOf(groups);
        for (Group group : groups)
            if (group.first() < 0 || group.first() > group.last() || group.last() >= staves.size())
                throw new IllegalArgumentException("Invalid staff group");
        staves = staves.stream().map(List::copyOf).collect(JavaCompat.immutableList());
        if (staves.isEmpty() || staves.get(0).isEmpty()
                || staves.stream().mapToInt(List::size).distinct().count() != 1)
            throw new IllegalArgumentException("Expected aligned, nonempty staves");
        var extensions = new HashMap<Integer, Time>();
        for (var entry : forwardExtents.entrySet()) {
            int measure = entry.getKey();
            Time extent = entry.getValue();
            if (measure < 0 || measure >= staves.get(0).size() || extent.compareTo(Time.ZERO) < 0)
                throw new IllegalArgumentException("Invalid explicit forward extent");
            if (extent.compareTo(eventExtent(staves, measure)) > 0) extensions.put(measure, extent);
        }
        forwardExtents = Map.copyOf(extensions);
    }

    Time forwardExtent(int measure) { return forwardExtents.getOrDefault(measure, Time.ZERO); }

    /** Actual elapsed written time, including explicit forward cursor motion and pickup measures. */
    public Time measureDuration(int measure) {
        Time end = eventExtent(staves, measure);
        Time forward = forwardExtent(measure);
        if (forward.compareTo(end) > 0) end = forward;
        return end.equals(Time.ZERO) ? staves.get(0).get(measure).opening().meter().duration() : end;
    }

    private static Time eventExtent(List<List<Bar>> staves, int measure) {
        Time end = Time.ZERO;
        for (var staff : staves) {
            Bar bar = staff.get(measure);
            if (bar.repeat() != null && bar.opening().meter().duration().compareTo(end) > 0)
                end = bar.opening().meter().duration();
            for (Event event : bar.events()) {
                Time finish = event.onset().plus(event.duration());
                if (finish.compareTo(end) > 0) end = finish;
            }
        }
        return end;
    }

    public record Time(long numerator, long denominator) implements Comparable<Time> {
        public static final Time ZERO = new Time(0, 1);

        public Time {
            if (denominator <= 0 || numerator == Long.MIN_VALUE) throw new IllegalArgumentException();
            long a = Math.abs(numerator), b = denominator;
            while (b != 0) {
                long remainder = a % b;
                a = b;
                b = remainder;
            }
            numerator /= a;
            denominator /= a;
        }

        static Time reduced(BigInteger numerator, BigInteger denominator) {
            BigInteger gcd = numerator.gcd(denominator);
            return new Time(JavaCompat.longExact(numerator.divide(gcd)), JavaCompat.longExact(denominator.divide(gcd)));
        }

        Time scaled(int factor, int divisor) {
            try {
                return new Time(Math.multiplyExact(numerator, factor), Math.multiplyExact(denominator, divisor));
            } catch (ArithmeticException overflow) {
                return reduced(BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(factor)),
                        BigInteger.valueOf(denominator).multiply(BigInteger.valueOf(divisor)));
            }
        }

        public Time plus(Time t) {
            if (t.numerator == 0) return this;
            if (numerator == 0) return t;
            try {
                if (denominator == t.denominator) return new Time(Math.addExact(numerator, t.numerator), denominator);
                return new Time(Math.addExact(Math.multiplyExact(numerator, t.denominator),
                        Math.multiplyExact(t.numerator, denominator)), Math.multiplyExact(denominator, t.denominator));
            } catch (ArithmeticException overflow) {
                BigInteger a = BigInteger.valueOf(denominator), b = BigInteger.valueOf(t.denominator);
                return reduced(BigInteger.valueOf(numerator).multiply(b)
                        .add(BigInteger.valueOf(t.numerator).multiply(a)), a.multiply(b));
            }
        }

        @Override public int compareTo(Time t) {
            if (denominator == t.denominator) return Long.compare(numerator, t.numerator);
            try {
                return Long.compare(Math.multiplyExact(numerator, t.denominator),
                        Math.multiplyExact(t.numerator, denominator));
            } catch (ArithmeticException overflow) {
                return BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(t.denominator))
                        .compareTo(BigInteger.valueOf(t.numerator).multiply(BigInteger.valueOf(denominator)));
            }
        }

        public double quarters() { return (double) numerator / denominator; }
    }

    public enum Mark { LEGATO, OPEN_STRING, SIGN, JUMP, REPEAT_MARKER, REPEAT_OPEN_MARKER, REPEAT_JUMP, NAVIGATION_WORDS, BREATH, FINGERING, LEFT_GUITAR_FINGERING, RIGHT_GUITAR_FINGERING, GUITAR_HAMMER_FINGERING, STYLED_FINGERING, STRING_TECHNIQUE, FERMATA, LEFT_FERMATA, RIGHT_FERMATA, BOW, ENDING, HARMONY, FIGURED_BASS, DYNAMIC, WORDS, STICKING, PLAY_TECHNIQUE, SYSTEM_TEXT, INSTRUMENT_CHANGE, INSTRUMENT_SYMBOL, FREE_SYMBOL, LITERAL_ORNAMENT, EXPRESSION, REHEARSAL, TEMPO, CRESCENDO, DIMINUENDO, STOP, WEDGE_CONTINUE, OCTAVE, OCTAVE_END, OCTAVE_CONTINUE, EXTENSION, IMAGE, TREMOLO_BAR, STRING_TUNINGS }

    /** Numbered horizontal notation, independent of its optional opening text. */
    public record Extension(Kind kind, Action action, String number, PedalSign sign, DirectionLine line,
                            LineText text, OrnamentSigns ornamentSigns, SymbolAppearance appearance, NativePositions nativePositions) {
        public Extension(Kind kind, Action action, String number, PedalSign sign, DirectionLine line,
                         LineText text, OrnamentSigns ornamentSigns, SymbolAppearance appearance) {
            this(kind, action, number, sign, line, text, ornamentSigns, appearance, NativePositions.NONE);
        }

        public Extension(Kind kind, Action action, String number, PedalSign sign, DirectionLine line,
                         LineText text, OrnamentSigns ornamentSigns) {
            this(kind, action, number, sign, line, text, ornamentSigns, SymbolAppearance.STANDARD);
        }

        public record SymbolAppearance(double scale, double distanceDelta) {
            static final SymbolAppearance STANDARD = new SymbolAppearance(1, 0);
            public SymbolAppearance {
                if (!(scale > 0 && Double.isFinite(scale) && Double.isFinite(distanceDelta)))
                    throw new IllegalArgumentException("Invalid extension symbol appearance");
            }
        }

        Extension withAppearance(SymbolAppearance style) {
            return style.equals(appearance) ? this : new Extension(kind, action, number, sign, line, text, ornamentSigns, style, nativePositions);
        }
        public Extension(Kind kind, Action action, String number, PedalSign sign, DirectionLine line, LineText text) {
            this(kind, action, number, sign, line, text, OrnamentSigns.NONE);
        }

        Extension withSigns(OrnamentSigns signs) {
            return signs.signs().isEmpty() ? this : new Extension(kind, action, number, sign, line, text, signs, appearance, nativePositions);
        }

        public record NativePosition(LabelPlacement position, double endOffsetX) {
            public NativePosition {
                java.util.Objects.requireNonNull(position);
                if (!Double.isFinite(endOffsetX)) throw new IllegalArgumentException("Invalid extension end offset");
            }
        }

        public record NativePositions(NativePosition fallback, NativePosition continuation, List<NativePosition> segments) {
            static final NativePositions NONE = new NativePositions(null, null, List.of());

            public NativePositions(NativePosition fallback, List<NativePosition> segments) {
                this(fallback, fallback, segments);
            }

            public NativePositions { segments = List.copyOf(segments); }

            NativePosition segment(int index) {
                return index < segments.size() ? segments.get(index) : index == 0 ? fallback : continuation;
            }
        }

        Extension withNativePositions(NativePositions positions) {
            return positions.equals(nativePositions) ? this
                    : new Extension(kind, action, number, sign, line, text, ornamentSigns, appearance, positions);
        }

        public record LineText(StyledText continuation, StyledText end, boolean visible) {
            static final LineText DEFAULT = new LineText(new StyledText(""), new StyledText(""), true);
        }

        public Extension(Kind kind, Action action, String number, PedalSign sign, DirectionLine line) {
            this(kind, action, number, sign, line, LineText.DEFAULT);
        }

        public enum PedalSign { DEFAULT, NONE, PED, P, SOST, S, LIFT }
        public Extension(Kind kind, Action action, String number, PedalSign sign) {
            this(kind, action, number, sign, DirectionLine.standard(kind));
        }
        public Extension(Kind kind, Action action, String number) {
            this(kind, action, number, PedalSign.DEFAULT);
        }
        public enum Kind {
            PEDAL, PEDAL_HOOK, PEDAL_SIGNS, RELEASE, TRILL, WAVE, DASHES, SOLID, BRACKET, FIGURE,
            VIBRATO, VIBRATO_WIDE, VIBRATO_SAWTOOTH, VIBRATO_SAWTOOTH_WIDE, NATIVE_TEXT,
            NATIVE_TRILL, NATIVE_PRALL, NATIVE_UPPRALL, NATIVE_DOWNPRALL;

            Kind family() {
                return switch (this) {
                    case PEDAL_HOOK, PEDAL_SIGNS, RELEASE -> PEDAL;
                    case WAVE, NATIVE_TRILL, NATIVE_PRALL, NATIVE_UPPRALL, NATIVE_DOWNPRALL -> TRILL;
                    case VIBRATO_WIDE, VIBRATO_SAWTOOTH, VIBRATO_SAWTOOTH_WIDE -> VIBRATO;
                    case SOLID, NATIVE_TEXT -> DASHES;
                    default -> this;
                };
            }
        }
        public enum Action {
            START, RESUME, CHANGE, END, DISCONTINUE, SINGLE;

            boolean closes() { return this == END || this == DISCONTINUE; }
        }
        public Extension {
            java.util.Objects.requireNonNull(nativePositions);
            if (number == null || number.isBlank()) number = "1";
        }
    }
    /** Uniform staff text style, with type size expressed in staff spaces. */
    public record TextStyle(boolean bold, boolean italic, double size, Enclosure enclosure,
                            java.util.List<String> families, TextDecoration decoration, int argb, String musicFont, Script script) {
        public enum Script {
            NONE(1, 0, 0), SUPERSCRIPT(.6, -.425, -.413), SUBSCRIPT(.6, .227, .229);
            final double scale, offset, musicOffset;
            Script(double scale, double offset, double musicOffset) {
                this.scale = scale; this.offset = offset; this.musicOffset = musicOffset;
            }
        }

        public TextStyle(boolean bold, boolean italic, double size, Enclosure enclosure,
                         java.util.List<String> families, TextDecoration decoration, int argb, String musicFont) {
            this(bold, italic, size, enclosure, families, decoration, argb, musicFont, Script.NONE);
        }

        public TextStyle(boolean bold, boolean italic, double size, Enclosure enclosure,
                         java.util.List<String> families, TextDecoration decoration, int argb) {
            this(bold, italic, size, enclosure, families, decoration, argb, "");
        }
        public TextStyle(boolean bold, boolean italic, double size, Enclosure enclosure,
                         java.util.List<String> families, TextDecoration decoration) {
            this(bold, italic, size, enclosure, families, decoration, NoteColors.BLACK);
        }
        public TextStyle {
            families = families.stream().filter(TextFonts::valid).collect(JavaCompat.immutableList());
            java.util.Objects.requireNonNull(decoration);
            java.util.Objects.requireNonNull(script);
            musicFont = musicFont == null ? "" : musicFont.strip();
        }

        public TextStyle(boolean bold, boolean italic, double size, Enclosure enclosure) {
            this(bold, italic, size, enclosure, java.util.List.of(), TextDecoration.NONE);
        }

        public TextStyle withFamilies(java.util.List<String> names) {
            return new TextStyle(bold, italic, size, enclosure, names, decoration, argb, musicFont, script);
        }

        TextStyle withSize(double value) {
            return new TextStyle(bold, italic, value, enclosure, families, decoration, argb, musicFont, script);
        }

        TextStyle withFlags(boolean b, boolean i) {
            return new TextStyle(b, i, size, enclosure, families, decoration, argb, musicFont, script);
        }
        public TextStyle(boolean bold, boolean italic, double size) {
            this(bold, italic, size, Enclosure.NONE);
        }

        public TextStyle withEnclosure(Enclosure frame) {
            return new TextStyle(bold, italic, size, frame, families, decoration, argb, musicFont, script);
        }

        public TextStyle(boolean bold, boolean italic, double size, Enclosure enclosure, java.util.List<String> families) {
            this(bold, italic, size, enclosure, families, TextDecoration.NONE);
        }

        public TextStyle withDecoration(TextDecoration value) {
            return new TextStyle(bold, italic, size, enclosure, families, value, argb, musicFont, script);
        }

        public TextStyle withColor(int color) {
            return new TextStyle(bold, italic, size, enclosure, families, decoration, color, musicFont, script);
        }

        TextStyle withMusicFont(String value) {
            return new TextStyle(bold, italic, size, enclosure, families, decoration, argb, value, script);
        }

        public double printedSize() { return size * script.scale; }
        public double baselineShift() { return size * script.offset; }
        TextStyle withScript(Script value) {
            return new TextStyle(bold, italic, size, enclosure, families, decoration, argb, musicFont, value);
        }

        boolean hasExplicitAppearance() {
            return !families.isEmpty() || !decoration.equals(TextDecoration.NONE) || argb != NoteColors.BLACK
                    || script != Script.NONE;
        }

        static TextStyle standard(Mark mark) {
            return mark == Mark.REHEARSAL ? new TextStyle(true, false, 2.3, Enclosure.BOX)
                    : new TextStyle(false, mark == Mark.EXPRESSION, 1.8);
        }
    }

    /** Anchor a chord name at the left, middle or right of its notehead. */
    public enum HarmonyAlign {
        LEFT, CENTER, RIGHT;

        double leftExtent(double width) {
            return switch (this) {
                case LEFT -> .5;
                case CENTER -> width / 2;
                case RIGHT -> Math.max(0, width - .5);
            };
        }
    }

    public enum SystemRelation { NONE, ONLY_TOP, ALSO_TOP, NATIVE_SYSTEM_OBJECT }

    public record Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                            FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                            WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster,
                            OctaveStyle octave, OctaveSpan octaveSpan, FigureStyle figureStyle, HarmonyStructure harmonyStructure,
                            SystemRelation systemRelation, int systemSource, TremoloBar tremoloBar) {
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster,
                         OctaveStyle octave, OctaveSpan octaveSpan, FigureStyle figureStyle, HarmonyStructure harmonyStructure,
                         SystemRelation systemRelation, int systemSource) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, null);
        }

        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster,
                         OctaveStyle octave, OctaveSpan octaveSpan, FigureStyle figureStyle, HarmonyStructure harmonyStructure,
                         SystemRelation systemRelation) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks, wedge,
                    harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, -1);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster,
                         OctaveStyle octave, OctaveSpan octaveSpan, FigureStyle figureStyle, HarmonyStructure harmonyStructure) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, SystemRelation.NONE);
        }

        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster,
                         OctaveStyle octave, OctaveSpan octaveSpan, FigureStyle figureStyle) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, HarmonyStructure.NONE);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster,
                         OctaveStyle octave, OctaveSpan octaveSpan) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, FigureStyle.STANDARD);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster,
                         OctaveStyle octave) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, null);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement, RasterMark raster) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, null);
        }

        Direction withOctave(OctaveStyle appearance) {
            return new Direction(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, appearance, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }

        Direction withOctaveSpan(OctaveSpan span) {
            return new Direction(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, span, figureStyle, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }
        Direction withFigureStyle(FigureStyle appearance) {
            return new Direction(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, appearance, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }
        Direction withHarmonyStructure(HarmonyStructure structure) {
            if (harmonyStructure.equals(structure)) return this;
            return new Direction(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, structure, systemRelation, systemSource, tremoloBar);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign, LabelPlacement placement) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, null);
        }

        static Direction tremoloBar(Time time, TremoloBar graph) {
            return new Direction(time, Mark.TREMOLO_BAR, new StyledText(""), false,
                    TextStyle.standard(Mark.TREMOLO_BAR), -1, null, null, null, List.of(), WedgeStyle.PLAIN,
                    HarmonyAlign.LEFT, LabelPlacement.AUTO, null, null, null, FigureStyle.STANDARD,
                    HarmonyStructure.NONE, SystemRelation.NONE, -1, graph);
        }

        Direction withTremoloBar(TremoloBar graph) {
            if (tremoloBar.equals(graph)) return this;
            return new Direction(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, graph);
        }

        static Direction raster(Time time, boolean below, RasterMark image, LabelPlacement placement) {
            return new Direction(time, Mark.IMAGE, new StyledText(""), below, TextStyle.standard(Mark.IMAGE),
                    -1, null, null, null, List.of(), WedgeStyle.PLAIN, HarmonyAlign.LEFT, placement, image);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge, HarmonyAlign harmonyAlign) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks, wedge,
                    harmonyAlign, LabelPlacement.AUTO);
        }

        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks,
                         WedgeStyle wedge) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks, wedge, HarmonyAlign.LEFT);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation, List<DegreeStack> stacks) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks, WedgeStyle.PLAIN);
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension, MetricModulation modulation) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, modulation, List.of());
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram, Extension extension) {
            this(time, mark, content, below, style, eventIndex, diagram, extension, null);
        }
        public Direction {
            if (harmonyAlign == null) harmonyAlign = HarmonyAlign.LEFT;
            if (placement == null) placement = LabelPlacement.AUTO;
            if (wedge == null) wedge = WedgeStyle.PLAIN;
            if (figureStyle == null) figureStyle = FigureStyle.STANDARD;
            if (harmonyStructure == null) harmonyStructure = HarmonyStructure.NONE;
            if (systemRelation == null) systemRelation = SystemRelation.NONE;
            if (diagram != null && !harmonyStructure.arranged()) harmonyStructure = diagram.legend().structure();
            harmonyStructure = harmonyStructure.checked(content.value());
            if (harmonyStructure.arranged() && mark != Mark.HARMONY) throw new IllegalArgumentException("Harmony structure requires a harmony mark");
            if (diagram != null) diagram = diagram.withHarmonyStructure(harmonyStructure);
            if (mark == Mark.OCTAVE && octave == null) octave = OctaveStyle.standard(below, style.argb());
            if ((mark == Mark.OCTAVE || mark == Mark.OCTAVE_END || mark == Mark.OCTAVE_CONTINUE) && octaveSpan == null)
                octaveSpan = OctaveSpan.standard(mark, content.value(), below);
            stacks = DegreeStack.checked(content.value(), stacks);
            if ((mark == Mark.TREMOLO_BAR) != (tremoloBar != null))
                throw new IllegalArgumentException("Expected graph data only for tremolo bar marks");
            if ((mark == Mark.IMAGE) != (raster != null))
                throw new IllegalArgumentException("Expected image data only for image marks");
            if ((mark == Mark.EXTENSION) != (extension != null))
                throw new IllegalArgumentException("Expected extension metadata only for extension marks");
        }
        public Direction(Time time, Mark mark, StyledText content, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram) {
            this(time, mark, content, below, style, eventIndex, diagram, null);
        }
        public Direction(Time time, Mark mark, String value, boolean below, TextStyle style, int eventIndex,
                         FretDiagram diagram) {
            this(time, mark, new StyledText(value), below, style, eventIndex, diagram);
        }
        public String value() { return content.value(); }
        Direction attached(int index) {
            return new Direction(time, mark, content, below, style, index, diagram, extension, modulation, stacks, wedge,
                    harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }
        Direction withStyle(TextStyle appearance) {
            if (style.equals(appearance)) return this;
            return new Direction(time, mark, content, below, appearance, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }
        Direction withExtension(Extension span) {
            if (java.util.Objects.equals(extension, span)) return this;
            return new Direction(time, mark, content, below, style, eventIndex, diagram, span, modulation, stacks, wedge,
                    harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }

        Direction withTextAppearance(StyledText text, TextStyle appearance) {
            return new Direction(time, mark, text, below, appearance, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }
        Direction withHarmonyAppearance(TextStyle appearance, HarmonyStructure structure, FretDiagram frame) {
            if (frame != null) frame = frame.withChordStyle(appearance);
            return new Direction(time, mark, content, below, appearance, eventIndex, frame, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, structure, systemRelation, systemSource, tremoloBar);
        }
        Direction positioned(LabelPlacement requested) {
            return new Direction(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, requested, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, systemSource, tremoloBar);
        }
        Direction withSystemRelation(SystemRelation relation) {
            if (systemRelation == relation) return this;
            return new Direction(time, mark, content, below, style, eventIndex, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, relation, systemSource, tremoloBar);
        }
        Direction systemCopy(int source) {
            return new Direction(time, mark, content, below, style, -1, diagram, extension, modulation, stacks,
                    wedge, harmonyAlign, placement, raster, octave, octaveSpan, figureStyle, harmonyStructure, systemRelation, source, tremoloBar);
        }
        public Direction(Time time, Mark mark, String value, boolean below, TextStyle style, int eventIndex) {
            this(time, mark, value, below, style, eventIndex, null);
        }
        public Direction(Time time, Mark mark, String value, boolean below, TextStyle style) {
            this(time, mark, value, below, style, -1);
        }
        public Direction(Time time, Mark mark, String value, boolean below) {
            this(time, mark, value, below, TextStyle.standard(mark));
        }
    }

    public record Clef(int bottomStep, int glyph, int line, boolean hidden, boolean repeat, double changeScale) {
        static final double DEFAULT_CHANGE_SCALE = .8;

        public Clef {
            if (changeScale <= 0 || !Double.isFinite(changeScale))
                throw new IllegalArgumentException("Invalid clef scale");
        }

        public Clef(int bottomStep, int glyph, int line, boolean hidden, boolean repeat) {
            this(bottomStep, glyph, line, hidden, repeat, DEFAULT_CHANGE_SCALE);
        }
        public Clef(int bottomStep, int glyph, int line) { this(bottomStep, glyph, line, false); }
        public Clef(int bottomStep, int glyph, int line, boolean hidden) { this(bottomStep, glyph, line, hidden, true); }
        Clef hide() { return hidden ? this : new Clef(bottomStep, glyph, line, true, repeat, changeScale); }
        Clef firstOnly() { return new Clef(bottomStep, glyph, line, hidden, false, changeScale); }
        Clef scaledChange(double scale) {
            return scale == changeScale ? this : new Clef(bottomStep, glyph, line, hidden, repeat, scale);
        }
        boolean percussion() { return glyph == 0xe069 || glyph == 0xe06a; }
        static Clef percussion(boolean alternate) {
            return new Clef(DrumMap.CENTER - 4, alternate ? 0xe06a : 0xe069, 3);
        }
        boolean tablature() { return glyph == 0xe06d || glyph == 0xf40b || compactTab(); }
        boolean compactTab() { return glyph == 0xe06e || glyph == 0xf40d; }
        static Clef of(String sign, int line, int octave) {
            if (sign.equals("none")) return of("G", 2, 0).hide();
            if (sign.equals("percussion")) return percussion(false);
            int reference = switch (sign) {
                case "G" -> 32;
                case "F" -> 24;
                case "C" -> 28;
                case "TAB", "TAB2", "TAB4", "TAB4_SERIF" -> 0;
                default -> throw new IllegalArgumentException("Unsupported clef " + sign);
            };
            int glyph = switch (sign) {
                case "G" -> octaveGlyph(0xe050, octave);
                case "F" -> octaveGlyph(0xe062, octave);
                case "TAB" -> 0xe06d;
                case "TAB4" -> 0xe06e;
                case "TAB2" -> 0xf40b;
                case "TAB4_SERIF" -> 0xf40d;
                default -> octave == -1 ? 0xe05d : 0xe05c;
            };
            return new Clef(reference - 2 * (line - 1) + 7 * octave, glyph, line);
        }

        // Both G and F use the same SMuFL order after the unmarked clef.
        private static int octaveGlyph(int base, int octave) {
            return base + switch (octave) {
                case -2 -> 1;
                case -1 -> 2;
                case 1 -> 3;
                case 2 -> 4;
                default -> 0;
            };
        }
    }

    public enum MeterSymbol { NUMERIC, COMMON, CUT, SINGLE_NUMBER, NOTE, DOTTED_NOTE, CUT_TWO, CUT_THREE }
    public enum MeterSeparator { NONE, HORIZONTAL, DIAGONAL, VERTICAL, ADJACENT }

    public record Meter(int beats, int unit, MeterSymbol symbol, List<Integer> groups, List<MeterPart> parts,
                        MeterSeparator separator, MeterLabel label, boolean hidden, AlternateMeter alternate,
                        MeterStyle style) {
        public Meter(int beats, int unit, MeterSymbol symbol, List<Integer> groups, List<MeterPart> parts,
                     MeterSeparator separator, MeterLabel label, boolean hidden, AlternateMeter alternate) {
            this(beats, unit, symbol, groups, parts, separator, label, hidden, alternate, MeterStyle.DEFAULT);
        }
        public Meter(int beats, int unit, MeterSymbol symbol, List<Integer> groups, List<MeterPart> parts,
                     MeterSeparator separator, MeterLabel label) {
            this(beats, unit, symbol, groups, parts, separator, label, false, null);
        }
        public Meter(int beats, int unit, MeterSymbol symbol, List<Integer> groups, List<MeterPart> parts,
                     MeterSeparator separator) {
            this(beats, unit, symbol, groups, parts, separator, null);
        }
        public Meter(int beats, int unit, MeterSymbol symbol, List<Integer> groups, List<MeterPart> parts) {
            this(beats, unit, symbol, groups, parts, MeterSeparator.NONE);
        }
        public Meter(int beats, int unit, MeterSymbol symbol, List<Integer> groups) {
            this(beats, unit, symbol, groups, List.of());
        }
        public Meter(int beats, int unit) {
            this(beats, unit, MeterSymbol.NUMERIC, List.of());
        }

        public Meter {
            if (beats < 1 || unit < 1) throw new IllegalArgumentException("Invalid meter");
            java.util.Objects.requireNonNull(separator);
            java.util.Objects.requireNonNull(style);
            if (label != null && (!parts.isEmpty() || separator != MeterSeparator.NONE
                    || symbol != (label.lower().isEmpty() ? MeterSymbol.SINGLE_NUMBER : MeterSymbol.NUMERIC)))
                throw new IllegalArgumentException("Incompatible meter label");
            if (symbol == null || symbol == MeterSymbol.COMMON && (beats != 4 || unit != 4)
                    || symbol == MeterSymbol.CUT && (beats != 2 || unit != 2))
                throw new IllegalArgumentException("Meter symbol disagrees with its fraction");
            if (symbol == MeterSymbol.NOTE && !noteUnit(unit)
                    || symbol == MeterSymbol.DOTTED_NOTE && (beats % 3 != 0 || unit % 2 != 0 || !noteUnit(unit / 2)))
                throw new IllegalArgumentException("Invalid note-based meter");
            groups = List.copyOf(groups);
            if (symbol == MeterSymbol.DOTTED_NOTE && groups.stream().anyMatch(n -> n % 3 != 0))
                throw new IllegalArgumentException("Invalid dotted beat grouping");
            parts = List.copyOf(parts);
            if (!parts.isEmpty()) {
                if (symbol != MeterSymbol.NUMERIC || parts.size() < 2)
                    throw new IllegalArgumentException("Invalid composite meter");
                var combined = new java.util.ArrayList<Integer>();
                for (MeterPart part : parts) {
                    if (unit % part.unit() != 0) throw new IllegalArgumentException("Incompatible meter denominator");
                    combined.addAll(part.pulses(unit));
                }
                if (!groups.equals(combined)) throw new IllegalArgumentException("Composite meter groups disagree");
            }
            if (!groups.isEmpty() && (symbol == MeterSymbol.COMMON || symbol == MeterSymbol.CUT
                    || symbol == MeterSymbol.CUT_TWO || symbol == MeterSymbol.CUT_THREE
                    || groups.stream().anyMatch(n -> n < 1)
                    || groups.stream().mapToLong(Integer::longValue).sum() != beats))
                throw new IllegalArgumentException("Invalid beat grouping");
        }
        static boolean noteUnit(int unit) {
            return unit > 0 && unit <= 1024 && Integer.bitCount(unit) == 1;
        }
        Time duration() { return new Time(4L * beats, unit); }
    }

    /** A printed numerator and denominator within a composite signature. */
    public record MeterPart(List<Integer> groups, int unit) {
        public MeterPart {
            groups = List.copyOf(groups);
            if (unit < 1 || groups.isEmpty() || groups.stream().anyMatch(n -> n < 1))
                throw new IllegalArgumentException("Invalid meter component");
        }

        List<Integer> pulses(int denominator) {
            int scale = denominator / unit;
            if (groups.size() > 1) return groups.stream().map(n -> Math.multiplyExact(n, scale)).collect(JavaCompat.immutableList());
            int beats = groups.get(0);
            int pulse = unit >= 8 && beats % 3 == 0 ? 3 : 1;
            return java.util.Collections.nCopies(beats / pulse, Math.multiplyExact(pulse, scale));
        }
    }

    public record Signature(Clef clef, KeySignature key, Meter meter, List<AdditionalClef> additional, Ambitus ambitus) {
        public Signature {
            additional = List.copyOf(additional);
        }
        public Signature(Clef clef, KeySignature key, Meter meter, List<AdditionalClef> additional) {
            this(clef, key, meter, additional, null);
        }
        public Signature(Clef clef, KeySignature key, Meter meter) {
            this(clef, key, meter, List.of());
        }
        public Signature(Clef clef, int fifths, Meter meter) {
            this(clef, new KeySignature(fifths), meter);
        }

        public int fifths() { return key.fifths(); }
    }

    public enum TupletBracket { AUTO, SHOW, HIDE }
    public record TupletStyle(TupletBracket bracket, int side, String label, TupletAppearance appearance) {
        public TupletStyle(TupletBracket bracket, int side, String label) {
            this(bracket, side, label, TupletAppearance.DEFAULT);
        }
    }
    /** Staff and voice identities for a tuplet shared by multiple printed staves. */
    public record TupletRoute(int origin, java.util.Map<Integer, String> voices) {
        public TupletRoute { voices = java.util.Map.copyOf(voices); }
    }

    /** A local fragment of a logical tuplet. Positive group IDs are scoped to its originating staff. */
    public record Tuplet(Time start, Time end, String voice, int actual, int normal,
                         TupletStyle style, int group, boolean continued, boolean continues, TupletRoute route) {
        public Tuplet(Time start, Time end, String voice, int actual, int normal, TupletStyle style,
                      int group, boolean continued, boolean continues) {
            this(start, end, voice, actual, normal, style, group, continued, continues, null);
        }
        Tuplet routed(TupletRoute route) {
            return new Tuplet(start, end, voice, actual, normal, style, group, continued, continues, route);
        }
        public Tuplet(Time start, Time end, String voice, int actual, int normal, boolean bracket) {
            this(start, end, voice, actual, normal, new TupletStyle(
                    bracket ? TupletBracket.SHOW : TupletBracket.AUTO, 0, Integer.toString(actual)), 0, false, false);
        }
        public boolean bracket() { return style.bracket == TupletBracket.SHOW; }
        boolean contains(Event event) {
            return voice.equals(event.voice()) && start.compareTo(event.onset()) <= 0
                    && event.onset().compareTo(end) < 0 && !event.grace();
        }
    }

    /** In increasing priority when different staves specify the same boundary. */
    public enum Break {
        AUTO, KEEP, SYSTEM, PAGE;

        public boolean forced() { return this == SYSTEM || this == PAGE; }

        Break combine(Break other) { return compareTo(other) >= 0 ? this : other; }
    }

    /** Which changes may be announced on the preceding system. */
    public record Courtesy(boolean clef, boolean key, boolean meter, boolean clefAfterBarline) {
        public Courtesy(boolean clef, boolean key, boolean meter) { this(clef, key, meter, false); }
        static final Courtesy ALL = new Courtesy(true, true, true);
    }

    /** Position within a printed measure repeat, counted from zero. */
    public record MeasureRepeat(int length, int offset) {
        public MeasureRepeat {
            if ((length != 1 && length != 2 && length != 4) || offset < 0 || offset >= length)
                throw new IllegalArgumentException("Invalid measure repeat");
        }
    }

    public record Bar(NavigableMap<Time, Signature> signatures, Break before,
                      int tabLines, List<Event> events, List<Direction> directions, List<Tuplet> tuplets, int lines,
                      double stretch, Courtesy courtesy, MeasureRepeat repeat, TabStyle tabStyle, double pitchedSpacing,
                      NavigableMap<Time, StaffLineProfile> lineProfiles) {
        public Bar(NavigableMap<Time, Signature> signatures, Break before, int tabLines,
                   List<Event> events, List<Direction> directions, List<Tuplet> tuplets, int lines,
                   double stretch, Courtesy courtesy, MeasureRepeat repeat, TabStyle tabStyle, double pitchedSpacing) {
            this(signatures, before, tabLines, events, directions, tuplets, lines, stretch, courtesy, repeat, tabStyle,
                    pitchedSpacing, Collections.emptyNavigableMap());
        }
        public Bar(NavigableMap<Time, Signature> signatures, Break before, int tabLines,
                   List<Event> events, List<Direction> directions, List<Tuplet> tuplets, int lines,
                   double stretch, Courtesy courtesy, MeasureRepeat repeat, TabStyle tabStyle) {
            this(signatures, before, tabLines, events, directions, tuplets, lines, stretch, courtesy, repeat, tabStyle, 1);
        }
        public Bar(NavigableMap<Time, Signature> signatures, Break before, int tabLines,
                   List<Event> events, List<Direction> directions, List<Tuplet> tuplets, int lines,
                   double stretch, Courtesy courtesy, MeasureRepeat repeat) {
            this(signatures, before, tabLines, events, directions, tuplets, lines, stretch, courtesy, repeat, TabStyle.STANDARD);
        }
        public Bar(NavigableMap<Time, Signature> signatures, Break before, int tabLines,
                   List<Event> events, List<Direction> directions, List<Tuplet> tuplets, int lines,
                   double stretch, Courtesy courtesy) {
            this(signatures, before, tabLines, events, directions, tuplets, lines, stretch, courtesy, null);
        }
        public Bar(NavigableMap<Time, Signature> signatures, Break before, int tabLines,
                   List<Event> events, List<Direction> directions, List<Tuplet> tuplets, int lines, double stretch) {
            this(signatures, before, tabLines, events, directions, tuplets, lines, stretch, Courtesy.ALL);
        }
        public Bar(NavigableMap<Time, Signature> signatures, Break before, int tabLines,
                   List<Event> events, List<Direction> directions, List<Tuplet> tuplets, int lines) {
            this(signatures, before, tabLines, events, directions, tuplets, lines, 1);
        }
        public Bar(NavigableMap<Time, Signature> signatures, Break before, int tabLines,
                   List<Event> events, List<Direction> directions, List<Tuplet> tuplets) {
            this(signatures, before, tabLines, events, directions, tuplets, tabLines > 0 ? tabLines : 5);
        }
        public Bar {
            java.util.Objects.requireNonNull(tabStyle);
            if (!(pitchedSpacing > 0 && Double.isFinite(pitchedSpacing))) throw new IllegalArgumentException("Invalid pitched staff spacing");
            if (!Double.isFinite(stretch) || stretch <= 0) throw new IllegalArgumentException("Invalid measure stretch");
            if (lines < 1 || lines > 12) throw new IllegalArgumentException("Invalid staff line count");
            if (tabLines != 0 && (tabLines < 2 || tabLines > 12))
                throw new IllegalArgumentException("Invalid tablature string count");
            if (!signatures.containsKey(Time.ZERO)) throw new IllegalArgumentException("No initial signature");
            signatures = Collections.unmodifiableNavigableMap(new TreeMap<>(signatures));
            if (lineProfiles.isEmpty()) lineProfiles = Collections.emptyNavigableMap();
            else {
                if (!lineProfiles.firstKey().equals(Time.ZERO)) throw new IllegalArgumentException("No opening staff profile");
                var normalized = new TreeMap<Time, StaffLineProfile>();
                lineProfiles.forEach((time, profile) -> normalized.put(time, profile.resolved(tabLines > 0)));
                if (normalized.get(Time.ZERO).lines() != lines) throw new IllegalArgumentException("Inconsistent opening staff profile");
                lineProfiles = Collections.unmodifiableNavigableMap(normalized);
            }
            directions = List.copyOf(directions);
            tuplets = List.copyOf(tuplets);
            events = tabLines > 0 ? List.copyOf(events) : Accidentals.resolve(events, signatures);
        }
        Bar withDirections(List<Direction> marks) {
            return new Bar(signatures, before, tabLines, events, marks, tuplets, lines, stretch, courtesy, repeat, tabStyle, pitchedSpacing, lineProfiles);
        }
        public Signature at(Time time) { return signatures.floorEntry(time).getValue(); }
        public Signature opening() { return signatures.firstEntry().getValue(); }
        public Signature closing() { return signatures.lastEntry().getValue(); }
        double ruleInset() { return lines != 5 && !tab() && opening().clef().percussion() ? (5 - lines) * .5 * pitchedSpacing : 0; }
        double firstLowerLedger() { return ruleInset() + lines * ruleSpacing(); }
        public boolean tab() { return tabLines > 0; }
        double ruleSpacing() { return tab() ? tabStyle.distance() : pitchedSpacing; }
        int pitchedHeight() { return opening().clef().percussion() ? 4 : lines - 1; }
        public double height() { return tab() ? (tabLines - 1) * ruleSpacing() : pitchedHeight() * pitchedSpacing; }
        boolean centeredRest(Event note) {
            return note.step() == null && note.headValue() == 1 && note.onset().equals(Time.ZERO)
                    && note.duration().equals(opening().meter().duration());
        }
        Time printTime(Event note) { return centeredRest(note) ? note.duration().scaled(1, 2) : note.onset(); }
        boolean hasLineProfiles() { return !lineProfiles.isEmpty(); }
        boolean hasLineChanges() { return lineProfiles.size() > 1; }
        int linesAt(Time time) { return lineProfiles.isEmpty() ? lines : lineProfiles.floorEntry(time).getValue().lines(); }
        int tabLinesAt(Time time) { return lineProfiles.isEmpty() ? tabLines : linesAt(time); }
        StaffRules lineRulesAt(Time time, StaffRules fallback) {
            return lineProfiles.isEmpty() ? fallback : lineProfiles.floorEntry(time).getValue().rules();
        }
        private boolean percussionAt(Time time) { return lineProfiles.isEmpty() ? opening().clef().percussion() : at(time).clef().percussion(); }
        double ruleInsetAt(Time time) {
            int count = linesAt(time);
            return count != 5 && !tab() && percussionAt(time) ? (5 - count) * .5 * pitchedSpacing : 0;
        }
        double firstLowerLedgerAt(Time time) { return ruleInsetAt(time) + linesAt(time) * ruleSpacing(); }
        int pitchedHeightAt(Time time) { return percussionAt(time) ? 4 : linesAt(time) - 1; }
        double heightAt(Time time) { return tab() ? (tabLinesAt(time) - 1) * ruleSpacing() : pitchedHeightAt(time) * pitchedSpacing; }
        Time priorTime(Time end) {
            if (lineProfiles.isEmpty()) return Time.ZERO;
            Time profile = lineProfiles.lowerKey(end), signature = signatures.lowerKey(end);
            if (profile == null) return signature == null ? Time.ZERO : signature;
            return signature == null || profile.compareTo(signature) >= 0 ? profile : signature;
        }
        double maxHeight(Time end) {
            double height = height();
            if (lineProfiles.isEmpty()) return height;
            for (Time time : lineProfiles.headMap(end, false).keySet()) height = Math.max(height, heightAt(time));
            for (Time time : signatures.headMap(end, false).keySet()) height = Math.max(height, heightAt(time));
            return height;
        }
    }

    public enum CurveKind {
        SLUR, TIE, LET_RING, SLIDE, GLISSANDO, HAMMER_ON, PULL_OFF, BEND;
        boolean legato() { return this == HAMMER_ON || this == PULL_OFF; }
        boolean connectsHeads() { return this == SLIDE || this == GLISSANDO; }
    }
    public enum SlideLine { SOLID, WAVY, DASHED, DOTTED }
    public record SlideStyle(SlideLine line, String label, Shape shape, StrokePattern stroke, double width, TextStyle captionStyle, SlidePlacement placement, int chordGlyph) {
        public SlideStyle {
            if (!(width > 0 && Double.isFinite(width))) throw new IllegalArgumentException("Invalid slide width");
            java.util.Objects.requireNonNull(placement);
        }
        public SlideStyle(SlideLine line, String label, Shape shape, StrokePattern stroke, double width, TextStyle captionStyle, SlidePlacement placement) {
            this(line, label, shape, stroke, width, captionStyle, placement, 0);
        }
        public SlideStyle(SlideLine line, String label, Shape shape, StrokePattern stroke, double width, TextStyle captionStyle) {
            this(line, label, shape, stroke, width, captionStyle, SlidePlacement.NONE);
        }
        public SlideStyle(SlideLine line, String label, Shape shape, StrokePattern stroke, double width) {
            this(line, label, shape, stroke, width, null);
        }
        public SlideStyle(SlideLine line, String label, Shape shape, StrokePattern stroke) {
            this(line, label, shape, stroke, curved(shape) ? .16 : line == SlideLine.DOTTED ? .2 : .15);
        }
        SlideStyle continuation() {
            return label.isEmpty() ? this : new SlideStyle(line, "", shape, stroke, width, captionStyle, placement, chordGlyph);
        }
        SlideStyle withCaption(TextStyle style) { return new SlideStyle(line, label, shape, stroke, width, style, placement, chordGlyph); }
        SlideStyle positioned(SlidePlacement positions) { return new SlideStyle(line, label, shape, stroke, width, captionStyle, positions, chordGlyph); }
        SlideStyle withChordGlyph(int code) { return new SlideStyle(line, label, shape, stroke, width, captionStyle, placement, code); }
        public enum Shape { GLISSANDO, STRAIGHT, APPROACH, RELEASE }
        static final StrokePattern CURVED = new StrokePattern(.43, .27, StrokePattern.Cap.ROUND);
        static final StrokePattern DOTS = new StrokePattern(0, .51, StrokePattern.Cap.ROUND);
        public SlideStyle(SlideLine line, String label, Shape shape) {
            this(line, label, shape, switch (line) {
                case DASHED -> curved(shape) ? CURVED : StrokePattern.TEXT;
                case DOTTED -> curved(shape) ? StrokePattern.DOTTED : DOTS;
                default -> StrokePattern.SOLID;
            });
        }
        static boolean curved(Shape shape) { return shape == Shape.APPROACH || shape == Shape.RELEASE; }
        public SlideStyle(SlideLine line, String label) { this(line, label, Shape.GLISSANDO); }
        static final SlideStyle PLAIN = new SlideStyle(SlideLine.SOLID, "");
        boolean wavy() { return line == SlideLine.WAVY; }
    }
    public record Endpoint(CurveKind kind, boolean start, int number, int direction, SlideStyle slide,
                           String technique, GuitarBend bend, StrokePattern stroke, int slurScope, SlurPlacement slurPlacement,
                           CurveAppearance appearance) {
        public Endpoint(CurveKind kind, boolean start, int number, int direction, SlideStyle slide,
                        String technique, GuitarBend bend, StrokePattern stroke, int slurScope, SlurPlacement slurPlacement) {
            this(kind, start, number, direction, slide, technique, bend, stroke, slurScope, slurPlacement,
                    CurveAppearance.DEFAULT);
        }
        public Endpoint(CurveKind kind, boolean start, int number, int direction, SlideStyle slide,
                        String technique, GuitarBend bend, StrokePattern stroke, int slurScope) {
            this(kind, start, number, direction, slide, technique, bend, stroke, slurScope, SlurPlacement.NONE);
        }
        public Endpoint(CurveKind kind, boolean start, int number, int direction, SlideStyle slide,
                        String technique, GuitarBend bend, StrokePattern stroke) {
            this(kind, start, number, direction, slide, technique, bend, stroke, 0);
        }
        public Endpoint(CurveKind kind, boolean start, int number, int direction, SlideStyle slide,
                        String technique, GuitarBend bend) {
            this(kind, start, number, direction, slide, technique, bend, StrokePattern.SOLID);
        }
        public Endpoint {
            java.util.Objects.requireNonNull(stroke);
            java.util.Objects.requireNonNull(slurPlacement);
            java.util.Objects.requireNonNull(appearance);
            if ((kind == CurveKind.BEND) != (bend != null))
                throw new IllegalArgumentException("Expected bend data only for bend endpoints");
        }
        public Endpoint(CurveKind kind, boolean start, int number, int direction, SlideStyle slide, String technique) {
            this(kind, start, number, direction, slide, technique, null);
        }
        public Endpoint(CurveKind kind, boolean start, int number, int direction, SlideStyle slide) {
            this(kind, start, number, direction, slide, "");
        }
        public Endpoint(CurveKind kind, boolean start, int number, int direction) {
            this(kind, start, number, direction, SlideStyle.PLAIN);
        }
    }
    public enum BeamMode { AUTO, START, JOIN, SINGLE, BREAK_SECONDARY, BREAK_TERTIARY }
    /** String 1 is the top printed line. */
    public record Fret(int string, int number) {
        public Fret {
            if (string < 1 || number < 0) throw new IllegalArgumentException("Invalid fret");
        }
    }
    public enum RollStyle { NORMAL, UP, DOWN, BRACKET, STRAIGHT_UP, STRAIGHT_DOWN }
    /** MusicXML links numbered notes within a part. Native rolls specify a staff span. */
    public record Roll(int part, int number, int staffSpan, RollStyle style, double extendTop, double extendBottom,
                       int argb, LabelPlacement position) {
        public Roll(int part, int number, int staffSpan, RollStyle style, double extendTop, double extendBottom) {
            this(part, number, staffSpan, style, extendTop, extendBottom, NoteColors.BLACK, LabelPlacement.AUTO);
        }
        public Roll {
            if (!Double.isFinite(extendTop) || !Double.isFinite(extendBottom) || position == null)
                throw new IllegalArgumentException("Invalid arpeggio extension");
        }
        public Roll(int part, int number, int staffSpan, RollStyle style) {
            this(part, number, staffSpan, style, 0, 0);
        }
        public Roll(int part, int number, int staffSpan) {
            this(part, number, staffSpan, RollStyle.NORMAL);
        }
    }

    /** Identity of the first attack of a beam crossing staves within a measure. */
    public record BeamLink(int staff, int index) {}

    /** Manual engraving displacements in staff spaces, positive right and down. */
    public record Offset(double x, double y) {
        static final Offset ZERO = new Offset(0, 0);
        public Offset {
            if (!Double.isFinite(x) || !Double.isFinite(y)) throw new IllegalArgumentException("Invalid offset");
        }
    }

    public enum HeadSide { AUTO, LEFT, RIGHT }
    public enum DotSide {
        AUTO, ABOVE, BELOW;

        int step(int stem) { return this == AUTO ? -stem : this == ABOVE ? -1 : 1; }

        double row(double y) {
            return y % 1 != 0 ? y : y + (this == BELOW ? .5 : -.5);
        }

        double row(double y, double spacing) {
            if (spacing == 1) return row(y);
            double steps = y / spacing;
            return Math.abs(steps - Math.rint(steps)) > 1e-8 ? y : y + (this == BELOW ? .5 : -.5) * spacing;
        }
    }

    /** Explicit sides are independent of stem direction. Positive extension lengthens a free stem. */
    /** Explicit dot or ledger visibility can override the note's print-object value. */
    public enum NotePrint {
        AUTO, YES, NO;

        static NotePrint of(String attribute) {
            return switch (attribute) {
                case "yes" -> YES;
                case "no" -> NO;
                default -> AUTO;
            };
        }

        boolean show(boolean visible) { return this == YES || this == AUTO && visible; }
    }

    public record Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                            HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                            boolean stemless, Integer fixedLine, NotePrint printDot, NotePrint printLedger, Double stemTip,
                            boolean doubleStem, double stemWidth, DotStyle dotStyle, AccidentalSpacing accidentalSpacing, boolean hiddenSpacing) {
        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                        HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                        boolean stemless, Integer fixedLine, NotePrint printDot, NotePrint printLedger, Double stemTip,
                        boolean doubleStem, double stemWidth, DotStyle dotStyle, AccidentalSpacing accidentalSpacing) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, dotStyle, accidentalSpacing, true);
        }
        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                        HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                        boolean stemless, Integer fixedLine, NotePrint printDot, NotePrint printLedger, Double stemTip,
                        boolean doubleStem, double stemWidth, DotStyle dotStyle) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, dotStyle, AccidentalSpacing.STANDARD);
        }
        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                        HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                        boolean stemless, Integer fixedLine, NotePrint printDot, NotePrint printLedger, Double stemTip,
                        boolean doubleStem, double stemWidth) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, DotStyle.STANDARD);
        }
        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                        HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                        boolean stemless, Integer fixedLine, NotePrint printDot, NotePrint printLedger, Double stemTip,
                        boolean doubleStem) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, StemWidths.STANDARD);
        }
        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                        HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                        boolean stemless, Integer fixedLine, NotePrint printDot, NotePrint printLedger, Double stemTip) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, false);
        }
        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                         HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                         boolean stemless, Integer fixedLine, NotePrint printDot, NotePrint printLedger) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, null);
        }
        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                         HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep,
                         boolean stemless, Integer fixedLine) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep, stemless, fixedLine,
                    NotePrint.AUTO, NotePrint.AUTO);
        }

        Placement withPrint(NotePrint dot, NotePrint ledger) {
            if (dot == printDot && ledger == printLedger) return this;
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, dot, ledger, stemTip, doubleStem, stemWidth, dotStyle, accidentalSpacing, hiddenSpacing);
        }

        Placement withHiddenSpacing(boolean reserve) {
            return reserve == hiddenSpacing ? this : new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension,
                    restStep, stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, dotStyle, accidentalSpacing, reserve);
        }

        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                         HeadSide headSide, DotSide dotSide, double stemExtension, Integer restStep) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep, false, null);
        }

        /** Fixed line in half spaces from the upper rule, independent of sounding pitch. */
        Placement withRhythm(boolean hideStem, Integer line) {
            if (hideStem == stemless && java.util.Objects.equals(line, fixedLine)) return this;
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    hideStem, line, printDot, printLedger, stemTip, doubleStem, stemWidth, dotStyle, accidentalSpacing, hiddenSpacing);
        }

        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots,
                         HeadSide headSide, DotSide dotSide, double stemExtension) {
            this(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, null);
        }

        public Placement(Offset chord, Offset head, Offset stem, Offset roll, List<Offset> dots) {
            this(chord, head, stem, roll, dots, HeadSide.AUTO, DotSide.AUTO, 0);
        }

        public Placement(Offset chord, Offset head, Offset stem, Offset roll) {
            this(chord, head, stem, roll, List.of());
        }

        public Placement {
            dots = List.copyOf(dots);
            if (headSide == null || dotSide == null || printDot == null || printLedger == null
                    || !Double.isFinite(stemExtension) || stemTip != null && !Double.isFinite(stemTip)
                    || !StemWidths.valid(stemWidth) || dotStyle == null || accidentalSpacing == null)
                throw new IllegalArgumentException("Invalid engraving override");
        }

        Placement note(Offset head, List<Offset> dots, HeadSide headSide, DotSide dotSide) {
            if (head == Offset.ZERO && dots.isEmpty() && headSide == HeadSide.AUTO && dotSide == DotSide.AUTO)
                return this;
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, dotStyle, accidentalSpacing, hiddenSpacing);
        }

        Placement withRestStep(int step) {
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, step,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, dotStyle, accidentalSpacing, hiddenSpacing);
        }

        Placement withStemTip(Double y) {
            return y == null ? this : new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension,
                    restStep, stemless, fixedLine, printDot, printLedger, y, doubleStem, stemWidth, dotStyle, accidentalSpacing, hiddenSpacing);
        }

        Placement withDoubleStem(boolean doubled) {
            if (doubleStem == doubled) return this;
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubled, stemWidth, dotStyle, accidentalSpacing, hiddenSpacing);
        }

        Placement withStemWidth(double width) {
            if (width == stemWidth) return this;
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, width, dotStyle, accidentalSpacing, hiddenSpacing);
        }

        Placement withDotStyle(DotStyle style) {
            if (style.equals(dotStyle)) return this;
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, style, accidentalSpacing, hiddenSpacing);
        }

        Placement withAccidentalSpacing(AccidentalSpacing style) {
            if (style.equals(accidentalSpacing)) return this;
            return new Placement(chord, head, stem, roll, dots, headSide, dotSide, stemExtension, restStep,
                    stemless, fixedLine, printDot, printLedger, stemTip, doubleStem, stemWidth, dotStyle, style, hiddenSpacing);
        }

        Offset dot(int index) { return index < dots.size() ? dots.get(index) : Offset.ZERO; }

        static final Placement DEFAULT = new Placement(Offset.ZERO, Offset.ZERO, Offset.ZERO, Offset.ZERO);

        double headX() { return chord.x + head.x; }
        double headY() { return chord.y + head.y; }
    }

    public record Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                        Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                        Tremolo tremolo, Bend bend, NoteSize size, HeadParentheses parentheses, BeamShape beamShape,
                        NoteColors colors, HeadType headType, HeadType writtenType, HeadLabel headLabel, boolean afterGrace) {
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend, NoteSize size, HeadParentheses parentheses, BeamShape beamShape,
                     NoteColors colors, HeadType headType, HeadType writtenType, HeadLabel headLabel) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend,
                    size, parentheses, beamShape, colors, headType, writtenType, headLabel, false);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend, NoteSize size, HeadParentheses parentheses, BeamShape beamShape,
                     NoteColors colors, HeadType headType, HeadType writtenType) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend,
                    size, parentheses, beamShape, colors, headType, writtenType, null);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend, NoteSize size, HeadParentheses parentheses, BeamShape beamShape,
                     NoteColors colors, HeadType headType) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend,
                    size, parentheses, beamShape, colors, headType, headType.wholeNotes() > 1 ? headType : HeadType.AUTO);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend, NoteSize size, HeadParentheses parentheses, BeamShape beamShape,
                     NoteColors colors) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend,
                    size, parentheses, beamShape, colors, HeadType.AUTO);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend, NoteSize size, HeadParentheses parentheses, BeamShape beamShape) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend,
                    size, parentheses, beamShape, NoteColors.DEFAULT);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend, NoteSize size, HeadParentheses parentheses) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend,
                    size, parentheses, BeamShape.AUTO);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend, NoteSize size) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend,
                    size, HeadParentheses.NONE);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement,
                     Tremolo tremolo, Bend bend) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, bend, NoteSize.NORMAL);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement, Tremolo tremolo) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, tremolo, null);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched, Placement placement) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, placement, null);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge, Notehead head, boolean unpitched) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, head, unpitched, Placement.DEFAULT);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics,
                     Roll roll, BeamLink bridge) {
            this(mode, slash, endpoints, fret, lyrics, roll, bridge, Notehead.NORMAL, false);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics, Roll roll) {
            this(mode, slash, endpoints, fret, lyrics, roll, null);
        }
        public Style(BeamMode mode, boolean slash, List<Endpoint> endpoints, Fret fret, List<Lyric> lyrics) {
            this(mode, slash, endpoints, fret, lyrics, null);
        }
        static final Style DEFAULT = new Style(BeamMode.AUTO, false, List.of(), null, List.of());
        public Style {
            java.util.Objects.requireNonNull(size);
            java.util.Objects.requireNonNull(parentheses);
            java.util.Objects.requireNonNull(beamShape);
            java.util.Objects.requireNonNull(colors);
            java.util.Objects.requireNonNull(headType);
            java.util.Objects.requireNonNull(writtenType);
            if (writtenType != HeadType.AUTO && writtenType.wholeNotes() == 1)
                throw new IllegalArgumentException("Ordinary duration belongs in Event.value");
            // A chain note may encode the outgoing tie before the incoming one.
            // Close existing spans before opening any new spans with the same key.
            endpoints = endpoints.size() < 2 ? List.copyOf(endpoints)
                    : endpoints.stream().sorted(java.util.Comparator.comparing(Endpoint::start)).collect(JavaCompat.immutableList());
            lyrics = List.copyOf(lyrics);
        }
    }

    /** Step is diatonic from C0, or the display position for unpitched notes. A null step denotes a rest. */
    public record Event(Time onset, Time duration, String voice, Integer step, double writtenAlteration,
                        Accidental sign, int value, int dots, int stem, boolean grace,
                        int graceIndex, boolean visible, List<String> beams, List<String> marks, Style style) {
        public Event(Time onset, Time duration, String voice, Integer step, int alter,
                     Accidental sign, int value, int dots, int stem, boolean grace,
                     int graceIndex, boolean visible, List<String> beams, List<String> marks, Style style) {
            this(onset, duration, voice, step, (double) alter, sign, value, dots, stem,
                    grace, graceIndex, visible, beams, marks, style);
        }

        public Event(Time onset, Time duration, String voice, Integer step, int alter,
                     String accidental, int value, int dots, int stem, boolean grace,
                     int graceIndex, boolean visible, List<String> beams, List<String> marks, Style style) {
            this(onset, duration, voice, step, alter, Accidental.explicit(accidental), value, dots, stem,
                    grace, graceIndex, visible, beams, marks, style);
        }

        /** Effective alteration in semitones, including a native microtonal sign. */
        public double alteration() { return writtenAlteration + sign.centOffset() / 100; }

        /** Integral spelling for existing callers. Use alteration() for quarter tones. */
        public int alter() {
            if (writtenAlteration != (int) writtenAlteration) throw new ArithmeticException("Fractional alteration " + writtenAlteration);
            return (int) writtenAlteration;
        }

        int headValue() { return style.headType.value(value); }
        boolean stemmedValue() { return value > 1 || style.headType.longStem(); }
        int restGlyph() {
            return switch (style.headType) {
                case MAXIMA -> 0xe4e0;
                case LONGA -> 0xe4e1;
                case BREVE -> 0xe4e2;
                default -> 0xe4e3 + Integer.numberOfTrailingZeros(value);
            };
        }
        int printedDots() { return dots > 0 && style.placement.printDot.show(visible) ? dots : 0; }
        boolean printedLedger() { return step != null && style.placement.printLedger.show(visible); }
        boolean reservesSpacing() {
            return visible || style.placement.hiddenSpacing() || printedDots() > 0 || printedLedger() || !style.lyrics().isEmpty();
        }

        public String accidental() { return sign.display() == Accidental.Display.HIDDEN ? "" : sign.name(); }

        private double scale() { return grace ? NoteSize.GRACE_SCALE : 1; }
        double chordScale() { return scale() * style.size.chord(); }
        double headScale() { return scale() * style.size.head(); }
        double headWidthFactor() { return style.headLabel == null ? 1 : style.headLabel.widthFactor(); }
        double printedHeadRadius() { return style.head.printedRadius(headValue()) * headWidthFactor(); }
        double inkHeadRadius() { return style.head.inkRadius(headValue()) * headWidthFactor(); }

        Event asSlash(boolean withStem, int line, boolean inner) {
            var placed = style.placement.withRhythm(!withStem, line);
            var visual = new Style(style.mode, style.slash, style.endpoints, style.fret, style.lyrics, null,
                    null, Notehead.SLASH, style.unpitched, placed, style.tremolo, style.bend, style.size, style.parentheses,
                    style.beamShape, style.colors, style.headType, style.writtenType, null, style.afterGrace);
            return new Event(onset, duration, voice, step, writtenAlteration, sign, value, dots, -1, grace,
                    graceIndex, visible && !inner, beams, marks, visual);
        }

        Event withFixedLine(int line) {
            Placement placed = style.placement.withRhythm(style.placement.stemless(), line);
            if (placed == style.placement) return this;
            var visual = new Style(style.mode, style.slash, style.endpoints, style.fret, style.lyrics, style.roll,
                    style.bridge, style.head, style.unpitched, placed, style.tremolo, style.bend, style.size, style.parentheses,
                    style.beamShape, style.colors, style.headType, style.writtenType, style.headLabel, style.afterGrace);
            return new Event(onset, duration, voice, step, writtenAlteration, sign, value, dots, stem, grace, graceIndex,
                    visible, beams, marks, visual);
        }

        Event linked(BeamLink bridge, int side) {
            return withStrokes(bridge, side, style.tremolo);
        }

        Event withTremolo(Tremolo tremolo) {
            return withStrokes(style.bridge, stem, tremolo);
        }

        private Event withStrokes(BeamLink bridge, int side, Tremolo tremolo) {
            Style linked = new Style(style.mode, style.slash, style.endpoints, style.fret, style.lyrics, style.roll,
                    bridge, style.head, style.unpitched, style.placement, tremolo, style.bend, style.size, style.parentheses,
                    style.beamShape, style.colors, style.headType, style.writtenType, style.headLabel, style.afterGrace);
            return new Event(onset, duration, voice, step, writtenAlteration, sign, value, dots, side, grace,
                    graceIndex, visible, beams, marks, linked);
        }

        Event spelled(int writtenStep, String name) {
            Accidental written = name.equals(accidental()) ? sign : name.isEmpty()
                    ? Accidental.NONE : new Accidental(name, Accidental.Display.AUTO);
            return new Event(onset, duration, voice, writtenStep, writtenAlteration, written, value, dots, stem,
                    grace, graceIndex, visible, beams, marks, style);
        }

        public Event {
            beams = List.copyOf(beams);
            marks = List.copyOf(marks);
        }
    }
}

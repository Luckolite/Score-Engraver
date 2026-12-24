package org.scoreengraver;

import java.util.List;

/** Device-independent drawing operations in staff spaces. Glyph origins use the SMuFL baseline. */
public record Scene(double width, double height, List<Ink> ink, List<Anchor> anchors) {
    public Scene {
        ink = List.copyOf(ink);
        anchors = List.copyOf(anchors);
    }

    public sealed interface Ink permits Clipped, SymbolMark, AmbitusMark, TremoloBarStroke, Scaled, ExtensionFragment, Modulation, BendStroke, Diagram, MultiRest, Slide, Arpeggio, Caption, PageFrame, Line, Glyph, Beam, Curve, TabNumber, Label, Hairpin, Ottava, ExtensionLine, TupletMark, Bracket, Raster {}
    /** Image rectangle in staff spaces. The source pixels are immutable. */
    public record Raster(double x, double y, double width, double height, RasterAsset asset, boolean pageCredit) implements Ink {
        public Raster(double x, double y, double width, double height, RasterAsset asset) {
            this(x, y, width, height, asset, false);
        }
        public Raster {
            if (!Double.isFinite(x + y + width + height) || width <= 0 || height <= 0 || asset == null)
                throw new IllegalArgumentException("Invalid image rectangle");
        }
    }

    /** Traverse staff-local groups for symbol inventories. */
    public static java.util.stream.Stream<Ink> leaves(List<Ink> items) {
        return leaves(items, true);
    }

    static java.util.stream.Stream<Ink> leaves(List<Ink> items, boolean flattenExtensions) {
        return items.stream().flatMap(op -> {
            if (op instanceof Scaled row) return leaves(row.parts(), flattenExtensions);
            if (op instanceof Clipped clipped) return leaves(List.of(clipped.item()), flattenExtensions);
            if (flattenExtensions && op instanceof ExtensionFragment span) return leaves(span.parts(), true);
            return java.util.stream.Stream.of(op);
        });
    }

    /** A visible horizontal interval in the coordinate space of the native drawing operation. */
    public record HorizontalClip(double left, double right) {
        public HorizontalClip {
            if (!Double.isFinite(left) || !Double.isFinite(right) || !Double.isFinite(right - left) || !(right > left))
                throw new IllegalArgumentException("Invalid horizontal clip interval");
        }

        HorizontalClip transform(double x, double factor) {
            return new HorizontalClip(x + factor * left, x + factor * right);
        }
    }

    /** Draw one logical item through the union of its visible horizontal intervals. */
    public record Clipped(Ink item, List<HorizontalClip> ranges) implements Ink {
        public Clipped(Ink item, double left, double right) {
            this(item, List.of(new HorizontalClip(left, right)));
        }

        public Clipped {
            java.util.Objects.requireNonNull(item);
            ranges = normalize(ranges);
        }

        private static List<HorizontalClip> normalize(List<HorizontalClip> ranges) {
            if (ranges.isEmpty()) throw new IllegalArgumentException("A clip requires a visible interval");
            if (ranges.size() == 1) return List.copyOf(ranges);
            var sorted = new java.util.ArrayList<>(ranges);
            sorted.sort(java.util.Comparator.comparingDouble(HorizontalClip::left));
            var merged = new java.util.ArrayList<HorizontalClip>();
            HorizontalClip current = sorted.get(0);
            for (int i = 1; i < sorted.size(); i++) {
                var next = sorted.get(i);
                if (next.left() <= current.right())
                    current = new HorizontalClip(current.left(), Math.max(current.right(), next.right()));
                else {
                    merged.add(current);
                    current = next;
                }
            }
            merged.add(current);
            return List.copyOf(merged);
        }
    }

    static Ink unclipped(Ink ink) {
        while (ink instanceof Clipped clipped) ink = clipped.item();
        return ink;
    }

    static boolean visibleAt(Ink ink, double x) {
        while (ink instanceof Clipped clipped) {
            boolean inside = false;
            for (HorizontalClip range : clipped.ranges())
                if (x >= range.left() && x <= range.right()) { inside = true; break; }
            if (!inside) return false;
            ink = clipped.item();
        }
        return true;
    }

    static List<HorizontalClip> visibleRanges(Ink ink, double left, double right) {
        if (!(right > left)) return List.of();
        List<HorizontalClip> visible = List.of(new HorizontalClip(left, right));
        while (ink instanceof Clipped clipped) {
            var intersection = new java.util.ArrayList<HorizontalClip>();
            for (HorizontalClip a : visible) for (HorizontalClip b : clipped.ranges()) {
                double start = Math.max(a.left(), b.left()), end = Math.min(a.right(), b.right());
                if (end > start) intersection.add(new HorizontalClip(start, end));
            }
            if (intersection.isEmpty()) return List.of();
            visible = intersection;
            ink = clipped.item();
        }
        return List.copyOf(visible);
    }

    /** Keep an extension fragment identifiable even when its ink is only text or repeated glyphs. */
    public record ExtensionFragment(Score.Extension.Kind kind, String number, boolean lineVisible, List<Ink> parts) implements Ink {
        public ExtensionFragment {
            java.util.Objects.requireNonNull(kind);
            java.util.Objects.requireNonNull(number);
            parts = List.copyOf(parts);
            if (parts.isEmpty()) throw new IllegalArgumentException("Empty extension fragment");
        }
    }

    /** Staff-local ink transformed into the shared page coordinate system. */
    public record Scaled(double x, double y, double factor, List<Ink> parts) implements Ink {
        public Scaled {
            if (!(factor > 0) || !Double.isFinite(factor)) throw new IllegalArgumentException("Invalid ink scale");
            parts = List.copyOf(parts);
        }
    }

    /** Relative ink in a tempo instruction, separate from played notes and staff beams. */
    public record Modulation(double x, double y, List<Ink> parts) implements Ink {
        public Modulation { parts = List.copyOf(parts); }
    }
    /** A printed range sign groups its heads, ledger rules, accidentals and connecting stroke. */
    public record AmbitusMark(List<Ink> parts, double left, double right, double top, double bottom) implements Ink {
        public AmbitusMark { parts = List.copyOf(parts); }
    }

    public enum SymbolRole {
        SYMBOL("Symbol"), ARTICULATION("Articulation"), ORNAMENT("Ornament"),
        STAFF_TEXT("StaffText"), SYSTEM_TEXT("SystemText"), EXPRESSION("Expression"), PLAY_TECHNIQUE("PlayTechAnnotation");
        final String tag;
        SymbolRole(String tag) { this.tag = tag; }
    }

    /** Literal glyph with a source role independent of its optical shape. */
    public record SymbolMark(Glyph glyph, double left, double right, double top, double bottom, SymbolRole role) implements Ink {
        public SymbolMark(Glyph glyph, double left, double right, double top, double bottom) {
            this(glyph, left, right, top, bottom, SymbolRole.SYMBOL);
        }
    }

    public record TremoloBarStroke(double x, double y, TremoloBar graph) implements Ink {
        double left() { return x + graph.left(); }
        double right() { return x + graph.right(); }
        double top() { return y + graph.top(); }
        double bottom() { return y + graph.bottom(); }
    }

    public record BendStroke(double x, double y, double endX, double endY, String label, Shape shape,
                             BendAppearance appearance, int arrowDirection, Score.Offset controlOffset) implements Ink {
        public enum Shape { LOCAL, TAB, ABOVE, BELOW }
        public BendStroke(double x, double y, double endX, double endY, String label, Shape shape,
                          BendAppearance appearance, int arrowDirection) {
            this(x, y, endX, endY, label, shape, appearance, arrowDirection, Score.Offset.ZERO);
        }
        public BendStroke(double x, double y, double endX, double endY, String label, Shape shape) {
            this(x, y, endX, endY, label, shape, BendAppearance.standard(shape), Double.compare(endY, y));
        }
        public BendStroke(double x, double y, double endX, double endY, String label) {
            this(x, y, endX, endY, label, Shape.LOCAL);
        }

        boolean angled() { return shape == Shape.ABOVE || shape == Shape.BELOW || appearance.localAngle() != 0; }
        private double normal() { return shape == Shape.ABOVE || appearance.localAngle() < 0 ? -.96 : .96; }
        private double run() { return Math.max(1e-6, StrictMath.hypot(endX - x, endY - y)); }
        double cornerX() { return (x + endX) / 2 - normal() * (endY - y) / run() + controlOffset.x(); }
        double corner() { return (y + endY) / 2 + normal() * (endX - x) / run() + controlOffset.y(); }
        BendStroke positioned(Score.Offset start, Score.Offset end, boolean preserveControl) {
            if (start.equals(Score.Offset.ZERO) && end.equals(Score.Offset.ZERO)) return this;
            var moved = new BendStroke(x + start.x(), y + start.y(), endX + end.x(), endY + end.y(),
                    label, shape, appearance, arrowDirection, controlOffset);
            if (!preserveControl) return moved;
            var control = angled()
                    ? new Score.Offset(cornerX() + start.x() - moved.cornerX() + controlOffset.x(),
                            corner() + start.y() - moved.corner() + controlOffset.y())
                    : new Score.Offset(controlOffset.x() + start.x() - end.x(), controlOffset.y());
            return new BendStroke(moved.x, moved.y, moved.endX, moved.endY, label, shape, appearance, arrowDirection, control);
        }
        double arrowBase() { return endY - arrowDirection * appearance.arrowHeight(); }
        String captionText() {
            if (shape == Shape.LOCAL) return label;
            return switch (label) {
                case "1/4" -> "\u00bc";
                case "1/2" -> "\u00bd";
                case "3/4" -> "\u00be";
                default -> label;
            };
        }
        private boolean defaultLocal() {
            return shape == Shape.LOCAL && !appearance.legacy() && appearance.caption().size() == 1.45;
        }
        double captionHalfWidth() {
            if (defaultLocal()) return Math.max(.3, .75 * TextMetrics.ems(label));
            double ems = captionText().codePoints().mapToDouble(code -> "\u00bc\u00bd\u00be".indexOf(code) >= 0
                    ? .8 : TextMetrics.instrumentEms(Character.toString(code))).sum();
            double text = ems * appearance.caption().size() * (appearance.caption().bold() ? 1.1 : 1) / 2;
            return Math.max(text, arrowDirection == 0 ? .3 : appearance.arrowWidth() / 2);
        }
        double left() {
            double edge = Math.min(x, endX);
            edge = Math.min(edge, angled() ? cornerX() : endX + controlOffset.x());
            return Math.min(edge - appearance.width() / 2, endX - endInset());
        }
        double right() {
            double edge = Math.max(x, endX);
            edge = Math.max(edge, angled() ? cornerX() : endX + controlOffset.x());
            return Math.max(edge + appearance.width() / 2, endX + endInset());
        }
        private double endInset() {
            return arrowDirection == 0 && label.isEmpty() ? appearance.width() / 2 : captionHalfWidth();
        }
        double captionY() {
            if (shape == Shape.LOCAL) return endY + (arrowDirection > 0 ? 1.38 : -.37);
            return endY + (arrowDirection > 0 ? .2 + TextMetrics.inkAscent(label) * appearance.caption().size() : -.2);
        }
        double top() {
            if (angled()) {
                double top = Math.min(corner(), Math.min(y, endY)) - appearance.width() / 2;
                return label.isEmpty() ? top : Math.min(top, captionY() - TextMetrics.inkAscent(label) * appearance.caption().size());
            }
            if (defaultLocal()) return Math.min(y, endY) - (!label.isEmpty() && endY < y ? 1.65 : .1);
            double top = Math.min(y, Math.min(endY, arrowBase())) - appearance.width() / 2;
            return label.isEmpty() ? top : Math.min(top, captionY() - TextMetrics.inkAscent(label) * appearance.caption().size());
        }
        double bottom() {
            if (angled()) {
                double bottom = Math.max(corner(), Math.max(y, endY)) + appearance.width() / 2;
                return label.isEmpty() ? bottom : Math.max(bottom, captionY() + TextMetrics.inkDescent(label) * appearance.caption().size());
            }
            if (defaultLocal()) return Math.max(y, endY) + (!label.isEmpty() && endY > y ? 1.65 : .1);
            double bottom = Math.max(y, Math.max(endY, arrowBase())) + appearance.width() / 2;
            return label.isEmpty() ? bottom : Math.max(bottom, captionY() + TextMetrics.inkDescent(label) * appearance.caption().size());
        }
    }

    public record Diagram(double x, double top, String name, FretDiagram frame, List<DegreeStack> stacks) implements Ink {
        public Diagram { stacks = DegreeStack.checked(name, stacks); }
        public Diagram(double x, double top, String name, FretDiagram frame) {
            this(x, top, name, frame, List.of());
        }
    }
    public record MultiRest(int count, double left, double right, double centerY, double numberY, double wholeY,
                            MultiRestStyle style, boolean symbols) implements Ink {
        public MultiRest(int count, double left, double right, double centerY) {
            this(count, left, right, centerY, centerY - 3.5, centerY - 1, MultiRestStyle.DEFAULT, count == 1);
        }

        boolean numbered() { return count != 1 || !symbols || style.singleNumber(); }
        boolean masked() {
            return !symbols && style.mask() && Math.abs(numberY - centerY) < 1 + style.thickness() / 2;
        }

        double numberWidth() {
            double width = 0;
            for (int n = count; n > 0; n /= 10) width += MeterLayout.advance((char) ('0' + n % 10));
            return width;
        }
    }
    public record Slide(double x, double y, double endX, double endY, Score.SlideStyle style, int argb) implements Ink {
        public Slide(double x, double y, double endX, double endY, Score.SlideStyle style) {
            this(x, y, endX, endY, style, NoteColors.BLACK);
        }
        Slide withColor(int color) {
            return argb == color ? this : new Slide(x, y, endX, endY, style, color);
        }
        public Slide(double x, double y, double endX, double endY) {
            this(x, y, endX, endY, Score.SlideStyle.PLAIN);
        }
        double length() { return StrictMath.hypot(endX - x, endY - y); }
        double labelSize() {
            if (style.label().isBlank()) return 0;
            var authored = style.captionStyle();
            if (authored != null) {
                double width = TextMetrics.lyricEms(style.label()) * authored.size() * (authored.bold() ? 1.1 : 1);
                return width <= length() ? authored.size() : 0;
            }
            double size = Math.min(1.5, (length() - .6) / TextMetrics.ems(style.label()));
            return size < 1 ? 0 : size;
        }
        double captionOffset() {
            if (style.captionStyle() == null) return clearance() + .4;
            return .28 * style.captionStyle().size() + .065 + (style.wavy() ? .3 : 0);
        }
        double captionClearance() {
            double size = labelSize();
            if (size == 0) return 0;
            if (style.captionStyle() == null) return size + .45;
            return captionOffset() + TextMetrics.inkAscent(style.label()) * size;
        }
        double clearance() { return style.wavy() ? .32 : Math.max(.1, style.width() / 2); }
    }
    public record Arpeggio(double x, double top, double bottom, Score.RollStyle style, int argb) implements Ink {
        public Arpeggio(double x, double top, double bottom, Score.RollStyle style) {
            this(x, top, bottom, style, NoteColors.BLACK);
        }
        public Arpeggio(double x, double top, double bottom) {
            this(x, top, bottom, Score.RollStyle.NORMAL);
        }
    }
    public enum Align { LEFT, CENTER, RIGHT }
    public record Caption(Credits.Role role, StyledText content, double x, double y, double size, Align align,
                          Enclosure enclosure, double frameStroke, Double lyricHalfWidth) implements Ink {
        public Caption(Credits.Role role, StyledText content, double x, double y, double size, Align align,
                       Enclosure enclosure, double frameStroke) {
            this(role, content, x, y, size, align, enclosure, frameStroke, null);
        }
        public Caption(Credits.Role role, StyledText content, double x, double y, double size, Align align, Enclosure enclosure) {
            this(role, content, x, y, size, align, enclosure, Lyric.frameStroke(content, enclosure));
        }
        public Caption(Credits.Role role, StyledText content, double x, double y, double size, Align align) {
            this(role, content, x, y, size, align, Enclosure.NONE);
        }
        public Caption(Credits.Role role, String text, double x, double y, double size, Align align) {
            this(role, new StyledText(text), x, y, size, align);
        }
        public String text() { return content.value(); }
        TextFrame lyricFrame() {
            return role == Credits.Role.LYRIC && enclosure.visible() ? Lyric.frame(content, size, enclosure) : null;
        }
        TextFrame measureFrame() {
            if (role != Credits.Role.MEASURE || !enclosure.visible()) return null;
            var optical = NativeFrameMetrics.measure(content, size);
            double height = optical.rise() + optical.drop();
            double width = optical.width();
            var frame = enclosure.withPadding(enclosure.padding() + enclosure.stroke() / 2);
            return TextFrame.fit(frame, width, height, (optical.rise() - optical.drop()) / 2, size, content.lines());
        }
        double measureFrameLeft(TextFrame frame) {
            return x - switch (align) {
                case LEFT -> -frameStroke / 2;
                case CENTER -> frame.width() / 2;
                case RIGHT -> frame.width() + frameStroke / 2;
            };
        }
        double halfWidth() {
            if (role == Credits.Role.LYRIC && lyricHalfWidth != null) return lyricHalfWidth;
            var frame = role == Credits.Role.MEASURE ? measureFrame() : lyricFrame();
            if (frame != null) return (frame.width() + frameStroke()) / 2;
            return role == Credits.Role.LYRIC ? Lyric.halfWidth(content) : content.width(size) / 2;
        }
    }
    /** A separate border around one native running-text field, including multiline fields. */
    public record PageFrame(Credits.Role role, double x, double y, double width, double height,
                            Enclosure enclosure) implements Ink {
        public PageFrame {
            if (role == null || role == Credits.Role.MEASURE || role == Credits.Role.LYRIC || role == Credits.Role.INSTRUMENT
                    || !Double.isFinite(x + y + width + height) || width <= 0 || height <= 0 || enclosure == null || !enclosure.visible())
                throw new IllegalArgumentException("Invalid page text frame");
        }
        double left() { return x - enclosure.stroke() / 2; }
        double right() { return x + width + enclosure.stroke() / 2; }
        double top() { return y - enclosure.stroke() / 2; }
        double bottom() { return y + height + enclosure.stroke() / 2; }
        PageFrame placed(double left, double top, double factor) {
            var frame = enclosure.scaleRadius(factor).withStroke(enclosure.stroke() * factor)
                    .withPadding(enclosure.padding() * factor);
            return new PageFrame(role, left, top, width * factor, height * factor, frame);
        }
        TextFrame frame() { return new TextFrame(width, height, 0, 0, List.of()); }
    }
    public record Bracket(Score.Join join, double x, double top, double bottom, double width) implements Ink {
        public Bracket(Score.Join join, double x, double top, double bottom) {
            this(join, x, top, bottom, join.width(2));
        }
    }
    public record TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket,
                             String label, boolean leftHook, boolean rightHook, double rise,
                             TupletAppearance appearance) implements Ink {
        public TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket,
                          String label, boolean leftHook, boolean rightHook, double rise) {
            this(actual, left, right, y, above, bracket, label, leftHook, rightHook, rise, TupletAppearance.DEFAULT);
        }
        public TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket,
                          String label, boolean leftHook, boolean rightHook) {
            this(actual, left, right, y, above, bracket, label, leftHook, rightHook, 0);
        }
        public double yAt(double x) {
            return right <= left ? y : y + rise * ((x - left) / (right - left) - .5);
        }
        double hook() { return above ? appearance.hookHeight() : -appearance.hookHeight(); }
        double top() { return y - extent(false); }
        double bottom() { return y + extent(true); }
        private double extent(boolean below) {
            double text = label.isEmpty() ? 0 : .9 * size() / 1.85;
            if (TupletLabel.symbols(label, appearance))
                text = TupletLabel.symbolHeight(label) * symbolScale() / 2;
            if (!below && Metronome.contains(label))
                text = Math.max(text, (Metronome.ascent(label) / Metronome.SIZE - .32) * size());
            if (!bracket) return text;
            double delta = (below ? rise : -rise) / 2;
            double tip = below == above ? Math.abs(hook()) : 0;
            return Math.max(text, Math.max((leftHook ? tip : 0) - delta, (rightHook ? tip : 0) + delta) + appearance.bracketWidth() / 2);
        }
        public TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket) {
            this(actual, left, right, y, above, bracket, Integer.toString(actual), true, true);
        }
        double size() {
            return labelSize(label, right - left, appearance);
        }
        static double labelSize(String label, double width, TupletAppearance appearance) {
            if (label.isEmpty()) return 0;
            return Math.min(1.85 * appearance.numberScale(), width * .8 / TextMetrics.ems(label));
        }
        double symbolScale() { return TupletLabel.symbolScale(label, right - left, appearance); }
        double halfLabel() {
            if (TupletLabel.symbols(label, appearance)) return .5 * symbolScale() * TupletLabel.symbolWidth(label);
            return .5 * size() * TextMetrics.ems(label);
        }
    }
    /** Signed pedal change height and horizontal reach in staff spaces. */
    public record PedalChange(double offset, double height, double reach, boolean split) {
        public PedalChange(double offset, double height, double reach) {
            this(offset, height, reach, false);
        }
        static PedalChange standard(double offset, boolean below) {
            return new PedalChange(offset, below ? -1.15 : 1.15, .48);
        }
    }

    /** One system fragment. Pedal change offsets are relative to its left end. */
    public record ExtensionLine(Score.Extension.Kind kind, double x, double endX, double y, boolean below,
                                boolean start, boolean end, DirectionLine line, List<PedalChange> notches) implements Ink {
        public ExtensionLine(Score.Extension.Kind kind, double x, double endX, double y, boolean below,
                             boolean start, boolean end, List<Double> changes) {
            this(kind, x, endX, y, below, start, end, changes,
                    kind.family() == Score.Extension.Kind.PEDAL
                            ? DirectionLine.pedal(below, kind == Score.Extension.Kind.PEDAL_HOOK)
                                    .fragment(start, end ? DirectionLine.PLAIN : null)
                            : DirectionLine.standard(kind));
        }
        public ExtensionLine(Score.Extension.Kind kind, double x, double endX, double y, boolean below,
                             boolean start, boolean end, List<Double> changes, DirectionLine line) {
            this(kind, x, endX, y, below, start, end, line,
                    changes.stream().map(at -> PedalChange.standard(at, below)).collect(JavaCompat.immutableList()));
        }
        public ExtensionLine { notches = List.copyOf(notches); }
        public List<Double> changes() { return notches.stream().map(PedalChange::offset).collect(JavaCompat.immutableList()); }
    }
    public record Ottava(String label, double x, double endX, double y, boolean below, boolean end, OctaveStyle style) implements Ink {
        public Ottava(String label, double x, double endX, double y, boolean below, boolean end, int argb) {
            this(label, x, endX, y, below, end, OctaveStyle.standard(below, argb));
        }
        public int argb() { return style.line().argb(); }
        public Ottava(String label, double x, double endX, double y, boolean below, boolean end) {
            this(label, x, endX, y, below, end, NoteColors.BLACK);
        }
    }
    /** Soft wrapping keeps the source text intact for selection and accessibility. */
    public record Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style,
                        List<StyledText> rows, double leading, List<DegreeStack> stacks, FigureStyle figureStyle, HarmonyStructure harmonyStructure) implements Ink {
        public Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style,
                     List<StyledText> rows, double leading, List<DegreeStack> stacks, FigureStyle figureStyle) {
            this(mark, content, x, y, style, rows, leading, stacks, figureStyle, HarmonyStructure.NONE);
        }
        public Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style,
                     List<StyledText> rows, double leading, List<DegreeStack> stacks) {
            this(mark, content, x, y, style, rows, leading, stacks, FigureStyle.STANDARD);
        }
        public Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style,
                     List<StyledText> rows, double leading) {
            this(mark, content, x, y, style, rows, leading, List.of());
        }
        public Label {
            stacks = DegreeStack.checked(content.value(), stacks);
            rows = List.copyOf(rows);
            if (figureStyle == null) figureStyle = FigureStyle.STANDARD;
            harmonyStructure = (harmonyStructure == null ? HarmonyStructure.NONE : harmonyStructure).checked(content.value());
            if (harmonyStructure.arranged() && mark != Score.Mark.HARMONY) throw new IllegalArgumentException("Harmony structure requires a harmony label");
            if (!rows.isEmpty() && !(leading > 0 && Double.isFinite(leading)))
                throw new IllegalArgumentException("Wrapped text needs positive line spacing");
        }
        public Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style) {
            this(mark, content, x, y, style, List.of(), 0);
        }
        public Label(Score.Mark mark, String value, double x, double y, Score.TextStyle style) {
            this(mark, new StyledText(value), x, y, style);
        }
        public String value() { return content.value(); }
        public Label(Score.Mark mark, String value, double x, double y) {
            this(mark, value, x, y, Score.TextStyle.standard(mark));
        }
    }
    public record Hairpin(double x, double endX, double y, double leftGap, double rightGap, boolean niente,
                          double width, StrokePattern stroke, boolean wavy, int argb, double endY) implements Ink {
        public Hairpin(double x, double endX, double y, double leftGap, double rightGap, boolean niente,
                       double width, StrokePattern stroke, boolean wavy, int argb) {
            this(x, endX, y, leftGap, rightGap, niente, width, stroke, wavy, argb, y);
        }
        public Hairpin(double x, double endX, double y, double leftGap, double rightGap, boolean niente,
                       double width, StrokePattern stroke, boolean wavy) {
            this(x, endX, y, leftGap, rightGap, niente, width, stroke, wavy, NoteColors.BLACK);
        }
        public Hairpin(double x, double endX, double y, double leftGap, double rightGap, boolean niente,
                       double width, StrokePattern stroke) {
            this(x, endX, y, leftGap, rightGap, niente, width, stroke, false);
        }
        public Hairpin(double x, double endX, double y, double leftGap, double rightGap) {
            this(x, endX, y, leftGap, rightGap, false, WedgeStyle.PLAIN.width(), StrokePattern.SOLID);
        }
    }
    public record TabNumber(double x, double y, int fret, boolean parentheses, TabStyle style, boolean dead,
                            double scale, int argb) implements Ink {
        public TabNumber(double x, double y, int fret, boolean parentheses, TabStyle style, boolean dead, double scale) {
            this(x, y, fret, parentheses, style, dead, scale, NoteColors.BLACK);
        }
        public TabNumber(double x, double y, int fret, boolean parentheses, TabStyle style, boolean dead) {
            this(x, y, fret, parentheses, style, dead, 1);
        }
        public TabNumber(double x, double y, int fret, boolean parentheses, TabStyle style) {
            this(x, y, fret, parentheses, style, false);
        }
        public TabNumber(double x, double y, int fret, boolean parentheses) {
            this(x, y, fret, parentheses, TabStyle.STANDARD);
        }
        public TabNumber(double x, double y, int fret) { this(x, y, fret, false); }
        TabNumber at(double x, double y) { return placed(x, y, 1); }
        TabNumber placed(double x, double y, double factor) {
            return new TabNumber(x, y, fret, parentheses, style, dead, scale * factor, argb);
        }
        double size() { return scale * style.font().size(); }
        double centerY() { return y + scale * style.font().offset(); }
        double baseline() { return centerY() + size() * style.font().baseline(dead || style.numbers()); }
        double halfHeight() {
            return (dead || style.numbers() ? .373 : .48) * size() + style.font().padding();
        }
        double halfWidth() {
            double width = dead ? .334 : style.numbers() ? (style.font().monospaced() ? .325 : .279) * Integer.toString(fret).length()
                    : style.font().monospaced() ? .325 : .3;
            return (width + (parentheses ? .34 : 0)) * size() + style.font().padding();
        }
        String text() {
            String value = dead ? "X" : style.label(fret);
            return parentheses ? "(" + value + ")" : value;
        }
    }
    public enum LineRole {
        PLAIN(""), STEM(""), STAFF("StaffRule"), LEDGER("LedgerLine");

        final String tag;
        LineRole(String tag) { this.tag = tag; }
    }

    public record Line(double x, double y, double endX, double endY, double thickness, LineRole role,
                       StrokePattern stroke, int argb) implements Ink {
        public Line(double x, double y, double endX, double endY, double thickness, LineRole role, StrokePattern stroke) {
            this(x, y, endX, endY, thickness, role, stroke, NoteColors.BLACK);
        }
        static Line stem(double x, double base, double tip, double width, Score.Event event) {
            return new Line(x, base, x, tip, width, LineRole.STEM, StrokePattern.SOLID, event.style().colors().stem());
        }
        public boolean stem() { return role == LineRole.STEM; }
        static Line ledger(double left, double right, double y, double thickness) {
            return new Line(left, y, right, y, thickness, LineRole.LEDGER, StrokePattern.SOLID);
        }
        public Line(double x, double y, double endX, double endY, double thickness, boolean stem, StrokePattern stroke) {
            this(x, y, endX, endY, thickness, stem ? LineRole.STEM : LineRole.PLAIN, stroke);
        }
        public Line(double x, double y, double endX, double endY, double thickness, boolean stem) {
            this(x, y, endX, endY, thickness, stem, StrokePattern.SOLID);
        }
        public Line(double x, double y, double endX, double endY, double thickness) {
            this(x, y, endX, endY, thickness, false);
        }
    }
    /** Vertical scale can differ from horizontal scale for tightly stacked heads. */
    public record Glyph(int code, double x, double y, double scale, boolean noteAccidental,
                        double verticalScale, int argb, HeadLabel headLabel) implements Ink {
        public Glyph(int code, double x, double y, double scale, boolean noteAccidental,
                     double verticalScale, int argb) {
            this(code, x, y, scale, noteAccidental, verticalScale, argb, null);
        }
        public Glyph(int code, double x, double y, double scale, boolean noteAccidental, double verticalScale) {
            this(code, x, y, scale, noteAccidental, verticalScale, NoteColors.BLACK);
        }
        Glyph(int code, double x, double y, double scale, int argb) {
            this(code, x, y, scale, false, scale, argb);
        }
        public Glyph(int code, double x, double y, double scale, boolean noteAccidental) {
            this(code, x, y, scale, noteAccidental, scale);
        }
        Glyph placed(double x, double y, double factor) {
            return new Glyph(code, x, y, scale * factor, noteAccidental, verticalScale * factor, argb, headLabel);
        }
        public Glyph(int code, double x, double y, double scale) { this(code, x, y, scale, false); }
        boolean accidental() { return noteAccidental || code >= 0xe260 && code <= 0xe26d; }

        static final double FLAG_REACH = 3.26;
        boolean flag() { return code >= 0xe240 && code <= 0xe24f; }

        boolean rest() { return code >= 0xe4e0 && code <= 0xe4ed; }

        // Staff-space bounds include the octave numerals above and below a clef.
        double clefWidth() {
            var historical = HistoricalClefs.shape(code);
            if (historical != null) return historical.width() * scale;
            return scale * switch (code) {
                case 0xe050, 0xe051, 0xe052, 0xe053, 0xe054, 0xe05c, 0xe05d,
                        0xe062, 0xe063, 0xe064, 0xe065, 0xe066 -> 2.8;
                case 0xe069 -> 1.53;
                case 0xe06a -> 1.25;
                case 0xe06d -> 1.65;
                case 0xe06e -> 1.11;
                case 0xf40b -> 1.95;
                case 0xf40d -> 1.30;
                default -> 0;
            };
        }

        double reach(int side) {
            var historical = HistoricalClefs.shape(code);
            if (historical != null) return (side < 0 ? historical.ascent() : historical.descent()) * verticalScale;
            if (code >= 0xe050 && code <= 0xe06e || code == 0xf40b || code == 0xf40d)
                return verticalScale * switch (code) {
                case 0xe050 -> side < 0 ? 4.40 : 2.64;
                case 0xe051, 0xe052 -> side < 0 ? 4.40 : 3.52;
                case 0xe053, 0xe054 -> side < 0 ? 5.28 : 2.64;
                case 0xe05c -> 2.03;
                case 0xe05d -> side < 0 ? 2.03 : 2.96;
                case 0xe062 -> side < 0 ? 1.05 : 2.54;
                case 0xe063, 0xe064 -> side < 0 ? 1.05 : 2.98;
                case 0xe065, 0xe066 -> side < 0 ? 1.98 : 2.54;
                case 0xe069 -> 1;
                case 0xe06a -> side < 0 ? 1.85 : 1.86;
                case 0xe06d -> side < 0 ? 3.06 : 3;
                case 0xe06e -> side < 0 ? 2.02 : 2.04;
                case 0xf40b -> side < 0 ? 3.02 : 3.016;
                case 0xf40d -> 2.008;
                default -> .8;
            };
            if (headLabel != null) return Notehead.verticalReach(code, side) * verticalScale;
            if (Notehead.radius(code) > 0 && Notehead.verticalReach(code, side) > .8)
                return Notehead.verticalReach(code, side) * verticalScale;
            if (TabDurations.sign(code)) return TabDurations.reach(code, side) * verticalScale;
            if (code == HeadParentheses.OPEN || code == HeadParentheses.CLOSE) return .724 * verticalScale;
            var micro = Microtone.glyph(code);
            if (micro != null) return scale * (side < 0 ? micro.ascent() : micro.descent());
            if (noteAccidental) return scale * switch (code) {
                case 0xe260, 0xe264, 0xe266 -> side < 0 ? 1.76 : .71;
                case 0xe263 -> .51;
                case 0xe267, 0xe268 -> side < 0 ? 1.76 : 1.4;
                case 0xe26a, 0xe26b -> 1;
                case 0xe26c, 0xe26d -> .76;
                default -> 1.4;
            };
            var attachment = StemAttachment.glyph(code);
            if (attachment != null) return (side < 0 ? attachment.ascent() : attachment.descent()) * verticalScale;
            var trill = NativeTrill.glyph(code);
            if (trill != null) return (side < 0 ? trill.ascent() : trill.descent()) * verticalScale;
            var vibrato = NativeVibrato.glyph(code);
            if (vibrato != null) return (side < 0 ? vibrato.ascent : vibrato.descent) * verticalScale;
            var tremolo = Tremolo.Unmeasured.glyph(code);
            if (tremolo != null) return (side < 0 ? tremolo.ascent : tremolo.descent) * scale;
            var ornament = Articulations.symbol(code);
            if (ornament != null) return (side < 0 ? ornament.ascent() : ornament.descent()) * scale;
            if (rest()) {
                double extent = switch (code) {
                    case 0xe4e0, 0xe4e1 -> 1;
                    case 0xe4e2 -> side < 0 ? 1 : 0;
                    case 0xe4e5 -> 1.5;
                    case 0xe4e6 -> side > 0 ? 1.01 : .70;
                    case 0xe4e7 -> side > 0 ? 2 : .72;
                    case 0xe4e8 -> side > 0 ? 2 : 1.71;
                    case 0xe4e9 -> side > 0 ? 3.02 : 1.72;
                    case 0xe4ea -> side > 0 ? 3 : 2.76;
                    case 0xe4eb -> side > 0 ? 4 : 2.79;
                    case 0xe4ec -> side > 0 ? 4 : 3.78;
                    case 0xe4ed -> side > 0 ? 3.98 : 4.79;
                    default -> .8;
                };
                return extent * scale;
            }
            // Flags hang towards the head. Extra strokes extend beyond the stem tip.
            if (code >= 0xe080 && code <= 0xe09f) return .8 * verticalScale;
            if (!flag()) return .8 * scale;
            int inward = (code & 1) == 0 ? 1 : -1;
            int level = (code - 0xe240) / 2;
            double outside = level == 7 ? 4.85 : .08 + .78 * Math.max(0, level - 1);
            return (side == inward ? FLAG_REACH : outside) * verticalScale;
        }
    }
    public enum Stroke { BEAM, TREMOLO, ALTERNATING, TAB_HALF }
    public record Beam(double x, double y, double endX, double endY, double thickness, Stroke stroke, int argb) implements Ink {
        public Beam(double x, double y, double endX, double endY, double thickness, Stroke stroke) {
            this(x, y, endX, endY, thickness, stroke, NoteColors.BLACK);
        }
        public Beam(double x, double y, double endX, double endY, double thickness) {
            this(x, y, endX, endY, thickness, Stroke.BEAM);
        }
        double yAt(double at) {
            return x == endX ? y : y + (endY - y) * (at - x) / (endX - x);
        }
        double top() { return Math.min(y, endY) + Math.min(0, thickness); }
        double bottom() { return Math.max(y, endY) + Math.max(0, thickness); }
    }
    /** Cubic centreline with independent shoulder heights and a tapered outline. */
    public record Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                        double leftLift, double rightLift, double thickness, StrokePattern stroke,
                        double explicitArm, double explicitRightArm, double strokeWidth, int argb) implements Ink {
        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness, StrokePattern stroke,
                     double explicitArm, double explicitRightArm, double strokeWidth) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, stroke, explicitArm, explicitRightArm,
                    strokeWidth, NoteColors.BLACK);
        }
        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness, StrokePattern stroke,
                     double explicitArm, double explicitRightArm) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, stroke, explicitArm, explicitRightArm,
                    stroke.solid() ? SlurStyle.DEFAULT.tip() : SlurStyle.DEFAULT.dotted());
        }

        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness, StrokePattern stroke, double explicitArm) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, stroke, explicitArm, explicitArm);
        }

        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness, StrokePattern stroke) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, stroke, 0);
        }

        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, StrokePattern.SOLID);
        }

        Curve withStroke(StrokePattern pattern) {
            return stroke.equals(pattern) ? this : new Curve(kind, x, y, endX, endY, leftLift, rightLift,
                    thickness, pattern, explicitArm, explicitRightArm,
                    pattern.solid() ? SlurStyle.DEFAULT.tip() : SlurStyle.DEFAULT.dotted(), argb);
        }

        Curve withColor(int color) {
            return color == argb ? this : new Curve(kind, x, y, endX, endY, leftLift, rightLift, thickness,
                    stroke, explicitArm, explicitRightArm, strokeWidth, color);
        }

        // Shorter relative arms give long phrases a rounded entrance and exit.
        static double slurArmRatio(double span) {
            return span <= 8 ? .25 : Math.max(.125, Math.sqrt(.5 / span));
        }

        public double arm() {
            if (explicitArm > 0) return explicitArm;
            double span = endX - x;
            return span * (kind == Score.CurveKind.SLUR ? slurArmRatio(span)
                    : kind == Score.CurveKind.TIE ? .20 : .25);
        }
        public double leftY() { return y + (endY - y) * arm() / (endX - x) + leftLift; }
        public double rightArm() { return explicitRightArm > 0 ? explicitRightArm : arm(); }
        public double rightY() { return endY - (endY - y) * rightArm() / (endX - x) + rightLift; }
        // Invert the increasing horizontal cubic for symmetric control arms.
        static double parameter(double fraction, double armRatio) {
            double t = fraction;
            double slope = 3 * armRatio, bend = 1 - slope;
            int steps = armRatio < .22 ? 5 : 3;
            for (int i = 0; i < steps; i++)
                t -= (t * (slope + bend * t * (3 - 2 * t)) - fraction) / (slope + 6 * bend * t * (1 - t));
            return t;
        }

        double yAtX(double at) {
            double span = endX - x;
            if (arm() == rightArm()) return yAt(parameter((at - x) / span, arm() / span));
            double low = 0, high = 1;
            for (int i = 0; i < 36; i++) {
                double middle = (low + high) / 2;
                if (xAt(middle) < at) low = middle;
                else high = middle;
            }
            return yAt((low + high) / 2);
        }

        public double xAt(double t) { return cubic(x, x + arm(), endX - rightArm(), endX, t); }
        public double yAt(double t) { return cubic(y, leftY(), rightY(), endY, t); }

        static double cubic(double a, double b, double c, double d, double t) {
            double u = 1 - t;
            return u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * c + t * t * t * d;
        }
    }
    public record Anchor(int staff, int bar, int index, double x, double y, double top, double headX, int stem,
                         double staffScale, double stemX, double stemWidth) {
        public Anchor(int staff, int bar, int index, double x, double y, double top, double headX, int stem, double staffScale) {
            this(staff, bar, index, x, y, top, headX, stem, staffScale,
                    headX + stem * Chord.STEM_OFFSET * staffScale, Chord.STEM_WIDTH * staffScale);
        }
        public Anchor(int staff, int bar, int index, double x, double y, double top, double headX, int stem) {
            this(staff, bar, index, x, y, top, headX, stem, 1);
        }
    }
}

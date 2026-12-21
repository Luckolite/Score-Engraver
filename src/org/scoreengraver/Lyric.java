package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.LyricFonts.PLAIN;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.Xml.*;

/** Syllable plus optional word boundary or extension. Duration reaches the final sung onset. */
public record Lyric(String verse, boolean above, StyledText content, boolean hyphen, Extension extension, Time span,
                    Position position, DashStyle dash, MelismaStyle melisma, int lineColor) {
    public Lyric(String verse, boolean above, StyledText content, boolean hyphen, Extension extension, Time span,
                 Position position, DashStyle dash, MelismaStyle melisma) {
        this(verse, above, content, hyphen, extension, span, position, dash, melisma, NoteColors.BLACK);
    }

    public Lyric(String verse, boolean above, StyledText content, boolean hyphen, Extension extension, Time span,
                 Position position, DashStyle dash) {
        this(verse, above, content, hyphen, extension, span, position, dash, MelismaStyle.DEFAULT);
    }
    public Lyric(String verse, boolean above, StyledText content, boolean hyphen, Extension extension, Time span) {
        this(verse, above, content, hyphen, extension, span, Position.standard(above));
    }

    public Lyric(String verse, boolean above, StyledText content, boolean hyphen, Extension extension, Time span, Position position) {
        this(verse, above, content, hyphen, extension, span, position, DashStyle.DEFAULT);
    }

    public Lyric(String verse, boolean above, String text, boolean hyphen, Extension extension, Time span) {
        this(verse, above, new StyledText(text), hyphen, extension, span);
    }

    /** Staff-relative lyric baseline and clearance and the spacing between verse rows. */
    public record Position(LabelPlacement coordinates, double musicGap, double lineHeight, double outerGap, Double wordGap,
                           boolean opticalVerseAlign, Enclosure enclosure, double frameScale) {
        public Position(LabelPlacement coordinates, double musicGap, double lineHeight, double outerGap, Double wordGap,
                        boolean opticalVerseAlign, Enclosure enclosure) {
            this(coordinates, musicGap, lineHeight, outerGap, wordGap, opticalVerseAlign, enclosure, 1);
        }
        public Position(LabelPlacement coordinates, double musicGap, double lineHeight, double outerGap, Double wordGap,
                        boolean opticalVerseAlign) {
            this(coordinates, musicGap, lineHeight, outerGap, wordGap, opticalVerseAlign, Enclosure.NONE);
        }
        public Position(LabelPlacement coordinates, double musicGap, double lineHeight, double outerGap, Double wordGap) {
            this(coordinates, musicGap, lineHeight, outerGap, wordGap, false);
        }
        public Position(LabelPlacement coordinates, double musicGap, double lineHeight) {
            this(coordinates, musicGap, lineHeight, 1.5);
        }
        public Position(LabelPlacement coordinates, double musicGap, double lineHeight, double outerGap) {
            this(coordinates, musicGap, lineHeight, outerGap, null);
        }
        public Position {
            java.util.Objects.requireNonNull(coordinates);
            java.util.Objects.requireNonNull(enclosure);
            if (!(frameScale > 0 && Double.isFinite(frameScale))) throw new IllegalArgumentException("Invalid frame scale");
            if (!Double.isFinite(musicGap + lineHeight + outerGap) || musicGap < 0 || lineHeight <= 0 || outerGap < 0
                    || wordGap != null && (!(wordGap >= 0) || !Double.isFinite(wordGap)))
                throw new IllegalArgumentException("Invalid lyric placement");
        }

        static Position standard(boolean above) {
            return new Position(new LabelPlacement(null, above ? -2.0 : 3.0, 0, 0, null,
                    LabelPlacement.Vertical.BASELINE, !above, true), 1, 1);
        }

        static Position nativeStandard(boolean above) {
            var base = standard(above);
            return new Position(base.coordinates, base.musicGap, base.lineHeight, base.outerGap, .25, true);
        }

        Position atStaff(double staffScale, boolean above) {
            if (!coordinates.scoreRelative()) return this;
            var local = coordinates.toStaffCoordinates(staffScale, false);
            if (!local.automatic() && local.staffY() != null) {
                local = new LabelPlacement(local.measureX(), local.staffY() + (above ? -musicGap : musicGap),
                        local.x(), local.y(), local.align(), local.vertical(), local.staffBottom(), false, local.minimumDistance());
            }
            return new Position(local, musicGap, lineHeight, outerGap, wordGap, opticalVerseAlign, enclosure, frameScale);
        }

        Position scaled(double factor) {
            if (factor == 1) return this;
            return new Position(coordinates.toStaffCoordinates(1 / factor, true), musicGap * factor, lineHeight,
                    outerGap * factor, wordGap == null ? null : wordGap * factor, opticalVerseAlign, enclosure, frameScale * factor);
        }

        double wordGap(double fallback) { return wordGap == null ? fallback : wordGap; }

        Position withEnclosure(Enclosure frame) {
            if (!frame.visible()) frame = Enclosure.NONE;
            return enclosure.equals(frame) ? this
                    : new Position(coordinates, musicGap, lineHeight, outerGap, wordGap, opticalVerseAlign, frame, frameScale);
        }

        Enclosure renderEnclosure() {
            if (!enclosure.visible() || frameScale == 1) return enclosure;
            return enclosure.withPadding(enclosure.padding() * frameScale).withStroke(enclosure.stroke() * frameScale);
        }

        static Position musicXml(LabelPlacement source, boolean above) {
            var normal = standard(above);
            Double y = source.staffY() == null ? normal.coordinates.staffY() : source.staffY();
            var position = new LabelPlacement(null, y, source.x(), source.y(), null, LabelPlacement.Vertical.BASELINE,
                    source.staffY() == null && !above, true);
            return new Position(position, normal.musicGap, normal.lineHeight, normal.outerGap);
        }
    }

    /** Native word-connection dimensions, expressed in staff spaces. */
    public record DashStyle(double minimumLength, double maximumLength, double maximumDistance, double padding,
                            double thickness, double heightRatio, boolean scaleHeight, boolean halfEnds,
                            boolean force, int maximumCount) {
        static final DashStyle DEFAULT = new DashStyle(.32, .68, 10, .25, .12, .5, false, true, false, Integer.MAX_VALUE);
        static final DashStyle NATIVE = new DashStyle(.4, .6, 16, .05, .1, .5, true, true, true, Integer.MAX_VALUE);

        public DashStyle {
            if (!Double.isFinite(minimumLength + maximumLength + maximumDistance + padding + thickness + heightRatio)
                    || minimumLength < 0 || maximumLength < minimumLength || maximumDistance <= 0 || padding < 0
                    || thickness <= 0 || heightRatio < 0 || maximumCount <= 0)
                throw new IllegalArgumentException("Invalid lyric dash style");
        }

        // The native ratio measures from the baseline along the text x-height.
        double height(double fontSize) { return scaleHeight ? .47 * fontSize * heightRatio : heightRatio; }
        double minimumGap() { return force ? minimumLength + 2 * padding : 0; }

        DashStyle scaled(double factor) {
            if (factor == 1) return this;
            return new DashStyle(minimumLength * factor, maximumLength * factor, maximumDistance * factor,
                    padding * factor, thickness * factor, scaleHeight ? heightRatio : heightRatio * factor,
                    scaleHeight, halfEnds, force, maximumCount);
        }
    }

    /** Sustained syllable alignment, line appearance and optional minimum reservation. */
    public record MelismaStyle(Scene.Align align, double padding, double minimumLength, double thickness,
                               boolean force, boolean nativeStyle) {
        static final MelismaStyle DEFAULT = new MelismaStyle(Scene.Align.CENTER, .25, .32, .1, false, false);
        static final MelismaStyle NATIVE = new MelismaStyle(Scene.Align.LEFT, .2, 1, .1, false, true);

        public MelismaStyle {
            java.util.Objects.requireNonNull(align);
            if (!(padding >= 0 && minimumLength >= 0 && thickness > 0 && Double.isFinite(padding + minimumLength + thickness)))
                throw new IllegalArgumentException("Invalid lyric melisma style");
        }

        MelismaStyle atStaff(double staffScale) {
            return nativeStyle && staffScale != 1
                    ? new MelismaStyle(align, padding / staffScale, minimumLength / staffScale, thickness, force, true) : this;
        }

        double minimumGap() { return force ? minimumLength + 2 * padding : 0; }
        double baselineOffset() { return nativeStyle ? -thickness / 2 : .7 * thickness; }

        MelismaStyle scaled(double factor) {
            if (factor == 1) return this;
            return new MelismaStyle(align, padding * factor, minimumLength * factor, thickness * factor, force, nativeStyle);
        }
    }

    public String text() { return content.value(); }

    public enum Extension { NONE, START, CONTINUE, STOP, TIMED, SINGLE }
    static final double SIZE = 2;

    double halfWidth() {
        if (!position.enclosure.visible()) return textHalfWidth(content);
        return (frame(content, size(), renderEnclosure()).width() + frameStroke(content, position.enclosure)) / 2;
    }

    Enclosure renderEnclosure() {
        return position.renderEnclosure().scaleRadius(content.nativeScale().glyphFactor());
    }

    static double frameStroke(StyledText text, Enclosure frame) {
        return frame.stroke() * text.nativeScale().glyphFactor();
    }

    static List<StyledText> lines(StyledText text) {
        // Native line breaks are serialized as newline characters or br elements.
        return text.value().indexOf('\n') >= 0 || text.value().indexOf('\r') >= 0 ? text.lines() : List.of(text);
    }

    static double lineStep(double size) { return 1.21 * size; }

    static double lastLineOffset(StyledText text, double size) { return (lines(text).size() - 1) * lineStep(size); }

    static TextFrame frame(StyledText text, double size, Enclosure enclosure) {
        var lines = lines(text);
        double leading = lineStep(size), width = 0, rise = 0, drop = 0;
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            NativeFrameMetrics.Metrics metrics;
            if (line.hasNativeMusic()) {
                var bounds = TextMetrics.inkBounds(line, size);
                metrics = new NativeFrameMetrics.Metrics(line.width(size, TextMetrics::lyricEms), bounds.rise(), bounds.drop());
            } else metrics = NativeFrameMetrics.measure(line, size);
            width = Math.max(width, metrics.width());
            rise = Math.max(rise, metrics.rise() - i * leading);
            drop = Math.max(drop, metrics.drop() + i * leading);
        }
        var geometry = enclosure.withNativeGeometry().withPadding(enclosure.padding() + enclosure.stroke() / 2);
        return TextFrame.fit(geometry, width, rise + drop, (rise - drop) / 2, lines.size() > 1 ? leading : 0, lines);
    }
    double textHalfWidth(StyledText text) {
        double fallback = SIZE * text.nativeScale().glyphFactor();
        double width = 0;
        for (var line : lines(text)) {
            double measured = melisma.nativeStyle() && NativeFrameMetrics.supports(line, PLAIN.withSize(fallback))
                    ? NativeFrameMetrics.measure(line, fallback).width() : line.width(fallback, TextMetrics::lyricEms);
            width = Math.max(width, measured);
        }
        return width / 2;
    }

    static double halfWidth(StyledText text) {
        double width = 0;
        for (var line : lines(text)) width = Math.max(width,
                line.width(SIZE * text.nativeScale().glyphFactor(), TextMetrics::lyricEms));
        return width / 2;
    }
    double size() { return content.height(SIZE * content.nativeScale().glyphFactor()); }

    boolean startsMelisma() {
        return extension == Extension.TIMED || extension == Extension.START || extension == Extension.SINGLE;
    }

    double centerOffset(double headOffset, double headRadius) {
        return centerOffset(headOffset, headRadius, false);
    }

    double centerOffset(double headOffset, double headRadius, boolean implicitMelisma) {
        double offset = position.coordinates().x();
        boolean sustained = melisma.nativeStyle() && (startsMelisma() || implicitMelisma);
        Scene.Align align = sustained ? melisma.align() : Scene.Align.CENTER;
        double prefix = 0, suffix = 0, coreHalf = textHalfWidth(content);
        if (position.opticalVerseAlign() && align != Scene.Align.RIGHT && lines(content).size() == 1) {
            String value = content.value();
            int first = 0, last = value.length();
            while (first < last && !wordCharacter(value.codePointAt(first)))
                first += Character.charCount(value.codePointAt(first));
            while (last > first && !wordCharacter(value.codePointBefore(last)))
                last -= Character.charCount(value.codePointBefore(last));
            if (first < last) {
                prefix = first == 0 ? 0 : boundaryWidth(content.slice(0, first));
                suffix = last == value.length() ? 0 : boundaryWidth(content.slice(last, value.length()));
                coreHalf = textHalfWidth(content.slice(first, last));
                if (!sustained && first > 0 && Character.isDigit(value.stripLeading().codePointAt(0)))
                    align = Scene.Align.LEFT;
            }
        }
        double optical = (suffix - prefix) / 2;
        if (!sustained && align == Scene.Align.CENTER) return offset + optical;
        return offset + optical + headOffset + switch (align) {
            case LEFT -> coreHalf - headRadius;
            case RIGHT -> headRadius - coreHalf;
            case CENTER -> 0;
        };
    }

    static double boundaryWidth(StyledText text) {
        return text.width(SIZE * text.nativeScale().glyphFactor(), TextMetrics::lyricBoundaryEms);
    }

    private static boolean wordCharacter(int code) {
        return Character.isLetter(code) || switch (Character.getType(code)) {
            case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true;
            default -> false;
        };
    }

    Lyric withoutRenderingExtension() {
        return new Lyric(verse, above, content, hyphen, Extension.NONE, span, position, dash, melisma, lineColor);
    }

    Lyric withRenderingSpan(Time extent) {
        return new Lyric(verse, above, content, hyphen, Extension.TIMED, extent, position, dash, melisma, lineColor);
    }

    Lyric withoutRenderingHyphen() {
        return new Lyric(verse, above, content, false, extension, span, position, dash, melisma, lineColor);
    }

    Lyric atNativeStaff(double staffScale, double spaceMm) {
        var text = content.atNativeStaff(staffScale, spaceMm);
        var placement = position.atStaff(staffScale, above);
        var line = melisma.atStaff(staffScale);
        if (text == content && placement == position && line == melisma) return this;
        return new Lyric(verse, above, text, hyphen, extension, span, placement, dash, line, lineColor);
    }

    Lyric atRowStaff(double rowScale, double effectiveScale, double spaceMm) {
        var local = atNativeStaff(effectiveScale, spaceMm);
        double ratio = effectiveScale / rowScale;
        if (ratio == 1) return local;
        return new Lyric(verse, above, local.content.scaledForStaff(ratio), hyphen, extension, span,
                local.position.scaled(ratio), local.dash.scaled(ratio), local.melisma.scaled(ratio), lineColor);
    }

    static List<Lyric> musicXml(Element note, LyricFonts.MusicXml fonts) {
        List<Lyric> result = new ArrayList<>();
        // Verse visibility overrides the note's lyric setting, which in turn
        // inherits the note's own visibility when print-lyric is absent.
        boolean show = note.hasAttribute("print-lyric") ? "yes".equals(note.getAttribute("print-lyric"))
                : !"no".equals(note.getAttribute("print-object"));
        for (Element node : children(note, "lyric")) {
            if (node.hasAttribute("print-object") ? "no".equals(node.getAttribute("print-object")) : !show) continue;
            String verse = node.getAttribute("number");
            if (verse.isEmpty()) verse = node.getAttribute("name");
            if (verse.isEmpty()) verse = "1";
            var base = fonts.base(node);
            base = base.withColor(NoteColors.color(node, base.argb()));
            var words = new StyledText.Builder();
            String syllabic = "";
            Extension extension = Extension.NONE;
            int connectionColor = base.argb();
            boolean musicalElision = false;
            for (Element item : children(node, null)) {
                switch (item.getTagName()) {
                    case "text", "elision" -> {
                        String value = item.getTextContent();
                        if (item.getTagName().equals("elision") && value.isEmpty()) {
                            String name = item.getAttribute("smufl");
                            var glyph = name.startsWith("lyrics") ? SmuflGlyphs.find(name) : null;
                            if (glyph != null) {
                                value = Character.toString(glyph.code());
                                musicalElision = true;
                            } else value = "\u203f";
                        }
                        words.append(value, LyricFonts.MusicXml.run(item, base));
                    }
                    case "syllabic" -> syllabic = item.getTextContent().strip();
                    case "extend" -> {
                        extension = switch (item.getAttribute("type")) {
                            case "start" -> Extension.START;
                            case "continue" -> Extension.CONTINUE;
                            case "stop" -> Extension.STOP;
                            default -> Extension.START;
                        };
                        if (extension == Extension.START || extension == Extension.SINGLE)
                            connectionColor = NoteColors.color(item, connectionColor);
                    }
                }
            }
            String placement = node.getAttribute("placement");
            var coordinates = LabelPlacement.musicXml(node);
            double requestedY = (coordinates.staffY() == null ? 0 : coordinates.staffY()) + coordinates.y();
            boolean above = "above".equals(placement) || placement.isBlank() && requestedY < 0;
            var content = musicalElision ? words.buildLine().strip().musicXmlLyric() : words.build(PLAIN);
            result.add(new Lyric(verse, above, content, joins(syllabic), extension, Time.ZERO,
                    Position.musicXml(coordinates, above), DashStyle.DEFAULT, MelismaStyle.DEFAULT, connectionColor));
        }
        return result;
    }

    static List<Lyric> nativeScore(Element chord, LyricFonts.Native fonts) throws SAXException {
        List<Lyric> result = new ArrayList<>();
        for (Element node : children(chord, "Lyrics")) {
            if ("0".equals(Xml.text(node, "visible"))) continue;
            int verse = number(node, "no", 0) + 1;
            Time span = nativeSpan(node);
            boolean above = switch (Xml.text(node, "placement")) {
                case "above", "0" -> true;
                case "below", "1" -> false;
                default -> fonts.defaultAbove();
            };
            var base = fonts.base(node, verse);
            var content = NativeText.readLyric(node, base, PLAIN, fonts.musicSize(node, verse)).nativeScope(fonts.scope(node, verse));
            result.add(new Lyric(Integer.toString(verse), above, content,
                    joins(Xml.text(node, "syllabic")), span.numerator() > 0 ? Extension.TIMED : Extension.NONE, span,
                    fonts.position(node, above, verse), fonts.dash(), fonts.melisma(), base.argb()));
        }
        return result;
    }

    private static Time nativeSpan(Element node) throws SAXException {
        String fraction = Xml.text(node, "ticks_f");
        if (!fraction.isEmpty()) return MuseScore.fraction(fraction);
        String ticks = Xml.text(node, "ticks");
        if (ticks.isEmpty()) return Time.ZERO;
        String version = node.getOwnerDocument().getDocumentElement().getAttribute("version");
        double format;
        try {
            format = Double.parseDouble(version);
        } catch (NumberFormatException ignored) {
            return Time.ZERO;
        }
        // Before 4.60, lyrics stored integer ticks on the native fixed 480-quarter grid.
        return format < 4.60 ? new Time(Long.parseLong(ticks), 480) : Time.ZERO;
    }

    private static boolean joins(String syllabic) {
        return syllabic.equals("begin") || syllabic.equals("middle");
    }
}

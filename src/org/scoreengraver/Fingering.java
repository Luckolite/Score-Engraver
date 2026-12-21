package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Expressions.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import org.scoreengraver.HorizontalLayout.Column;
import org.scoreengraver.StyledText.NativeScale.Scope;

/** Keep the fingering as readable text in the scene, then use its measured music signs for print. */
final class Fingering {
    private Fingering() {}

    enum Visibility {
        ALL, TAB, NONE;

        boolean shows(Element item) {
            return this == ALL || this == TAB && !stringStyle(item);
        }
    }

    static boolean stringStyle(Element item) {
        return NativeAnnotationStyle.canonical(Xml.text(item, "style")).equals("string_number");
    }

    private static final TextStyle STRING = new TextStyle(false, false, 1.6,
            new Enclosure(Enclosure.Shape.CIRCLE, .08, .1, 0));

    static void stringNumber(String text, String placement, Time time, List<Direction> out) {
        String value = stringValue(text);
        if (value.isEmpty()) return;
        boolean below = placement.equals("below") || placement.equals("down");
        out.add(new Direction(time, Mark.FINGERING, value, below, STRING));
    }

    private static String stringValue(String text) {
        String value = text.strip();
        if (value.length() == 1) {
            String number = stringCaption(value.charAt(0));
            if (number != null) return number;
        }
        return value;
    }

    static void musicXml(Element mark, Time time, List<Direction> out, int start) {
        String value = mark.getTextContent().strip();
        if (value.isEmpty()) return;
        String side = mark.getAttribute("placement");
        boolean lower = side.equals("below");
        if ("yes".equals(mark.getAttribute("alternate"))) value = "(" + value + ")";
        var style = TextMetrics.musicXmlStyle(mark, 1.65);
        var position = LabelPlacement.musicXml(mark);
        boolean explicit = style.hasExplicitAppearance() || mark.hasAttribute("font-size")
                || mark.hasAttribute("font-weight") || mark.hasAttribute("font-style");
        if ("yes".equals(mark.getAttribute("substitution"))) {
            // Substitutions refer to the previous finger on this note, never
            // one on a different chord member or a grace at the same beat.
            for (int i = out.size() - 1; i >= start; i--) {
                Direction before = out.get(i);
                if (before.mark() != Mark.FINGERING || before.style().enclosure().visible()
                        || !side.isBlank() && before.below() != lower) continue;
                lower = before.below();
                String arc = lower ? "‿" : "⁀";
                var anchor = before.placement().equals(LabelPlacement.AUTO) ? position : before.placement();
                if (explicit || !before.content().runs().isEmpty()) {
                    var words = new StyledText.Builder();
                    if (before.content().runs().isEmpty()) words.append(before.value(), before.style().withSize(1.65));
                    else for (var run : before.content().runs()) words.append(run.text(), run.style());
                    words.append(arc + value, style);
                    out.set(i, positioned(new Direction(time, Mark.FINGERING, words.buildLine(), lower, style, -1, null), anchor));
                } else out.set(i, positioned(new Direction(time, Mark.FINGERING, before.value() + arc + value, lower), anchor));
                return;
            }
            value = "-" + value;
        }
        if (explicit) {
            var content = new StyledText(value, List.of(new StyledText.Run(value, style)));
            out.add(positioned(new Direction(time, Mark.FINGERING, content, lower, style, -1, null), position));
        } else out.add(positioned(new Direction(time, Mark.FINGERING, value, lower), position));
    }

    static void nativeItem(Element item, String raw, Time time, String placement, Element defaults, List<Direction> out) {
        boolean stringNumber = stringStyle(item);
        String kind = NativeAnnotationStyle.canonical(Xml.text(item, "style"));
        boolean left = kind.equals("guitar_fingering_lh");
        boolean right = kind.equals("guitar_fingering_rh");
        boolean hammer = kind.equals("hammer_on_pull_off");
        boolean guitar = left || right || hammer;
        if (!kind.isBlank() && !kind.equals("fingering") && !stringNumber && !guitar) {
            nativeStyled(item, time, defaults, out);
            return;
        }
        Mark mark = left ? Mark.LEFT_GUITAR_FINGERING : right ? Mark.RIGHT_GUITAR_FINGERING
                : hammer ? Mark.GUITAR_HAMMER_FINGERING : Mark.FINGERING;
        String prefix = stringNumber ? "stringNumber" : left ? "lhGuitarFingering" : right ? "rhGuitarFingering"
                : hammer ? "hammerOnPullOffTapping" : "fingering";
        Scope scope = NativeTextSizing.scope(defaults, prefix, Scope.STAFF);
        scope = NativeTextSizing.localNoteScope(item, scope, Scope.STAFF);
        var base = stringNumber ? STRING : guitar ? new TextStyle(false, right, 1.6) : TextStyle.standard(Mark.FINGERING);
        if (stringNumber && !item.getOwnerDocument().getDocumentElement().getAttribute("version").isBlank())
            base = base.withEnclosure(base.enclosure().withPadding(.2).withNativeGeometry());
        var inherited = base;
        boolean authored = guitar || scope != Scope.STAFF;
        if (defaults != null) {
            String font = prefix + "Font";
            String face = Xml.text(defaults, font + "Face");
            double size = Xml.decimal(defaults, font + "Size", 8);
            int flags = Xml.number(defaults, font + "Style", 0);
            authored |= !face.isBlank() && !face.equals("Edwin") || size != 8 || flags != 0
                    || NoteColors.nativeColor(defaults, prefix + "Color", NoteColors.BLACK) != NoteColors.BLACK;
            if (authored) inherited = NativeText.font(defaults, font, base.withSize(1.6), false);
            if (stringNumber || guitar)
                inherited = inherited.withEnclosure(Enclosure.nativeFrame(defaults, prefix + "Frame", inherited.enclosure()));
        }
        if (authored && defaults == null) inherited = base.withSize(1.6);
        var style = NativeText.font(item, "", inherited, false);
        var root = item.getOwnerDocument().getDocumentElement();
        boolean modern = root.getAttribute("version").startsWith("4.") && !Xml.text(root, "programVersion").isEmpty();
        var content = stringNumber ? new StyledText(stringValue(raw))
                : modern ? NativeText.readAnnotation(item, style, true) : NativeText.read(item, "text", style, inherited);
        if (modern && !stringNumber) {
            content = NativeText.musicSize(content.nativeMusic(false), defaults, prefix, 8, 10);
            authored |= content.hasNativeMusic();
        }
        if (content.value().isBlank()) return;
        boolean lower = placement.equals("below") || placement.equals("down");
        var position = hammer ? LabelPlacement.nativeHammerFinger(item, defaults, prefix)
                : guitar ? LabelPlacement.nativeGuitarFinger(item, defaults, prefix, left) : LabelPlacement.nativeItem(item);
        if (stringNumber || guitar) {
            style = style.withEnclosure(Enclosure.nativeFrame(item, "frame", style.enclosure()));
            authored |= !style.equals(base);
        }
        if (content.runs().isEmpty() && authored)
            content = new StyledText(content.value(), List.of(new StyledText.Run(content.value(), style)));
        content = content.nativeScope(scope);
        if (content.runs().isEmpty() && !stringNumber)
            out.add(positioned(new Direction(time, Mark.FINGERING, content.value(), lower), position));
        else out.add(positioned(new Direction(time, mark, content, lower, style, -1, null), position));
    }

    private static void nativeStyled(Element item, Time time, Element defaults, List<Direction> out) {
        var named = NativeAnnotationStyle.named(item);
        var style = named.appearance();
        if (defaults != null)
            style = NativeText.font(defaults, named.prefix() + "Font", style, false)
                    .withEnclosure(Enclosure.nativeFrame(defaults, named.prefix() + "Frame", style.enclosure()));
        style = Enclosure.nativeItem(item, style);
        var root = item.getOwnerDocument().getDocumentElement();
        boolean modern = root.getAttribute("version").startsWith("4.") && !Xml.text(root, "programVersion").isEmpty();
        var content = NativeText.readAnnotation(item, style, modern);
        if (content.value().isBlank()) return;
        var scope = named.scope(defaults, Scope.STAFF);
        content = content.nativeScope(NativeTextSizing.localNoteScope(item, scope, Scope.STAFF));
        if (modern) content = NativeText.musicSize(content.nativeMusic(false), defaults, named.prefix(), named.musicPoints(), 10);
        if (content.runs().isEmpty())
            content = content.withRuns(List.of(new StyledText.Run(content.value(), style)));
        var direction = new Direction(time, Mark.STYLED_FINGERING, content, false, style, -1, null);
        out.add(direction.positioned(LabelPlacement.nativeStyledFinger(item, defaults, named)));
    }

    private static Direction positioned(Direction d, LabelPlacement position) {
        return position.equals(LabelPlacement.AUTO) ? d : d.positioned(position);
    }

    // Optical bounds in thousandths of an em, measured from the glyph origin.
    private record Sign(String name, char text, int code, int left, int right, int top, int bottom) {}
    private static final Sign[] SIGNS = {
        new Sign("0", '0', 0xed10, 20, 235, 251, -1),
        new Sign("1", '1', 0xed11, 20, 137, 254, 0),
        new Sign("2", '2', 0xed12, 20, 222, 253, -3),
        new Sign("3", '3', 0xed13, 20, 205, 252, 0),
        new Sign("4", '4', 0xed14, 20, 216, 253, 1),
        new Sign("5", '5', 0xed15, 20, 205, 258, 0),
        new Sign("TUpper", 'T', 0xed16, 20, 226, 250, 0),
        new Sign("PLower", 'p', 0xed17, -54, 272, 257, -153),
        new Sign("TLower", 't', 0xed18, 0, 151, 371, -7),
        new Sign("ILower", 'i', 0xed19, -13, 164, 385, -7),
        new Sign("MLower", 'm', 0xed1a, -8, 415, 257, -4),
        new Sign("ALower", 'a', 0xed1b, 0, 267, 258, -5),
        new Sign("CLower", 'c', 0xed1c, 0, 222, 261, -7),
        new Sign("XLower", 'x', 0xed1d, 0, 285, 262, -8),
        new Sign("ELower", 'e', 0xed1e, 0, 200, 261, -7),
        new Sign("OLower", 'o', 0xed1f, 0, 231, 261, -7),
        new Sign("SubstitutionAbove", '⁀', 0xed20, 0, 280, 365, 275),
        new Sign("SubstitutionBelow", '‿', 0xed21, 0, 280, -25, -115),
        new Sign("SubstitutionDash", '-', 0xed22, 0, 198, 142, 110),
        new Sign("MultipleNotes", '\0', 0xed23, 0, 158, 274, 0),
        new Sign("6", '6', 0xed24, 20, 216, 250, 0),
        new Sign("7", '7', 0xed25, 20, 217, 245, 0),
        new Sign("8", '8', 0xed26, 20, 212, 251, 0),
        new Sign("9", '9', 0xed27, 20, 216, 250, 0),
        new Sign("LeftParenthesis", '(', 0xed28, 1, 98, 274, -21),
        new Sign("RightParenthesis", ')', 0xed29, -9, 88, 272, -24),
        new Sign("LeftBracket", '[', 0xed2a, 0, 79, 269, -20),
        new Sign("RightBracket", ']', 0xed2b, -11, 68, 269, -20),
        new Sign("SeparatorMiddleDot", '·', 0xed2c, 23, 129, 175, 69),
        new Sign("SeparatorMiddleDotWhite", '◦', 0xed2d, 23, 129, 175, 69),
        new Sign("SeparatorSlash", '/', 0xed2e, 0, 162, 306, -66),
        new Sign("0Italic", '0', 0xed80, 10, 217, 244, -5),
        new Sign("1Italic", '1', 0xed81, 17, 176, 242, 0),
        new Sign("2Italic", '2', 0xed82, 17, 224, 244, -4),
        new Sign("3Italic", '3', 0xed83, 17, 209, 244, -5),
        new Sign("4Italic", '4', 0xed84, 17, 213, 242, 0),
        new Sign("5Italic", '5', 0xed85, 17, 223, 242, -5),
        new Sign("6Italic", '6', 0xed86, 17, 214, 244, -5),
        new Sign("7Italic", '7', 0xed87, 20, 216, 242, -3),
        new Sign("8Italic", '8', 0xed88, 17, 220, 244, -5),
        new Sign("9Italic", '9', 0xed89, 17, 214, 244, -5),
        new Sign("LeftParenthesisItalic", '(', 0xed8a, 0, 128, 274, -21),
        new Sign("RightParenthesisItalic", ')', 0xed8b, -29, 98, 272, -24),
        new Sign("LeftBracketItalic", '[', 0xed8c, 0, 127, 269, -20),
        new Sign("RightBracketItalic", ']', 0xed8d, -21, 108, 269, -20),
        new Sign("QLower", 'q', 0xed8e, 0, 249, 258, -138),
        new Sign("SLower", 's', 0xed8f, 0, 210, 262, -7)
    };
    private static final double SIZE = 4.5, UNIT = SIZE / 1000;
    private static final String CHARACTERS;
    private static final Sign[] BY_CODE = new Sign[0xed90 - 0xed10];
    static {
        var chars = new StringBuilder();
        for (Sign sign : SIGNS) {
            chars.append(sign.text);
            BY_CODE[sign.code - 0xed10] = sign;
        }
        CHARACTERS = chars.toString();
    }

    // A native score can also name these signs explicitly inside rich text
    // or attach a single symbol to a note. Reuse the same measured bounds.
    static void register(Map<String, InstrumentDirection.Symbol> target) {
        for (Sign sign : SIGNS)
            target.put("fingering" + sign.name, new InstrumentDirection.Symbol(sign.code,
                    (sign.right - sign.left) / 250.0, (sign.top - sign.bottom) / 250.0,
                    -sign.bottom / 250.0, sign.left / 250.0));
        for (int string = 0; string <= 13; string++) {
            int code = string < 10 ? 0xe833 + string : 0xe84a + string - 10;
            target.put("guitarString" + string, new InstrumentDirection.Symbol(code, 2.17, 2.16, 0, string == 13 ? .028 : 0));
        }
    }

    private static String stringCaption(int code) {
        if (code >= 0xe833 && code <= 0xe83c) return Integer.toString(code - 0xe833);
        if (code >= 0xe84a && code <= 0xe84d) return Integer.toString(code - 0xe84a + 10);
        return null;
    }

    static String caption(int code) {
        int index = code - 0xed10;
        if (index < 0 || index >= BY_CODE.length || BY_CODE[index] == null) return stringCaption(code);
        char text = BY_CODE[index].text;
        return text == '\0' ? "multiple notes" : Character.toString(text);
    }

    private record Part(Sign sign, double x) {}
    private record Run(List<Part> parts, double width, double ascent, double descent) {}

    private static Run shape(String text) {
        // Preserve searchable PDF text for ordinary numeric fingerings.
        if (text.isEmpty() || text.chars().allMatch(Character::isDigit)) return null;
        var parts = new ArrayList<Part>();
        double right = 0, top = 0, bottom = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int index = CHARACTERS.indexOf(c);
            Sign sign = index < 0 ? null : SIGNS[index];
            if (sign == null) return null;
            boolean arc = c == '⁀' || c == '‿';
            if (arc && (i == 0 || i + 1 == text.length())) return null;
            double x = arc ? right - sign.right * UNIT / 2 - .02 : right - sign.left * UNIT;
            parts.add(new Part(sign, x));
            right = arc ? right + .12 : x + sign.right * UNIT + .16;
            top = Math.max(top, sign.top * UNIT);
            bottom = Math.max(bottom, -sign.bottom * UNIT);
        }
        return new Run(parts, right - .16, top, bottom);
    }

    private static Run measure(Direction d) {
        if (Metronome.contains(d.value())) {
            double width = 0;
            for (int i = 0; i < d.value().length(); i++) {
                var sign = InstrumentDirection.glyph(d.value().charAt(i));
                width += sign == null ? .92 : (sign.width() + 2 * Math.max(0, sign.left())) * Metronome.SIZE / 4;
            }
            return new Run(List.of(), width, Math.max(1.25, Metronome.ascent(d.value())),
                    Math.max(.23, InstrumentDirection.descent(d.value())));
        }
        if (d.content().runs().isEmpty() && !d.style().hasExplicitAppearance()) {
            Run run = shape(d.value());
            if (run != null) return run;
        }
        return null;
    }

    /** Optical text geometry shared by side placement, spacing and collision ranges. */
    private record TextGeometry(double width, double rise, double drop, double inset, double margin) {}

    private static TextGeometry guitarGeometry(StyledText text, TextStyle style) {
        if (style.enclosure().visible()) {
            var frame = TextFrame.measure(text, style);
            double margin = style.enclosure().stroke() / 2;
            return new TextGeometry(frame.width(), frame.ascent() + margin, frame.height() - frame.ascent() + margin,
                    0, margin);
        }
        if (NativeFrameMetrics.supports(text, style)) {
            var metrics = NativeFrameMetrics.measure(text, style.size());
            double advance = text.width(style.size(), TextMetrics::lyricEms);
            return new TextGeometry(metrics.width(), metrics.rise(), metrics.drop(), (advance - metrics.width()) / 2, 0);
        }
        var bounds = TextMetrics.inkBounds(text, style.size());
        return new TextGeometry(text.width(style.size(), TextMetrics::instrumentEms), bounds.rise(), bounds.drop(), 0, 0);
    }

    static Range guitarRange(Label label) {
        var geometry = guitarGeometry(label.content(), label.style());
        double x = label.x() + geometry.inset();
        return new Range(x - geometry.margin(), x + geometry.width() + geometry.margin(),
                label.y() - geometry.rise(), label.y() + geometry.drop());
    }

    record Side(Direction direction, double x, double baseline, double left, double right) {
        Label label(double column, double top) {
            return new Label(direction.mark(), direction.content(), column + x, top + baseline, direction.style());
        }
    }

    private record SideTarget(Direction direction, TextGeometry geometry, double noteLeft, double baseline) {}

    static boolean sideAttached(Mark mark) { return mark == Mark.LEFT_GUITAR_FINGERING || mark == Mark.GUITAR_HAMMER_FINGERING || mark == Mark.STYLED_FINGERING; }

    static boolean hasSide(Bar bar) {
        return bar.directions().stream().anyMatch(direction -> sideAttached(direction.mark()));
    }

    static List<Side> sidePlan(Bar bar, List<Chord> chords, Column column, double staffScale, double spaceMm) {
        var obstacles = new ArrayList<Range>();
        var targets = new ArrayList<SideTarget>();
        for (Chord chord : chords) {
            if (!new Column(chord.event()).equals(column)) continue;
            for (Chord.Head head : chord.heads()) {
                Event note = bar.events().get(head.index());
                if (!note.visible() || note.step() == null) continue;
                var placement = note.style().placement();
                double headScale = note.headScale();
                double origin = chord.origin(0) + placement.headX();
                double x = origin + head.offset();
                double y = head.y() + chord.event().style().placement().chord().y() + placement.headY();
                double radius = bar.tab() ? new TabNumber(0, 0, note.style().fret() == null ? 0 : note.style().fret().number(),
                        note.style().parentheses().present(), bar.tabStyle(), note.style().head() == Notehead.CROSS, headScale).halfWidth()
                        : note.inkHeadRadius() * headScale;
                double noteLeft = x - radius;
                obstacles.add(new Range(noteLeft, x + radius, y - .55 * headScale, y + .55 * headScale));
                if (head.accidental() != 0) {
                    var sign = note.sign();
                    double signX = origin + chord.left() + head.accidental() + sign.offset().x();
                    double signY = y + sign.offset().y();
                    obstacles.add(new Range(signX, signX + sign.width(AccidentalSpacing.of(note)) * headScale,
                            signY - sign.inkReach(-1) * headScale, signY + sign.inkReach(1) * headScale));
                }
                for (Direction source : bar.directions()) {
                    if (!sideAttached(source.mark()) || source.eventIndex() != head.index()) continue;
                    var direction = NativeTextSizing.atStaff(source, staffScale, spaceMm);
                    var geometry = guitarGeometry(direction.content(), direction.style());
                    boolean centered = source.mark() == Mark.LEFT_GUITAR_FINGERING;
                    double inset = centered ? (geometry.rise() - geometry.drop()) / 2
                            : direction.placement().verticalInset(geometry.rise(), geometry.drop());
                    double baseline = y + direction.placement().y() + inset;
                    targets.add(new SideTarget(direction, geometry, noteLeft, baseline));
                }
            }
        }
        // Upper fingers take the nearest lane. Subsequent fingers whose optical
        // extents overlap move left without disturbing unaffected noteheads.
        targets.sort(Comparator.comparingDouble(SideTarget::baseline));
        var placed = new ArrayList<Side>();
        for (SideTarget target : targets) {
            var g = target.geometry();
            double top = target.baseline() - g.rise(), bottom = target.baseline() + g.drop();
            double edge = target.noteLeft();
            if (target.direction().mark() == Mark.GUITAR_HAMMER_FINGERING) {
                // Native hammer/pull-off/tap labels have a note-relative baseline
                // and center on the left edge of the written head or fret.
                double x = edge + target.direction().placement().x() - g.width() / 2 - g.inset();
                double left = x + g.inset() - g.margin();
                placed.add(new Side(target.direction(), x, target.baseline(), left, left + g.width() + 2 * g.margin()));
                obstacles.add(new Range(left, left + g.width() + 2 * g.margin(), top, bottom));
                continue;
            }
            if (target.direction().mark() == Mark.STYLED_FINGERING) {
                var position = target.direction().placement();
                double x = position.left(edge, edge, Double.NaN, g.width(), Align.LEFT) - g.inset();
                double left = x + g.inset() - g.margin();
                double right = left + g.width() + 2 * g.margin();
                placed.add(new Side(target.direction(), x, target.baseline(), left, right));
                obstacles.add(new Range(left, right, top, bottom));
                continue;
            }
            if (target.direction().placement().automatic())
                for (Range obstacle : obstacles)
                    if (obstacle.top() < bottom && obstacle.bottom() > top) edge = Math.min(edge, obstacle.left());
            double right = edge + target.direction().placement().x() - g.margin();
            double x = right - g.width() - g.inset();
            double left = x + g.inset() - g.margin();
            placed.add(new Side(target.direction(), x, target.baseline(), left, left + g.width() + 2 * g.margin()));
            obstacles.add(new Range(left, right + g.margin(), top, bottom));
        }
        return placed;
    }

    static void placeRight(List<Ink> ink, MarkRows rows, Direction d, double center, double measureStart, double right) {
        var g = guitarGeometry(d.content(), d.style());
        var position = d.placement();
        double x = position.left(center - g.width() / 2, center, measureStart, g.width(), Align.CENTER);
        x = Math.max(1, Math.min(x, right - g.width()));
        double y = rows.reserve(x - g.margin(), x + g.width() + g.margin(), 0, d.below(), g.rise(), g.drop(),
                position, position.minimumDistance(.5));
        ink.add(new Label(d.mark(), d.content(), x - g.inset(), y, d.style()));
    }

    static void place(List<Ink> ink, MarkRows rows, Direction d, double center, double measureStart, double right) {
        double width, ascent, descent, padding = 0, radius = 0;
        if (d.content().hasNativeMusic() && !d.style().enclosure().visible()) {
            var geometry = guitarGeometry(d.content(), d.style());
            width = geometry.width();
            ascent = geometry.rise();
            descent = geometry.drop();
        } else if (d.style().enclosure().visible() || !d.content().runs().isEmpty() || d.style().hasExplicitAppearance()) {
            var frame = TextFrame.measure(d.content(), d.style());
            width = frame.width();
            radius = d.style().enclosure().stroke() / 2;
            ascent = radius + frame.ascent();
            descent = radius + frame.height() - frame.ascent();
        } else {
            Run run = measure(d);
            if (run == null) {
                width = .92 * d.value().length();
                ascent = 1.25;
                descent = .23;
            } else {
                width = run.width;
                ascent = run.ascent;
                descent = run.descent;
                padding = .25;
            }
        }
        double x = center - width / 2;
        var position = d.placement();
        if (!position.equals(LabelPlacement.AUTO))
            x = Math.max(1, Math.min(position.left(x, center, measureStart, width, Align.CENTER), right - width));
        double y = rows.reserve(x - radius, x + width + radius, padding, d.below(), ascent, descent, position);
        ink.add(new Label(Mark.FINGERING, d.content(), x, y, d.style()));
    }

    static boolean draw(Drawing drawing, String text, double x, double y) {
        Run run = shape(text);
        if (run == null) return false;
        var type = new Drawing.Type(Drawing.Face.MUSIC, SIZE, false, false);
        for (Part part : run.parts)
            drawing.text(Character.toString(part.sign.code), x + part.x, y, Align.LEFT, type, false);
        return true;
    }
}

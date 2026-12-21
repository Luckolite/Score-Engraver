package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;
import static org.scoreengraver.Scene.*;

/** A horizontal frame or authored gap interrupts the staff without consuming a measure. */
public record HorizontalFrame(double width, double gapBefore, double gapAfter, boolean header,
                       Score.Break breakAfter, List<Label> labels, List<SystemLayout.FrameImage> images, Score.Break breakBefore, int sourceOrder, boolean interiorOnly) {
    public HorizontalFrame(double width, double gapBefore, double gapAfter, boolean header,
                           Score.Break breakAfter, List<Label> labels, List<SystemLayout.FrameImage> images,
                           Score.Break breakBefore, int sourceOrder) {
        this(width, gapBefore, gapAfter, header, breakAfter, labels, images, breakBefore, sourceOrder, false);
    }

    public HorizontalFrame(double width, double gapBefore, double gapAfter, boolean header,
                           Score.Break breakAfter, List<Label> labels, List<SystemLayout.FrameImage> images,
                           Score.Break breakBefore) {
        this(width, gapBefore, gapAfter, header, breakAfter, labels, images, breakBefore, -1);
    }
    public HorizontalFrame(double width, double gapBefore, double gapAfter, boolean header,
                           Score.Break breakAfter, List<Label> labels, List<SystemLayout.FrameImage> images) {
        this(width, gapBefore, gapAfter, header, breakAfter, labels, images, Score.Break.AUTO);
    }

    HorizontalFrame withSourcePosition(Score.Break boundary, int order) {
        return new HorizontalFrame(width, gapBefore, gapAfter, header, breakAfter, labels, images, boundary, order, interiorOnly);
    }

    HorizontalFrame withBreakAfter(Score.Break boundary) {
        return new HorizontalFrame(width, gapBefore, gapAfter, header, boundary, labels, images, breakBefore, sourceOrder, interiorOnly);
    }

    static HorizontalFrame measureDistance(double width) {
        return new HorizontalFrame(width, 0, 0, true, Score.Break.AUTO, List.of(), List.of(),
                Score.Break.AUTO, -1, true);
    }

    public record Label(StyledText content, double points, LabelPlacement position, Enclosure enclosure) {
        public Label(StyledText content, double points, LabelPlacement position) {
            this(content, points, position, Enclosure.NONE);
        }
    }

    public HorizontalFrame {
        if (!(gapBefore >= 0 && gapAfter >= 0 && Double.isFinite(width + gapBefore + gapAfter)))
            throw new IllegalArgumentException("Invalid horizontal frame dimensions");
        labels = List.copyOf(labels);
        images = List.copyOf(images);
    }

    double span() { return width + gapBefore + gapAfter; }

    static HorizontalFrame read(Element item, Element styles, RasterSources.Resolver resolver, Paper paper) {
        double width = decimal(item, "width", 5);
        double before = Math.max(0, decimal(item, "topGap", 0));
        double after = Math.max(0, decimal(item, "bottomGap", 0));
        var labels = new ArrayList<Label>();
        for (Element label : children(item, "Text")) {
            if (number(label, "visible", 1) == 0) continue;
            var font = new Score.TextStyle(false, false, 10).withFamilies(TextFonts.parse("Edwin"));
            String alignment = "left,top";
            double musicPoints = 10;
            var enclosure = Enclosure.NONE;
            var scope = StyledText.NativeScale.Scope.PHYSICAL;
            var dependent = StyledText.NativeScale.Scope.SCORE;
            for (Element style : children(styles, "Style")) {
                font = NativeText.font(style, "frameFont", font, true);
                alignment = text(style, "frameAlign", alignment);
                musicPoints = NativeText.musicPoints(style, "frameMusicalSymbolSize", musicPoints);
                enclosure = Enclosure.nativeFrame(style, "frameFrame", enclosure);
                if (has(style, "frameFontSpatiumDependent")) scope = NativeTextSizing.scope(style, "frame", dependent);
            }
            font = NativeText.font(label, "", font, true);
            musicPoints = NativeText.musicPoints(label, "musicSymbolSize", musicPoints);
            scope = NativeTextSizing.localScope(label, scope, dependent);
            enclosure = Enclosure.nativeFrame(label, "frame", enclosure);
            for (Element content : children(label, "text")) {
                StyledText words = NativeText.credit(content, font, musicPoints).nativeScope(scope);
                if (!words.value().isBlank())
                    labels.add(new Label(words, font.size(), LabelPlacement.nativeItem(label, alignment), enclosure));
            }
        }
        var images = new ArrayList<SystemLayout.FrameImage>();
        for (Element image : children(item, "Image")) {
            var mark = RasterMark.nativeItem(image, resolver, paper);
            if (mark == null) continue;
            var position = LabelPlacement.nativeItem(image);
            images.add(new SystemLayout.FrameImage(mark, position.x(), position.y()));
        }
        Score.Break afterBreak = Score.Break.AUTO;
        for (Element br : children(item, "LayoutBreak")) {
            afterBreak = afterBreak.combine(switch (text(br, "subtype")) {
                case "page" -> Score.Break.PAGE;
                case "nobreak" -> Score.Break.KEEP;
                default -> Score.Break.SYSTEM;
            });
        }
        return new HorizontalFrame(width, before, after, number(item, "createSystemHeader", 1) != 0,
                afterBreak, labels, images);
    }

    static double span(List<HorizontalFrame> frames) {
        double result = 0;
        for (HorizontalFrame frame : frames) result += frame.span();
        return result;
    }

    private record Row(StyledText content, double size, double rise, double depth, boolean optical) {
        static Row of(StyledText content, double fallback, boolean enclosed) {
            double size = content.height(fallback);
            var bounds = NativeFrameMetrics.richBounds(content, size);
            if (bounds == null && enclosed) {
                var measured = NativeFrameMetrics.measure(content, size);
                bounds = new TextMetrics.InkBounds(measured.rise(), measured.drop());
            }
            return bounds == null ? new Row(content, size, .91 * size, 1.15 * size, false)
                    : new Row(content, size, bounds.rise(), Math.max(1.15 * size, bounds.rise() + bounds.drop()), true);
        }
    }

    private static List<Row> rows(Label label) {
        return label.content.lines().stream().filter(line -> !line.value().isBlank())
                .map(line -> Row.of(line, label.points, label.enclosure.visible())).collect(JavaCompat.immutableList());
    }

    private static double units(Label label, Paper paper) {
        double space = label.content.nativeScale().scope() == StyledText.NativeScale.Scope.SCORE
                ? TextMetrics.NATIVE_REFERENCE_SPACE_MM : paper.spaceMm();
        return 25.4 / (72 * space);
    }

    /** Natural content height for horizontal children of an auto-sized vertical frame. */
    double naturalHeight(Paper paper) {
        double height = 0;
        for (Label label : labels) {
            var rows = rows(label);
            if (label.enclosure.visible() && !rows.isEmpty()) {
                double room = width > 0 ? width - 2 * textInset(width) : Double.POSITIVE_INFINITY;
                var block = framed(label, rows, paper, room, Double.POSITIVE_INFINITY);
                height += block.frame.bottom() - block.frame.top() + Math.max(0, label.position.y());
                continue;
            }
            double widest = rows.stream().mapToDouble(row -> row.content.width(label.points)).max().orElse(0);
            double units = units(label, paper);
            double available = rows.stream().anyMatch(Row::optical) ? width - 2 * textInset(width) : width;
            double scale = available > 0 && widest > 0 ? Math.min(units, available / widest) : units;
            double block = rows.stream().mapToDouble(row -> row.depth * scale).sum();
            height += block + Math.max(0, label.position.y());
        }
        for (var placed : images) {
            var image = placed.image();
            double scale = width > 0 ? Math.min(1, width / image.width()) : 1;
            height = Math.max(height, image.height() * scale + Math.max(0, placed.y()));
        }
        return height;
    }

    private static double textInset(double room) { return room > 0 ? Math.min(.14, room / 4) : 0; }

    private record FramedRows(List<Caption> captions, PageFrame frame) {}

    private static FramedRows framed(Label label, List<Row> rows, Paper paper, double room, double height) {
        var align = label.position.align() == null ? Align.LEFT : label.position.align();
        var enclosure = label.enclosure;
        double strokeScale = label.content.nativeScale().scope() == StyledText.NativeScale.Scope.SCORE
                ? 1 : TextMetrics.NATIVE_REFERENCE_SPACE_MM / paper.spaceMm();
        var unit = frameRows(rows, align, 1, enclosure.withPadding(0).withStroke(0), strokeScale);
        double border = 2 * enclosure.padding() + enclosure.stroke() * (1 + strokeScale);
        double wanted = Math.min(room, height);
        if (border > wanted / 2) {
            double ratio = wanted / (2 * border);
            enclosure = enclosure.withPadding(enclosure.padding() * ratio).withStroke(enclosure.stroke() * ratio).scaleRadius(ratio);
            border *= ratio;
        }
        double scale = Math.min(units(label, paper), Math.min((room - border) / unit.frame.width(),
                (height - border) / unit.frame.height()));
        return frameRows(rows, align, scale, enclosure, strokeScale);
    }

    private static FramedRows frameRows(List<Row> rows, Align align, double scale, Enclosure enclosure, double strokeScale) {
        var captions = new ArrayList<Caption>();
        double y = 0;
        for (var row : rows) {
            captions.add(new Caption(Credits.Role.HORIZONTAL_FRAME, row.content.scaled(scale), 0,
                    y + row.rise * scale, row.size * scale, align));
            y += row.depth * scale;
        }
        return new FramedRows(captions, PageTextFrame.around(captions, enclosure, strokeScale));
    }

    private double drawFramed(List<Ink> ink, Label label, List<Row> rows, Paper paper,
                              double left, double top, double bottom, double cursor,
                              double labelLeft, double labelRight, boolean inline) {
        var block = framed(label, rows, paper, labelRight - labelLeft, inline ? Double.POSITIVE_INFINITY : bottom - top);
        var frame = block.frame;
        var align = block.captions.get(0).align();
        double x = switch (align) {
            case LEFT -> left;
            case CENTER -> left + width / 2;
            case RIGHT -> left + width;
        };
        x = Math.max(labelLeft - frame.left(), Math.min(x + label.position.x(), labelRight - frame.right()));
        var last = block.captions.get(block.captions.size() - 1);
        double textBottom = last.y() + NativeFrameMetrics.measure(last.content(), last.size()).drop();
        double textTop = block.captions.get(0).y() - NativeFrameMetrics.measure(
                block.captions.get(0).content(), block.captions.get(0).size()).rise();
        double y = switch (label.position.vertical()) {
            case MIDDLE -> (top + bottom - textBottom - textTop) / 2;
            case BOTTOM -> bottom - textBottom;
            default -> cursor;
        };
        y += label.position.y();
        if (inline) y = Math.max(top - textTop, Math.min(y, bottom - textBottom));
        else y = Math.max(top - frame.top(), Math.min(y, bottom - frame.bottom()));
        ink.add(StaffShift.shift(frame, x, y));
        for (var caption : block.captions) ink.add(StaffShift.shift(caption, x, y));
        return Math.max(y + textBottom, y + frame.bottom());
    }

    // Zero and negative widths intentionally place overlays without reserving music space.
    // Other frames use their authored interval, constrained by the enclosing page or box.
    void draw(List<Ink> ink, double left, double top, double bottom, Paper paper,
              double availableLeft, double availableRight) {
        draw(ink, left, top, bottom, paper, availableLeft, availableRight, false);
    }

    void draw(List<Ink> ink, double left, double top, double bottom, Paper paper,
              double availableLeft, double availableRight, boolean inline) {
        if (bottom <= top || availableRight <= availableLeft) return;
        boolean overlay = width <= 0;
        double contentLeft = overlay ? availableLeft : Math.max(left, availableLeft);
        double contentRight = overlay ? availableRight : Math.min(left + width, availableRight);
        double room = contentRight - contentLeft;
        if (room <= 0) return;
        double cursor = top;
        for (Label label : labels) {
            var position = label.position;
            double points = label.points;
            var rows = rows(label);
            if (rows.isEmpty()) continue;
            double widest = rows.stream().mapToDouble(row -> row.content.width(points)).max().orElse(0);
            double height = rows.stream().mapToDouble(Row::depth).sum();
            boolean rich = rows.stream().anyMatch(Row::optical);
            double inset = !overlay && rich ? textInset(room) : 0;
            double labelLeft = contentLeft + inset, labelRight = contentRight - inset;
            if (label.enclosure.visible()) {
                cursor = drawFramed(ink, label, rows, paper, left, top, bottom, cursor, labelLeft, labelRight, inline);
                continue;
            }
            double scale = Math.min(units(label, paper), (labelRight - labelLeft) / widest);
            if (!rich) scale = Math.min(scale, (bottom - top) / height);
            double block = height * scale;
            double y = switch (position.vertical()) {
                case MIDDLE -> (top + bottom - block) / 2;
                case BOTTOM -> bottom - block;
                default -> cursor;
            };
            y = Math.max(top, Math.min(y + position.y(), bottom - block));
            Align align = position.align() == null ? Align.LEFT : position.align();
            for (Row row : rows) {
                double size = row.size * scale;
                double wide = row.content.width(points) * scale;
                double anchor = switch (align) {
                    case LEFT -> left;
                    case CENTER -> left + width / 2;
                    case RIGHT -> left + width;
                };
                anchor = switch (align) {
                    case LEFT -> Math.max(labelLeft, Math.min(anchor + position.x(), labelRight - wide));
                    case CENTER -> Math.max(labelLeft + wide / 2, Math.min(anchor + position.x(), labelRight - wide / 2));
                    case RIGHT -> Math.max(labelLeft + wide, Math.min(anchor + position.x(), labelRight));
                };
                ink.add(new Caption(Credits.Role.HORIZONTAL_FRAME, row.content.scaled(scale), anchor, y + row.rise * scale, size, align));
                y += row.depth * scale;
            }
            cursor = y;
        }
        for (var item : images) {
            var image = item.image();
            double scale = Math.min(1, Math.min(room / image.width(), (bottom - top) / image.height()));
            double wide = image.width() * scale, tall = image.height() * scale;
            double x = left + (item.x() == null ? 0 : item.x());
            double y = top + item.y();
            ink.add(new Raster(Math.max(contentLeft, Math.min(x, contentRight - wide)),
                    Math.max(top, Math.min(y, bottom - tall)), wide, tall, image.asset()));
        }
    }

    record Placement(List<HorizontalFrame> frames, double x) {
        void draw(List<Ink> ink, double top, double bottom, Paper paper, double availableLeft, double availableRight) {
            draw(ink, top, bottom, paper, availableLeft, availableRight, false);
        }
        void draw(List<Ink> ink, double top, double bottom, Paper paper, double availableLeft, double availableRight, boolean inline) {
            double left = x;
            for (HorizontalFrame frame : frames) {
                frame.draw(ink, left, top, bottom, paper, availableLeft, availableRight, inline);
                left += frame.span();
            }
        }
    }
}

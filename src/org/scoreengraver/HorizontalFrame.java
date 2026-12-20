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

    public record Label(StyledText content, double points, LabelPlacement position) {}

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
            for (Element style : children(styles, "Style")) {
                font = NativeText.font(style, "frameFont", font, true);
                alignment = text(style, "frameAlign", alignment);
            }
            font = NativeText.font(label, "", font, true);
            for (Element content : children(label, "text")) {
                StyledText words = NativeText.credit(content, font);
                if (!words.value().isBlank())
                    labels.add(new Label(words, font.size(), LabelPlacement.nativeItem(label, alignment)));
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

    /** Natural content height for horizontal children of an auto-sized vertical frame. */
    double naturalHeight(Paper paper) {
        double units = 25.4 / (72 * paper.spaceMm());
        double height = 0;
        for (Label label : labels) {
            var rows = label.content.lines().stream().filter(row -> !row.value().isBlank()).collect(JavaCompat.immutableList());
            double widest = rows.stream().mapToDouble(row -> row.width(label.points)).max().orElse(0);
            double scale = width > 0 && widest > 0 ? Math.min(units, width / widest) : units;
            double block = rows.stream().mapToDouble(row -> row.height(label.points) * 1.15 * scale).sum();
            height += block + Math.max(0, label.position.y());
        }
        for (var placed : images) {
            var image = placed.image();
            double scale = width > 0 ? Math.min(1, width / image.width()) : 1;
            height = Math.max(height, image.height() * scale + Math.max(0, placed.y()));
        }
        return height;
    }

    // Zero and negative widths intentionally place overlays without reserving music space.
    // Other frames use their authored interval, constrained by the enclosing page or box.
    void draw(List<Ink> ink, double left, double top, double bottom, Paper paper,
              double availableLeft, double availableRight) {
        if (bottom <= top || availableRight <= availableLeft) return;
        boolean overlay = width <= 0;
        double contentLeft = overlay ? availableLeft : Math.max(left, availableLeft);
        double contentRight = overlay ? availableRight : Math.min(left + width, availableRight);
        double room = contentRight - contentLeft;
        if (room <= 0) return;
        double units = 25.4 / (72 * paper.spaceMm());
        double cursor = top;
        for (Label label : labels) {
            var content = label.content;
            var position = label.position;
            double points = label.points;
            var rows = content.lines().stream().filter(row -> !row.value().isBlank()).collect(JavaCompat.immutableList());
            if (rows.isEmpty()) continue;
            double widest = rows.stream().mapToDouble(row -> row.width(points)).max().orElse(0);
            double height = rows.stream().mapToDouble(row -> row.height(points) * 1.15).sum();
            double scale = Math.min(units, Math.min(room / widest, (bottom - top) / height));
            double block = height * scale;
            double y = switch (position.vertical()) {
                case MIDDLE -> (top + bottom - block) / 2;
                case BOTTOM -> bottom - block;
                default -> cursor;
            };
            y = Math.max(top, Math.min(y + position.y(), bottom - block));
            Align align = position.align() == null ? Align.LEFT : position.align();
            for (StyledText row : rows) {
                double size = row.height(points) * scale;
                double wide = row.width(points) * scale;
                double anchor = switch (align) {
                    case LEFT -> left;
                    case CENTER -> left + width / 2;
                    case RIGHT -> left + width;
                };
                anchor = switch (align) {
                    case LEFT -> Math.max(contentLeft, Math.min(anchor + position.x(), contentRight - wide));
                    case CENTER -> Math.max(contentLeft + wide / 2, Math.min(anchor + position.x(), contentRight - wide / 2));
                    case RIGHT -> Math.max(contentLeft + wide, Math.min(anchor + position.x(), contentRight));
                };
                ink.add(new Caption(Credits.Role.SUBTITLE, row.scaled(scale), anchor, y + .91 * size, size, align));
                y += size * 1.15;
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
            double left = x;
            for (HorizontalFrame frame : frames) {
                frame.draw(ink, left, top, bottom, paper, availableLeft, availableRight);
                left += frame.span();
            }
        }
    }
}

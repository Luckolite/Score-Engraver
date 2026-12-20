package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;
import static org.scoreengraver.Scene.*;

/** A native frame interrupts the staff horizontally without consuming a musical measure. */
public record HorizontalFrame(double width, double gapBefore, double gapAfter, boolean header,
                       Score.Break breakAfter, List<Label> labels, List<SystemLayout.FrameImage> images) {
    public record Label(StyledText content, double points, LabelPlacement position) {}

    public HorizontalFrame {
        if (!(width >= 0 && gapBefore >= 0 && gapAfter >= 0 && Double.isFinite(width + gapBefore + gapAfter)))
            throw new IllegalArgumentException("Invalid horizontal frame dimensions");
        labels = List.copyOf(labels);
        images = List.copyOf(images);
    }

    double span() { return width + gapBefore + gapAfter; }

    static HorizontalFrame read(Element item, Element styles, RasterSources.Resolver resolver, Paper paper) {
        double width = Math.max(0, decimal(item, "width", 5));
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

    // Native frames begin at a staff interruption; their content is constrained
    // to the frame's own width, and scales with the printed size of the page.
    void draw(List<Ink> ink, double left, double top, double bottom, Paper paper) {
        if (width <= 0 || bottom <= top) return;
        double units = 25.4 / (72 * paper.spaceMm());
        double cursor = top;
        for (Label label : labels) {
            var content = label.content;
            var position = label.position;
            double points = label.points;
            var rows = content.lines().stream().filter(row -> !row.value().isBlank()).toList();
            if (rows.isEmpty()) continue;
            double widest = rows.stream().mapToDouble(row -> row.width(points)).max().orElse(0);
            double height = rows.stream().mapToDouble(row -> row.height(points) * 1.15).sum();
            double scale = Math.min(units, Math.min(width / widest, (bottom - top) / height));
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
                    case LEFT -> Math.max(left, Math.min(anchor + position.x(), left + width - wide));
                    case CENTER -> Math.max(left + wide / 2, Math.min(anchor + position.x(), left + width - wide / 2));
                    case RIGHT -> Math.max(left + wide, Math.min(anchor + position.x(), left + width));
                };
                ink.add(new Caption(Credits.Role.SUBTITLE, row.scaled(scale), anchor, y + .91 * size, size, align));
                y += size * 1.15;
            }
            cursor = y;
        }
        for (var item : images) {
            var image = item.image();
            double scale = Math.min(1, Math.min(width / image.width(), (bottom - top) / image.height()));
            double wide = image.width() * scale, tall = image.height() * scale;
            double x = left + (item.x() == null ? 0 : item.x());
            double y = top + item.y();
            ink.add(new Raster(Math.max(left, Math.min(x, left + width - wide)),
                    Math.max(top, Math.min(y, bottom - tall)), wide, tall, image.asset()));
        }
    }

    record Placement(List<HorizontalFrame> frames, double x) {
        void draw(List<Ink> ink, double top, double bottom, Paper paper) {
            double left = x;
            for (HorizontalFrame frame : frames) {
                frame.draw(ink, left, top, bottom, paper);
                left += frame.span();
            }
        }
    }
}

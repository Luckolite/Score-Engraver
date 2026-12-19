package org.scoreengraver;

import java.util.Base64;
import static org.scoreengraver.Scene.*;

public final class Svg {
    private Svg() {}

    public static String render(Scene scene, byte[] font) {
        var out = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 ");
        out.append(scene.width()).append(' ').append(scene.height()).append("'>")
                .append("<style>@font-face{font-family:music;src:url(data:font/otf;base64,")
                .append(Base64.getEncoder().encodeToString(font)).append(")}text{font-family:music}</style>")
                .append("<rect width='100%' height='100%' fill='white'/>");
        for (Ink op : scene.ink()) {
            if (op instanceof Glyph g) {
                out.append("<text x='").append(g.x()).append("' y='").append(g.y())
                        .append("' font-size='").append(4 * g.scale()).append("'>&#")
                        .append(g.code()).append(";</text>");
            } else if (op instanceof TabNumber t) {
                out.append("<text text-anchor='middle' style='font:1.48px sans-serif;paint-order:stroke;"
                        + "stroke:white;stroke-width:.28' x='").append(t.x()).append("' y='")
                        .append(t.y() + .53).append("'>").append(t.fret()).append("</text>");
            } else if (op instanceof Line l) {
                out.append("<path stroke='black' stroke-width='").append(l.thickness())
                        .append("' d='M").append(l.x()).append(' ').append(l.y())
                        .append('L').append(l.endX()).append(' ').append(l.endY()).append("'/>");
            } else if (op instanceof Curve c) {
                double dx = (c.endX() - c.x()) / 3;
                double dy = (c.endY() - c.y()) / 3;
                double left = c.y() + dy + c.lift(), right = c.endY() - dy + c.lift();
                out.append("<path class='").append(c.kind()).append("' d='M")
                        .append(c.x()).append(' ').append(c.y())
                        .append('C').append(c.x() + dx).append(' ').append(left).append(' ')
                        .append(c.endX() - dx).append(' ').append(right).append(' ')
                        .append(c.endX()).append(' ').append(c.endY())
                        .append('C').append(c.endX() - dx).append(' ').append(right + c.thickness()).append(' ')
                        .append(c.x() + dx).append(' ').append(left + c.thickness()).append(' ')
                        .append(c.x()).append(' ').append(c.y()).append("Z'/>");
            } else if (op instanceof Beam b) {
                out.append("<path d='M").append(b.x()).append(' ').append(b.y())
                        .append('L').append(b.endX()).append(' ').append(b.endY())
                        .append('v').append(b.thickness()).append('L').append(b.x()).append(' ')
                        .append(b.y() + b.thickness()).append("Z'/>");
            }
        }
        return out.append("</svg>").toString();
    }
}

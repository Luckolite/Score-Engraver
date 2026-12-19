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
            } else if (op instanceof Label l) {
                label(out, l);
            } else if (op instanceof TupletMark t) {
                double center = (t.left() + t.right()) / 2;
                if (t.bracket()) {
                    double gap = Integer.toString(t.actual()).length() * .65 + .25;
                    for (int side : new int[]{-1, 1}) {
                        double start = side < 0 ? t.left() : t.right();
                        out.append("<path stroke='black' stroke-width='.12' fill='none' d='M")
                                .append(start).append(' ').append(t.y() + (t.above() ? .65 : -.65))
                                .append('V').append(t.y()).append('H').append(center + side * gap).append("'/>");
                    }
                }
                out.append("<text text-anchor='middle' style='font:italic bold 1.85px serif' x='")
                        .append(center).append("' y='").append(t.y() + .58).append("'>")
                        .append(t.actual()).append("</text>");
            } else if (op instanceof Ottava o) {
                double line = o.x();
                if (!o.label().isEmpty()) {
                    label(out, new Label(Score.Mark.OCTAVE, o.label(), line, o.y() + .85));
                    line += o.label().length() * .95;
                }
                if (line < o.endX()) {
                    out.append("<path stroke='black' stroke-width='.12' stroke-dasharray='.85 .45' d='M")
                            .append(line).append(' ').append(o.y()).append('H').append(o.endX()).append("'/>");
                    if (o.end()) out.append("<path stroke='black' stroke-width='.12' d='M")
                            .append(o.endX()).append(' ').append(o.y()).append('v').append(o.below() ? -1 : 1)
                            .append("'/>");
                }
            } else if (op instanceof Hairpin h) {
                out.append("<path fill='none' stroke='black' stroke-width='.13' d='");
                for (int side : new int[]{1, -1})
                    out.append('M').append(h.x()).append(' ').append(h.y() + side * h.leftGap())
                            .append('L').append(h.endX()).append(' ').append(h.y() + side * h.rightGap());
                out.append("'/>");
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

    private static void label(StringBuilder out, Label label) {
        String value = label.value();
        int code = label.mark() == Score.Mark.DYNAMIC ? dynamic(value) : 0;
        String font = switch (label.mark()) {
            case DYNAMIC -> code == 0 ? "bold italic 2px serif" : "4px music";
            case REHEARSAL -> "bold 2.1px sans-serif";
            case TEMPO -> "bold 1.85px serif";
            default -> "italic 1.8px serif";
        };
        out.append("<text x='").append(label.x()).append("' y='").append(label.y())
                .append("' style='font:").append(font).append("'>");
        if (code != 0) out.append("&#").append(code).append(';');
        else {
            if (label.mark() == Score.Mark.TEMPO && value.charAt(0) >= 0xeca2 && value.charAt(0) <= 0xecab) {
                out.append("<tspan style='font:3px music'>&#").append((int) value.charAt(0)).append(";</tspan>");
                value = value.substring(1);
            }
            out.append(value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
        }
        out.append("</text>");
    }

    private static int dynamic(String value) {
        return switch (value) {
            case "p" -> 0xe520;
            case "f" -> 0xe522;
            case "ppp" -> 0xe52a;
            case "pp" -> 0xe52b;
            case "mp" -> 0xe52c;
            case "mf" -> 0xe52d;
            case "pf" -> 0xe52e;
            case "ff" -> 0xe52f;
            case "fff" -> 0xe530;
            case "ffff" -> 0xe531;
            default -> 0;
        };
    }
}

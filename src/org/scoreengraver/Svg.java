package org.scoreengraver;

import java.util.Base64;
import static org.scoreengraver.Scene.*;

public final class Svg {
    private Svg() {}

    public static String render(Scene scene, byte[] font) {
        return render(scene, font, 0);
    }

    public static String render(Scene scene, byte[] font, double spaceMm) {
        var out = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg'");
        if (spaceMm > 0)
            out.append(" width='").append(scene.width() * spaceMm).append("mm' height='")
                    .append(scene.height() * spaceMm).append("mm'");
        out.append(" viewBox='0 0 ");
        out.append(scene.width()).append(' ').append(scene.height()).append("'>")
                .append("<style>@font-face{font-family:music;src:url(data:font/otf;base64,")
                .append(Base64.getEncoder().encodeToString(font)).append(")}text{font-family:music}</style>")
                .append("<rect width='100%' height='100%' fill='white'/>");
        for (Ink op : scene.ink()) {
            if (op instanceof Glyph g) {
                out.append("<text x='").append(g.x()).append("' y='").append(g.y())
                        .append("' font-size='").append(4 * g.scale()).append("'>&#")
                        .append(g.code()).append(";</text>");
            } else if (op instanceof Caption c) {
                String anchor = switch (c.align()) {
                    case LEFT -> "start";
                    case CENTER -> "middle";
                    case RIGHT -> "end";
                };
                out.append("<text text-anchor='").append(anchor).append("' x='").append(c.x())
                        .append("' y='").append(c.y()).append("' style='font:")
                        .append(c.role() == Credits.Role.TITLE ? "bold " : c.role() == Credits.Role.MEASURE ? "italic " : "")
                        .append(c.size()).append("px serif'>").append(escape(c.text())).append("</text>");
            } else if (op instanceof Label l) {
                label(out, l);
            } else if (op instanceof Bracket b) {
                bracket(out, b);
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
            } else if (op instanceof MultiRest r) {
                multiRest(out, r);
            } else if (op instanceof Arpeggio a) {
                arpeggio(out, a);
            } else if (op instanceof Slide s) {
                out.append("<path class='Slide' stroke='black' stroke-width='.15' d='M")
                        .append(s.x()).append(' ').append(s.y()).append('L')
                        .append(s.endX()).append(' ').append(s.endY()).append("'/>");
            } else if (op instanceof Line l) {
                out.append("<path stroke='black' stroke-width='").append(l.thickness())
                        .append("' d='M").append(l.x()).append(' ').append(l.y())
                        .append('L').append(l.endX()).append(' ').append(l.endY()).append("'/>");
            } else if (op instanceof Curve c) {
                double dx = c.arm();
                double left = c.leftY() - c.thickness() / 2, right = c.rightY() - c.thickness() / 2;
                out.append("<path stroke='black' stroke-width='.045' stroke-linejoin='round' class='")
                        .append(c.kind()).append("' d='M")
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

    private static void multiRest(StringBuilder out, MultiRest r) {
        double center = (r.left() + r.right()) / 2, y = r.centerY();
        if (r.count() == 1) {
            out.append("<text font-size='4' x='").append(center - .56).append("' y='")
                    .append(y - 1).append("'>&#").append(0xe4e3).append(";</text>");
        } else {
            out.append("<path stroke='black' stroke-width='.72' d='M").append(r.left()).append(' ')
                    .append(y).append('H').append(r.right()).append("'/>");
            for (double x : new double[]{r.left(), r.right()})
                out.append("<path stroke='black' stroke-width='.15' d='M").append(x).append(' ')
                        .append(y - 1).append("v2'/>");
        }
        out.append("<text font-size='4' text-anchor='middle' x='").append(center).append("' y='")
                .append(y - 3.4).append("'>");
        for (char digit : Integer.toString(r.count()).toCharArray())
            out.append("&#").append(0xe080 + digit - '0').append(';');
        out.append("</text>");
    }

    private static void arpeggio(StringBuilder out, Arpeggio a) {
        double height = a.bottom() - a.top();
        int waves = Math.max(1, (int) Math.round(height / 1.05));
        double step = height / waves;
        out.append("<path class='Arpeggio' fill='none' stroke='black' stroke-width='.18' stroke-linecap='round' d='M")
                .append(a.x()).append(' ').append(a.top());
        for (int i = 0; i < waves; i++) {
            double y = a.top() + i * step;
            out.append('C').append(a.x() - .87).append(' ').append(y + step * .37).append(' ')
                    .append(a.x() + .87).append(' ').append(y + step * .63).append(' ')
                    .append(a.x()).append(' ').append(y + step);
        }
        out.append("'/>");
    }

    private static void label(StringBuilder out, Label label) {
        String value = label.value();
        int code = label.mark() == Score.Mark.DYNAMIC ? dynamic(value) : 0;
        String font = switch (label.mark()) {
            case DYNAMIC -> code == 0 ? "bold italic 2px serif" : "4px music";
            case FINGERING -> "1.65px serif";
            case ENDING -> "bold 1.8px serif";
            case HARMONY -> "2.15px sans-serif";
            case REHEARSAL -> "bold 2.3px serif";
            case TEMPO -> "bold 1.85px serif";
            case WORDS, SYSTEM_TEXT, EXPRESSION -> (label.style().italic() ? "italic " : "")
                    + (label.style().bold() ? "bold " : "") + label.style().size() + "px serif";
            default -> "italic 1.8px serif";
        };
        double x = label.x();
        if (label.mark() == Score.Mark.REHEARSAL) {
            double width = Expressions.rehearsalWidth(value);
            out.append("<rect fill='none' stroke='black' stroke-width='.13' x='").append(x)
                    .append("' y='").append(label.y() - 2.35).append("' width='").append(width)
                    .append("' height='3'/>");
            x += width / 2;
        }
        out.append("<text xml:space='preserve' ");
        if (label.mark() == Score.Mark.REHEARSAL) out.append("text-anchor='middle' ");
        out.append("x='").append(x).append("' y='").append(label.y())
                .append("' style='font:").append(font).append("'>");
        if (code != 0) out.append("&#").append(code).append(';');
        else {
            if (label.mark() == Score.Mark.TEMPO && value.charAt(0) >= 0xeca2 && value.charAt(0) <= 0xecab) {
                out.append("<tspan style='font:3px music'>&#").append((int) value.charAt(0)).append(";</tspan>");
                value = value.substring(1);
            }
            out.append(escape(value));
        }
        out.append("</text>");
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static void bracket(StringBuilder out, Bracket b) {
        double height = b.bottom() - b.top();
        out.append("<g transform='translate(").append(b.x()).append(' ').append(b.top()).append(")'>");
        if (b.join() == Score.Join.BRACE) {
            // Reflect a single tapered half at the staff group's midpoint.
            out.append("<g transform='scale(1 ").append(height / 2).append(")'>");
            for (int sign : new int[]{1, -1}) {
                out.append("<path transform='translate(0 1) scale(1 ").append(sign)
                        .append(")' d='M0 -1 C-1.95 -.72 .75 -.28 -1.6 0 L-1.23 0 ")
                        .append("C1.1 -.25 -1.25 -.73 0 -1Z'/>");
            }
            out.append("</g>");
        } else {
            boolean hooks = b.join() == Score.Join.BRACKET;
            out.append("<path fill='none' stroke='black' stroke-width='").append(hooks ? .46 : .13)
                    .append("' d='M0 0V").append(height).append("'/>");
            if (hooks) {
                out.append("<path d='M-.23 0Q.4 -.12 1.15 -.8Q.8 .05 .23 .4Z M-.23 ")
                        .append(height).append("q.63 .12 1.38 .8q-.35 -.85 -.92 -1.2Z'/>");
            }
        }
        out.append("</g>");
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

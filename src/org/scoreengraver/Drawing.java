package org.scoreengraver;

import static org.scoreengraver.Scene.*;

/** Expand notation into paths and text runs in staff spaces, with y increasing downwards. */
abstract class Drawing {
    enum Face { MUSIC, SERIF, SANS }
    record Type(Face face, double size, boolean bold, boolean italic) {
        Type(double size, boolean bold, boolean italic) { this(Face.SERIF, size, bold, italic); }
    }
    abstract void text(String value, double x, double y, Align align, Type type, boolean halo);
    abstract void begin(String tag, double stroke, boolean filled, boolean dashed);
    abstract void move(double x, double y);
    abstract void line(double x, double y);
    abstract void cubic(double ax, double ay, double bx, double by, double x, double y);
    abstract void close();
    abstract void end();

    private void segment(double x, double y, double x2, double y2, double stroke) {
        begin("", stroke, false, false);
        move(x, y);
        line(x2, y2);
        end();
    }

    private void music(int code, double x, double y, double size) {
        text(Character.toString(code), x, y, Align.LEFT, new Type(Face.MUSIC, size, false, false), false);
    }

    final void draw(Scene scene) {
        for (Ink op : scene.ink()) {
            if (op instanceof Glyph g) music(g.code(), g.x(), g.y(), 4 * g.scale());
            else if (op instanceof Caption c)
                text(c.text(), c.x(), c.y(), c.align(),
                        new Type(c.size(), c.role() == Credits.Role.TITLE, c.role() == Credits.Role.MEASURE), false);
            else if (op instanceof Label l) label(l);
            else if (op instanceof Bracket b) bracket(b);
            else if (op instanceof TupletMark t) tuplet(t);
            else if (op instanceof Ottava o) octave(o);
            else if (op instanceof Hairpin h) {
                begin("", .13, false, false);
                for (int side : new int[]{1, -1}) {
                    move(h.x(), h.y() + side * h.leftGap());
                    line(h.endX(), h.y() + side * h.rightGap());
                }
                end();
            } else if (op instanceof TabNumber t) {
                text(Integer.toString(t.fret()), t.x(), t.y() + .53, Align.CENTER,
                        new Type(Face.SANS, 1.48, false, false), true);
            } else if (op instanceof MultiRest r) multiRest(r);
            else if (op instanceof Arpeggio a) arpeggio(a);
            else if (op instanceof Slide s) {
                begin("Slide", .15, false, false);
                move(s.x(), s.y());
                line(s.endX(), s.endY());
                end();
            } else if (op instanceof Line l) segment(l.x(), l.y(), l.endX(), l.endY(), l.thickness());
            else if (op instanceof Curve c) {
                double dx = c.arm();
                double left = c.leftY() - c.thickness() / 2, right = c.rightY() - c.thickness() / 2;
                begin(c.kind().name(), .045, true, false);
                move(c.x(), c.y());
                cubic(c.x() + dx, left, c.endX() - dx, right, c.endX(), c.endY());
                cubic(c.endX() - dx, right + c.thickness(), c.x() + dx, left + c.thickness(), c.x(), c.y());
                close();
                end();
            } else if (op instanceof Beam b) {
                begin("", 0, true, false);
                move(b.x(), b.y());
                line(b.endX(), b.endY());
                line(b.endX(), b.endY() + b.thickness());
                line(b.x(), b.y() + b.thickness());
                close();
                end();
            } else throw new IllegalStateException("Unexpected primitive " + op.getClass());
        }
    }

    private void tuplet(TupletMark t) {
        double center = (t.left() + t.right()) / 2;
        String value = Integer.toString(t.actual());
        if (t.bracket()) {
            double gap = value.length() * .65 + .25;
            begin("", .12, false, false);
            for (int side : new int[]{-1, 1}) {
                double start = side < 0 ? t.left() : t.right();
                move(start, t.y() + (t.above() ? .65 : -.65));
                line(start, t.y());
                line(center + side * gap, t.y());
            }
            end();
        }
        text(value, center, t.y() + .58, Align.CENTER, new Type(1.85, true, true), false);
    }

    private void octave(Ottava o) {
        double start = o.x();
        if (!o.label().isEmpty()) {
            label(new Label(Score.Mark.OCTAVE, o.label(), start, o.y() + .85));
            start += o.label().length() * .95;
        }
        if (start >= o.endX()) return;
        begin("", .12, false, true);
        move(start, o.y());
        line(o.endX(), o.y());
        end();
        if (o.end()) segment(o.endX(), o.y(), o.endX(), o.y() + (o.below() ? -1 : 1), .12);
    }

    private void multiRest(MultiRest r) {
        double center = (r.left() + r.right()) / 2, y = r.centerY();
        if (r.count() == 1) music(0xe4e3, center - .56, y - 1, 4);
        else {
            segment(r.left(), y, r.right(), y, .72);
            for (double x : new double[]{r.left(), r.right()}) segment(x, y - 1, x, y + 1, .15);
        }
        var digits = new StringBuilder();
        for (char digit : Integer.toString(r.count()).toCharArray()) digits.append((char) (0xe080 + digit - '0'));
        text(digits.toString(), center, y - 3.4, Align.CENTER, new Type(Face.MUSIC, 4, false, false), false);
    }

    private void arpeggio(Arpeggio a) {
        double height = a.bottom() - a.top();
        int waves = Math.max(1, (int) Math.round(height / 1.05));
        double step = height / waves;
        begin("Arpeggio", .18, false, false);
        move(a.x(), a.top());
        for (int i = 0; i < waves; i++) {
            double y = a.top() + i * step;
            cubic(a.x() - .87, y + step * .37, a.x() + .87, y + step * .63, a.x(), y + step);
        }
        end();
    }

    private void label(Label label) {
        String value = label.value();
        int code = label.mark() == Score.Mark.DYNAMIC ? dynamic(value) : 0;
        double x = label.x(), y = label.y();
        if (code != 0) {
            music(code, x, y, 4);
            return;
        }
        Type type = switch (label.mark()) {
            case DYNAMIC -> new Type(2, true, true);
            case FINGERING -> new Type(1.65, false, false);
            case ENDING -> new Type(1.8, true, false);
            case HARMONY -> new Type(Face.SANS, 2.15, false, false);
            case REHEARSAL -> new Type(2.3, true, false);
            case TEMPO -> new Type(1.85, true, false);
            case WORDS, SYSTEM_TEXT, EXPRESSION ->
                    new Type(label.style().size(), label.style().bold(), label.style().italic());
            default -> new Type(1.8, false, true);
        };
        Align align = Align.LEFT;
        if (label.mark() == Score.Mark.REHEARSAL) {
            double width = Expressions.rehearsalWidth(value);
            begin("", .13, false, false);
            move(x, y - 2.35);
            line(x + width, y - 2.35);
            line(x + width, y + .65);
            line(x, y + .65);
            close();
            end();
            x += width / 2;
            align = Align.CENTER;
        }
        text(value, x, y, align, type, false);
    }

    private void bracket(Bracket b) {
        double x = b.x(), mid = (b.top() + b.bottom()) / 2;
        if (b.join() == Score.Join.BRACE) {
            for (int side : new int[]{-1, 1}) {
                double h = side * (b.bottom() - b.top()) / 2;
                begin("", 0, true, false);
                move(x, mid + h);
                cubic(x - 1.95, mid + h * .72, x + .75, mid + h * .28, x - 1.6, mid);
                line(x - 1.23, mid);
                cubic(x + 1.1, mid + h * .25, x - 1.25, mid + h * .73, x, mid + h);
                close();
                end();
            }
            return;
        }
        boolean hooks = b.join() == Score.Join.BRACKET;
        segment(x, b.top(), x, b.bottom(), hooks ? .46 : .13);
        if (!hooks) return;
        for (int side : new int[]{-1, 1}) {
            double y = side < 0 ? b.top() : b.bottom();
            begin("", 0, true, false);
            move(x - .23, y);
            cubic(x + .19, y + side * .08, x + .65, y + side * .346667, x + 1.15, y + side * .8);
            cubic(x + .916667, y + side * .233333, x + .61, y - side * .166667, x + .23, y - side * .4);
            close();
            end();
        }
    }

    static boolean tempoGlyph(String value) {
        return !value.isEmpty() && value.charAt(0) >= 0xeca2 && value.charAt(0) <= 0xecab;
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

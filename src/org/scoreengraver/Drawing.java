package org.scoreengraver;

import static org.scoreengraver.Scene.*;

/** Expand notation into paths and text runs in staff spaces, with y increasing downwards. */
abstract class Drawing {
    enum Face { MUSIC, SERIF, SANS }
    record Type(Face face, double size, boolean bold, boolean italic) {
        Type(double size, boolean bold, boolean italic) { this(Face.SERIF, size, bold, italic); }
    }
    abstract void text(String value, double x, double y, Align align, Type type, boolean halo);
    abstract void styled(StyledText content, double x, double y, Align align);
    abstract void rotate(double x, double y, double angle);
    abstract void restore();
    abstract void begin(String tag, double stroke, boolean filled, boolean dashed);
    abstract void move(double x, double y);
    abstract void line(double x, double y);
    abstract void cubic(double ax, double ay, double bx, double by, double x, double y);
    abstract void close();
    abstract void end();

    final void segment(double x, double y, double x2, double y2, double stroke) {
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
            else if (op instanceof Caption c) {
                if (c.content().runs().isEmpty())
                    text(c.text(), c.x(), c.y(), c.align(),
                            new Type(c.size(), c.role() == Credits.Role.TITLE, c.role() == Credits.Role.MEASURE), false);
                else styled(c.content(), c.x(), c.y(), c.align());
            }
            else if (op instanceof Label l) label(l);
            else if (op instanceof Diagram d) DiagramPainter.draw(this, d);
            else if (op instanceof Bracket b) bracket(b);
            else if (op instanceof TupletMark t) tuplet(t);
            else if (op instanceof ExtensionLine e) extension(e);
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
            else if (op instanceof Slide s) slide(s);
            else if (op instanceof Line l) segment(l.x(), l.y(), l.endX(), l.endY(), l.thickness());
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
        String value = t.label();
        if (t.bracket()) {
            double gap = value.isEmpty() ? 0 : Math.min((t.right() - t.left()) * .47, t.halfLabel() + .35);
            begin("", .12, false, false);
            for (int side : new int[]{-1, 1}) {
                double start = side < 0 ? t.left() : t.right();
                if (side < 0 ? t.leftHook() : t.rightHook()) {
                    move(start, t.yAt(start) + t.hook());
                    line(start, t.yAt(start));
                } else move(start, t.yAt(start));
                double inner = center + side * gap;
                line(inner, t.yAt(inner));
            }
            end();
        }
        if (!value.isEmpty())
            text(value, center, t.y() + .32 * t.size(), Align.CENTER, new Type(t.size(), true, true), false);
    }

    private void extension(ExtensionLine e) {
        double x = e.x(), endX = e.endX(), y = e.y();
        switch (e.kind()) {
            case TRILL, WAVE -> wave("Trill", x, y, endX, y, .96, .72);
            case DASHES, SOLID -> {
                begin("TextLine", .12, false, e.kind() == Score.Extension.Kind.DASHES);
                move(x, y);
                line(endX, y);
                end();
            }
            case PEDAL, PEDAL_HOOK -> {
                double hook = y + (e.below() ? -1.15 : 1.15);
                begin("Pedal", .12, false, false);
                if (e.start() && e.kind() == Score.Extension.Kind.PEDAL_HOOK) {
                    move(x, hook);
                    line(x, y);
                } else move(x, y);
                double previous = x;
                for (double offset : e.changes()) {
                    double center = x + offset;
                    double half = Math.min(.48, Math.min(center - previous, endX - center));
                    if (half <= 0) continue;
                    line(center - half, y);
                    line(center, hook);
                    line(center + half, y);
                    previous = center + half;
                }
                line(endX, y);
                if (e.end()) line(endX, hook);
                end();
            }
            case RELEASE, PEDAL_SIGNS -> throw new IllegalArgumentException("Expected a line, not a sign");
        }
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

    private void slide(Slide s) {
        if (s.style().wavy()) {
            wave("Glissando", s.x(), s.y(), s.endX(), s.endY(), .96, .68);
        } else if (s.style().line() == Score.SlideLine.DASHED || s.style().line() == Score.SlideLine.DOTTED) {
            boolean dots = s.style().line() == Score.SlideLine.DOTTED;
            int steps = Math.max(1, (int) Math.round(s.length() / (dots ? .51 : 1.32)));
            double dx = (s.endX() - s.x()) / steps, dy = (s.endY() - s.y()) / steps;
            double half = dots ? .015 : .33;
            begin(dots ? "DottedSlide" : "DashedSlide", dots ? .2 : .15, false, false);
            for (int i = 0; i < steps; i++) {
                move(s.x() + dx * (i + .5 - half), s.y() + dy * (i + .5 - half));
                line(s.x() + dx * (i + .5 + half), s.y() + dy * (i + .5 + half));
            }
            end();
        } else {
            begin("Slide", .15, false, false);
            move(s.x(), s.y());
            line(s.endX(), s.endY());
            end();
        }
        double size = s.labelSize();
        if (size == 0) return;
        rotate((s.x() + s.endX()) / 2, (s.y() + s.endY()) / 2,
                Math.atan2(s.endY() - s.y(), s.endX() - s.x()));
        text(s.style().label(), 0, -s.clearance() - .4, Align.CENTER, new Type(size, false, true), true);
        restore();
    }

    private void arpeggio(Arpeggio a) {
        double x = a.x(), top = a.top(), bottom = a.bottom();
        if (a.style() == Score.RollStyle.BRACKET) {
            begin("Arpeggio", .17, false, false);
            move(x + .65, top);
            line(x, top);
            line(x, bottom);
            line(x + .65, bottom);
            end();
            return;
        }
        int direction = switch (a.style()) {
            case UP, STRAIGHT_UP -> -1;
            case DOWN, STRAIGHT_DOWN -> 1;
            default -> 0;
        };
        double tip = direction < 0 ? top : bottom;
        double inset = Math.min(.6, (bottom - top) * .4);
        if (direction < 0) top += inset;
        if (direction > 0) bottom -= inset;
        if (a.style() == Score.RollStyle.STRAIGHT_UP || a.style() == Score.RollStyle.STRAIGHT_DOWN)
            segment(x, top, x, bottom, .18);
        else wave("Arpeggio", x, top, x, bottom, 1.05, .87);
        if (direction == 0) return;
        begin("RollArrow", 0, true, false);
        move(x, tip);
        line(x + .48, tip - direction * .94);
        line(x, tip - direction * .56);
        line(x - .48, tip - direction * .94);
        close();
        end();
    }

    // Fit whole periods along the line, displacing the controls along its normal.
    private void wave(String tag, double x, double y, double right, double bottom, double period, double amplitude) {
        double dx = right - x, dy = bottom - y, length = Math.hypot(dx, dy);
        if (length <= 0) return;
        int waves = Math.max(1, (int) Math.round(length / period));
        double nx = -dy / length * amplitude, ny = dx / length * amplitude;
        double sx = dx / waves, sy = dy / waves;
        begin(tag, .18, false, false);
        move(x, y);
        for (int i = 0; i < waves; i++) {
            cubic(x + sx * (i + .37) + nx, y + sy * (i + .37) + ny,
                    x + sx * (i + .63) - nx, y + sy * (i + .63) - ny,
                    x + sx * (i + 1), y + sy * (i + 1));
        }
        end();
    }

    private void label(Label label) {
        if (!label.content().runs().isEmpty()) {
            styled(label.content(), label.x(), label.y(), Align.LEFT);
            return;
        }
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
            case WORDS, SYSTEM_TEXT, INSTRUMENT_CHANGE, EXPRESSION, EXTENSION ->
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

    static boolean roundCaps(String tag) {
        return tag.equals("Arpeggio") || tag.equals("DottedSlide");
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

package org.scoreengraver;

import static org.scoreengraver.Scene.*;

/** Expand notation into paths and text runs in staff spaces, with y increasing downwards. */
abstract class Drawing {
    enum Face { MUSIC, SERIF, SANS }
    record Type(Face face, double size, boolean bold, boolean italic, double height) {
        Type(Face face, double size, boolean bold, boolean italic) { this(face, size, bold, italic, size); }
        Type(double size, boolean bold, boolean italic) { this(Face.SERIF, size, bold, italic); }
    }
    abstract void text(String value, double x, double y, Align align, Type type, boolean halo);
    abstract void styled(StyledText content, double x, double y, Align align);
    abstract void rotate(double x, double y, double angle);
    abstract void scale(double x, double y, double factor);
    abstract void restore();
    final void begin(String tag, double stroke, boolean filled, boolean dashed) {
        begin(tag, stroke, filled, dashed ? StrokePattern.TEXT : StrokePattern.SOLID);
    }
    abstract void begin(String tag, double stroke, boolean filled, StrokePattern pattern);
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
        music(code, x, y, size, size);
    }

    private void music(int code, double x, double y, double size, double height) {
        text(Character.toString(code), x, y, Align.LEFT, new Type(Face.MUSIC, size, false, false, height), false);
    }

    final void draw(Scene scene) {
        drawItems(scene.ink());
    }

    private void drawItems(java.util.List<Ink> items) {
        for (Ink op : items) {
            if (op instanceof Scaled scaled) {
                scale(scaled.x(), scaled.y(), scaled.factor());
                drawItems(scaled.parts());
                restore();
            } else if (op instanceof Modulation m) {
                rotate(m.x(), m.y(), 0);
                drawItems(m.parts());
                restore();
            } else if (op instanceof Glyph g)
                music(g.code(), g.x(), g.y(), 4 * g.scale(), 4 * g.verticalScale());
            else if (op instanceof Caption c) {
                if (c.content().runs().isEmpty())
                    text(c.text(), c.x(), c.y(), c.align(),
                            new Type(c.size(), false, c.role() == Credits.Role.MEASURE), false);
                else styled(c.content(), c.x(), c.y(), c.align());
            }
            else if (op instanceof Label l) label(l);
            else if (op instanceof Diagram d) DiagramPainter.draw(this, d);
            else if (op instanceof Bracket b) bracket(b);
            else if (op instanceof TupletMark t) tuplet(t);
            else if (op instanceof ExtensionLine e) extension(e);
            else if (op instanceof Ottava o) octave(o);
            else if (op instanceof Hairpin h) hairpin(h);
            else if (op instanceof TabNumber t) {
                text(t.text(), t.x(), t.y() + .53, Align.CENTER,
                        new Type(Face.SANS, 1.48, false, false), !t.style().linesThrough());
            } else if (op instanceof MultiRest r) multiRest(r);
            else if (op instanceof Arpeggio a) arpeggio(a);
            else if (op instanceof Slide s) slide(s);
            else if (op instanceof BendStroke b) BendLayout.draw(this, b);
            else if (op instanceof Line l) segment(l.x(), l.y(), l.endX(), l.endY(), l.thickness());
            else if (op instanceof Curve c) {
                double dx = c.arm();
                if (!c.stroke().solid()) {
                    begin(c.kind().name(), c.strokeWidth(), false, c.stroke());
                    move(c.x(), c.y());
                    cubic(c.x() + dx, c.leftY(), c.endX() - c.rightArm(), c.rightY(), c.endX(), c.endY());
                    end();
                    continue;
                }
                double ox = 0, oy = c.thickness() / 2;
                boolean slur = c.kind() == Score.CurveKind.SLUR;
                if (slur) {
                    // Spread the two outlines normal to the chord, even on steep grace slurs.
                    double span = c.endX() - c.x(), rise = c.endY() - c.y();
                    double scale = oy / Math.hypot(span, rise);
                    ox = Math.copySign(Math.min(Math.min(dx, c.rightArm()) * .75, Math.abs(rise * scale)), rise);
                    oy = span * scale;
                }
                double left = c.x() + dx, right = c.endX() - c.rightArm();
                begin(c.kind().name(), c.strokeWidth(), true, false);
                move(c.x(), c.y());
                cubic(left + ox, c.leftY() - oy, right + ox, c.rightY() - oy, c.endX(), c.endY());
                cubic(right - ox, c.rightY() + oy, left - ox, c.leftY() + oy, c.x(), c.y());
                close();
                end();
            } else if (op instanceof Beam b) {
                begin(switch (b.stroke()) {
                    case BEAM -> "";
                    case TREMOLO -> "TremoloSingleChord";
                    case ALTERNATING -> "TremoloTwoChord";
                }, 0, true, false);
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

    private void hairpin(Hairpin h) {
        double x = h.x(), end = h.endX();
        if (h.niente()) {
            double size = Math.min(4, (end - x) * 4 / .9);
            double advance = .536 * size / 4;
            boolean left = h.leftGap() == 0;
            music(0xe541, left ? x : end - advance, h.y(), size);
            if (left) x += advance;
            else end -= advance;
        }
        if (h.wavy()) {
            for (int side : new int[]{1, -1})
                wave("HairpinWave", x, h.y() + side * h.leftGap(), end, h.y() + side * h.rightGap(), 1.15, .56);
            return;
        }
        var stroke = h.stroke();
        if (!stroke.solid()) stroke = stroke.fitted(Math.hypot(end - x, h.leftGap() - h.rightGap()));
        begin("", h.width(), false, stroke);
        for (int side : new int[]{1, -1}) {
            move(x, h.y() + side * h.leftGap());
            line(end, h.y() + side * h.rightGap());
        }
        end();
    }

    private void extension(ExtensionLine e) {
        double x = e.x(), endX = e.endX(), y = e.y();
        switch (e.kind()) {
            case FIGURE -> segment(x, y, endX, y, .09);
            case TRILL, WAVE -> wave("Trill", x, y, endX, y, .96, .72);
            case DASHES, SOLID, BRACKET -> {
                DirectionLine style = e.line();
                double arrow = Math.min(.85, (endX - x) / 2);
                double from = x + lineInset(style.start(), arrow);
                double to = endX - lineInset(style.end(), arrow);
                if (style.wavy()) wave("TextLine", from, y, to, y, 1.15, .72);
                else {
                    var stroke = style.end().equals(DirectionLine.End.NONE)
                            ? style.stroke() : style.stroke().fitted(to - from);
                    begin("TextLine", style.width(), false, stroke);
                    move(from, y);
                    line(to, y);
                    end();
                }
                lineEnd(style.start(), x, y, arrow, style.width());
                lineEnd(style.end(), endX, y, -arrow, style.width());
            }
            case PEDAL, PEDAL_HOOK -> {
                var style = e.line();
                double room = (endX - x) / 2;
                if (style.start().arrow() || style.end().arrow()) room = Math.min(.85, room);
                double from = x + lineInset(style.start(), room);
                double to = endX - lineInset(style.end(), room);
                begin("Pedal", style.width(), false, style.stroke().fitted(to - from));
                move(from, y);
                double previous = from;
                for (var notch : e.notches()) {
                    double center = x + notch.offset();
                    double half = Math.min(notch.reach(), Math.min(center - previous, to - center));
                    if (half <= 0) continue;
                    line(center - half, y);
                    line(center, y + notch.height());
                    line(center + half, y);
                    previous = center + half;
                }
                line(to, y);
                end();
                lineEnd(style.start(), x, y, room, style.width());
                lineEnd(style.end(), endX, y, -room, style.width());
            }
            case RELEASE, PEDAL_SIGNS -> throw new IllegalArgumentException("Expected a line, not a sign");
        }
    }

    private double lineInset(DirectionLine.End tip, double arrow) {
        if (tip.arrow()) return tip.inset() > 0 ? 0 : arrow * .65;
        return Math.min(tip.inset(), arrow);
    }

    private void lineEnd(DirectionLine.End tip, double x, double y, double inward, double width) {
        if (tip.arrow() && tip.inset() > 0) {
            double base = x + Math.copySign(Math.min(Math.abs(inward), tip.inset()), inward);
            begin("LineArrow", width, false, false);
            move(base, y - tip.up());
            line(x, y);
            line(base, y + tip.down());
            end();
        } else if (tip.arrow()) {
            begin("LineArrow", 0, true, false);
            move(x, y);
            line(x + inward, y - tip.up());
            line(x + inward * .72, y);
            line(x + inward, y + tip.down());
            close();
            end();
        } else if (tip.up() + tip.down() > 0) {
            double join = x + Math.copySign(lineInset(tip, Math.abs(inward)), inward);
            segment(tip.up() > 0 ? x : join, y - tip.up(), tip.down() > 0 ? x : join, y + tip.down(), width);
        }
    }

    private void octave(Ottava o) {
        double start = o.x();
        if (!o.label().isEmpty()) {
            var glyph = OctaveGlyph.find(o.label());
            if (glyph == null) label(new Label(Score.Mark.OCTAVE, o.label(), start, o.y() + .85));
            else music(glyph.code, start, o.y() + .72, OctaveGlyph.SIZE);
            start += OctaveGlyph.width(o.label()) + .25;
        }
        if (start >= o.endX()) return;
        begin("", .12, false, StrokePattern.octave(o.endX() - start));
        move(start, o.y());
        line(o.endX(), o.y());
        end();
        if (o.end()) {
            double direction = o.below() ? -1 : 1;
            segment(o.endX(), o.y() - direction * .06, o.endX(), o.y() + direction, .12);
        }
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
        if (s.style().shape() == Score.SlideStyle.Shape.APPROACH || s.style().shape() == Score.SlideStyle.Shape.RELEASE) {
            ChordLine.draw(this, s);
            return;
        }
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
        if (a.style() == Score.RollStyle.NORMAL || a.style() == Score.RollStyle.UP || a.style() == Score.RollStyle.DOWN) {
            Arpeggios.wave(this, a);
            return;
        }
        double tip = direction < 0 ? top : bottom;
        double inset = Math.min(.6, (bottom - top) * .4);
        if (direction < 0) top += inset;
        if (direction > 0) bottom -= inset;
        segment(x, top, x, bottom, .18);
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
        if (label.mark() == Score.Mark.DYNAMIC && label.style().enclosure().visible()) {
            var metrics = DynamicGlyph.measure(label.value());
            var box = metrics.frame(label.style().enclosure());
            box.border(this, label);
            double x = label.x() + (box.width() - metrics.width()) / 2;
            if (metrics.compound()) {
                for (int i = 0; i < label.value().length(); i++) {
                    var part = DynamicGlyph.code(label.value().charAt(i));
                    music(part.code, x - part.left, label.y(), 4);
                    x += part.width() + DynamicGlyph.GAP;
                }
            } else {
                var plain = new Label(label.mark(), label.content(), x + metrics.inset(), label.y(),
                        label.style().withEnclosure(Enclosure.NONE));
                labelLine(plain, plain.content(), plain.y());
            }
            return;
        }
        if (label.mark() == Score.Mark.REHEARSAL || label.style().enclosure().visible()) {
            TextFrame.measure(label.content(), label.style()).draw(this, label);
            return;
        }
        if (!label.rows().isEmpty()) {
            double y = label.y();
            for (var row : label.rows()) {
                labelLine(label, row, y);
                y += label.leading();
            }
            return;
        }
        labelLine(label, label.content(), label.y());
    }

    private void labelLine(Label label, StyledText content, double y) {
        if (!content.runs().isEmpty()) {
            styled(content, label.x(), y, Align.LEFT);
            return;
        }
        String value = content.value();
        if (label.mark() == Score.Mark.HARMONY) {
            HarmonyLayout.draw(this, value, label.x(), y, Align.LEFT, label.stacks(), label.style());
            return;
        }
        if (!value.isEmpty() && label.style().hasExplicitAppearance()) {
            styled(new StyledText(value, java.util.List.of(new StyledText.Run(value, label.style()))), label.x(), y, Align.LEFT);
            return;
        }
        if (label.mark() == Score.Mark.FIGURED_BASS) {
            FiguredBass.draw(this, value, label.x(), y);
            return;
        }
        if (label.mark() == Score.Mark.FINGERING && Fingering.draw(this, value, label.x(), y)) return;
        var glyph = label.mark() == Score.Mark.DYNAMIC ? DynamicGlyph.find(value) : null;
        double x = label.x();
        if (glyph != null) {
            music(glyph.code, x, y, 4);
            return;
        }
        Type type = switch (label.mark()) {
            case DYNAMIC -> new Type(2, true, true);
            case LEGATO -> new Type(1.5, true, false);
            case FINGERING -> new Type(1.65, false, false);
            case ENDING -> new Type(1.8, true, false);
            case TEMPO -> new Type(1.85, true, false);
            case SIGN, JUMP, WORDS, SYSTEM_TEXT, INSTRUMENT_CHANGE, EXPRESSION, EXTENSION ->
                    new Type(label.style().size(), label.style().bold(), label.style().italic());
            default -> new Type(1.8, false, true);
        };
        text(value, x, y, Align.LEFT, type, false);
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
        if (b.join() == Score.Join.SQUARE) {
            segment(x, b.top(), x, b.bottom(), .11);
            for (double y : new double[]{b.top(), b.bottom()}) segment(x - .055, y, x + .555, y, .11);
            return;
        }
        boolean hooks = b.join() == Score.Join.BRACKET;
        segment(x, b.top(), x, b.bottom(), hooks ? .46 : .30);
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
}

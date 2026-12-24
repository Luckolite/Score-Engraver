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
    void raster(Raster image) {}
    void beginSemanticGroup(String tag) {}
    void endSemanticGroup() {}
    String rhythmTag(String diagnostic, String ordinary) { return ordinary; }
    abstract void rotate(double x, double y, double angle);
    abstract void scale(double x, double y, double factor);
    abstract void clip(java.util.List<HorizontalClip> ranges, double top, double bottom);
    abstract void color(int argb);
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
        segment(x, y, x2, y2, stroke, StrokePattern.SOLID, "");
    }

    private void segment(double x, double y, double x2, double y2, double stroke, StrokePattern pattern, String tag) {
        begin(tag, stroke, false, pattern);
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
        drawItems(scene.ink(), 0, scene.height());
    }

    private void drawItems(java.util.List<Ink> items, double pageTop, double pageBottom) {
        drawItems(items, pageTop, pageBottom, null);
    }

    private void drawItems(java.util.List<Ink> items, double pageTop, double pageBottom, java.util.List<TabRules.Gap> inheritedGaps) {
        java.util.List<TabRules.Gap> gaps = inheritedGaps;
        java.util.List<Glyph> headLabels = null;
        for (Ink op : items) {
            if (op instanceof Scaled scaled) {
                scale(scaled.x(), scaled.y(), scaled.factor());
                drawItems(scaled.parts(), (pageTop - scaled.y()) / scaled.factor(), (pageBottom - scaled.y()) / scaled.factor());
                restore();
            } else if (op instanceof Clipped clipped) {
                clip(clipped.ranges(), pageTop, pageBottom);
                if (unclipped(clipped) instanceof Line rule && rule.role() == LineRole.STAFF) {
                    if (gaps == null) gaps = TabRules.gaps(items);
                    drawItems(java.util.List.of(clipped.item()), pageTop, pageBottom, gaps);
                } else drawItems(java.util.List.of(clipped.item()), pageTop, pageBottom);
                restore();
            } else if (op instanceof ExtensionFragment span) {
                drawItems(span.parts(), pageTop, pageBottom);
            } else if (op instanceof SymbolMark symbol) {
                beginSemanticGroup(symbol.role().tag);
                drawItems(java.util.List.of(symbol.glyph()), pageTop, pageBottom);
                endSemanticGroup();
            } else if (op instanceof AmbitusMark a) {
                beginSemanticGroup("Ambitus");
                drawItems(a.parts(), pageTop, pageBottom);
                endSemanticGroup();
            } else if (op instanceof Modulation m) {
                rotate(m.x(), m.y(), 0);
                drawItems(m.parts(), pageTop - m.y(), pageBottom - m.y());
                restore();
            } else if (op instanceof Glyph g) {
                if (g.argb() != NoteColors.BLACK) color(g.argb());
                music(g.code(), g.x(), g.y(), 4 * g.scale(), 4 * g.verticalScale());
                if (g.argb() != NoteColors.BLACK) restore();
                if (g.headLabel() != null) {
                    if (headLabels == null) headLabels = new java.util.ArrayList<>();
                    headLabels.add(g);
                }
            } else if (op instanceof Caption c) {
                var frame = c.lyricFrame();
                if (frame != null) frame.border(this, c.enclosure().withStroke(c.frameStroke()), c.x() - frame.width() / 2, c.y());
                var measureFrame = c.measureFrame();
                if (measureFrame != null) {
                    double left = c.measureFrameLeft(measureFrame);
                    measureFrame.border(this, c.enclosure().withStroke(c.frameStroke()), left, c.y());
                    styled(c.content(), left + measureFrame.width() / 2, c.y(), Align.CENTER);
                } else if (c.role() == Credits.Role.LYRIC) {
                    var lines = Lyric.lines(c.content());
                    double y = c.y();
                    for (var line : lines) {
                        if (line.runs().isEmpty()) {
                            if (!line.value().isEmpty()) text(line.value(), c.x(), y, c.align(), new Type(c.size(), false, false), false);
                        } else styled(line, c.x(), y, c.align());
                        y += Lyric.lineStep(c.size());
                    }
                } else if (c.content().runs().isEmpty())
                    text(c.text(), c.x(), c.y(), c.align(),
                            new Type(c.size(), false, c.role() == Credits.Role.MEASURE), false);
                else styled(c.content(), c.x(), c.y(), c.align());
            }
            else if (op instanceof PageFrame frame) frame.frame().border(this, frame.enclosure(), frame.x(), frame.y());
            else if (op instanceof Raster image) raster(image);
            else if (op instanceof Label l) label(l);
            else if (op instanceof Diagram d) DiagramPainter.draw(this, d);
            else if (op instanceof Bracket b) bracket(b);
            else if (op instanceof TupletMark t) tuplet(t);
            else if (op instanceof ExtensionLine e) {
                int argb = e.line() == null ? NoteColors.BLACK : e.line().argb();
                if (argb != NoteColors.BLACK) color(argb);
                extension(e);
                if (argb != NoteColors.BLACK) restore();
            }
            else if (op instanceof Ottava o) {
                if (o.argb() != NoteColors.BLACK) color(o.argb());
                octave(o);
                if (o.argb() != NoteColors.BLACK) restore();
            }
            else if (op instanceof Hairpin h) {
                if (h.argb() != NoteColors.BLACK) color(h.argb());
                hairpin(h);
                if (h.argb() != NoteColors.BLACK) restore();
            }
            else if (op instanceof TabNumber t) {
                var font = t.style().font();
                if (font.families().isEmpty()) {
                    if (t.argb() != NoteColors.BLACK) color(t.argb());
                    text(t.text(), t.x(), t.baseline(), Align.CENTER,
                            new Type(Face.SANS, t.size(), font.bold(), font.italic()), !t.style().linesThrough());
                    if (t.argb() != NoteColors.BLACK) restore();
                } else {
                    var style = new Score.TextStyle(font.bold(), font.italic(), t.size())
                            .withFamilies(font.families()).withColor(t.argb());
                    styled(new StyledText(t.text(), java.util.List.of(new StyledText.Run(t.text(), style))),
                            t.x(), t.baseline(), Align.CENTER);
                }
            } else if (op instanceof MultiRest r) multiRest(r);
            else if (op instanceof Arpeggio a) {
                if (a.argb() != NoteColors.BLACK) color(a.argb());
                arpeggio(a);
                if (a.argb() != NoteColors.BLACK) restore();
            }
            else if (op instanceof Slide s) {
                if (s.argb() != NoteColors.BLACK) color(s.argb());
                slide(s);
                if (s.argb() != NoteColors.BLACK) restore();
            }
            else if (op instanceof BendStroke b) BendLayout.draw(this, b);
            else if (op instanceof TremoloBarStroke b) TremoloBar.draw(this, b);
            else if (op instanceof Line l) {
                if (l.argb() != NoteColors.BLACK) color(l.argb());
                if (l.role() == LineRole.STAFF && l.x() < l.endX() && l.y() == l.endY()) {
                    if (gaps == null) gaps = TabRules.gaps(items);
                    TabRules.draw(this, l, gaps);
                } else segment(l.x(), l.y(), l.endX(), l.endY(), l.thickness(), l.stroke(),
                        l.stem() ? rhythmTag("Stem", l.role().tag) : l.role().tag);
                if (l.argb() != NoteColors.BLACK) restore();
            } else if (op instanceof Curve c) {
                boolean colored = c.argb() != NoteColors.BLACK;
                if (colored) color(c.argb());
                double dx = c.arm();
                if (!c.stroke().solid()) {
                    begin(c.kind().name(), c.strokeWidth(), false, c.stroke());
                    move(c.x(), c.y());
                    cubic(c.x() + dx, c.leftY(), c.endX() - c.rightArm(), c.rightY(), c.endX(), c.endY());
                    end();
                    if (colored) restore();
                    continue;
                }
                var spread = CurveGeometry.spread(c);
                double ox = spread.x(), oy = spread.y();
                double left = c.x() + dx, right = c.endX() - c.rightArm();
                begin(c.kind().name(), c.strokeWidth(), true, false);
                move(c.x(), c.y());
                cubic(left + ox, c.leftY() - oy, right + ox, c.rightY() - oy, c.endX(), c.endY());
                cubic(right - ox, c.rightY() + oy, left - ox, c.leftY() + oy, c.x(), c.y());
                close();
                end();
                if (colored) restore();
            } else if (op instanceof Beam b) {
                if (b.argb() != NoteColors.BLACK) color(b.argb());
                begin(switch (b.stroke()) {
                    case BEAM -> rhythmTag("Beam", "");
                    case TREMOLO -> "TremoloSingleChord";
                    case ALTERNATING -> "TremoloTwoChord";
                    case TAB_HALF -> "Stem";
                }, 0, true, false);
                move(b.x(), b.y());
                line(b.endX(), b.endY());
                line(b.endX(), b.endY() + b.thickness());
                line(b.x(), b.y() + b.thickness());
                close();
                end();
                if (b.argb() != NoteColors.BLACK) restore();
            } else throw new IllegalStateException("Unexpected primitive " + op.getClass());
        }
        if (headLabels != null) for (Glyph glyph : headLabels) glyph.headLabel().draw(this, glyph);
    }

    private void tuplet(TupletMark t) {
        double center = (t.left() + t.right()) / 2;
        String value = t.label();
        var appearance = t.appearance();
        if (t.bracket()) {
            if (appearance.color() != NoteColors.BLACK) color(appearance.color());
            double gap = value.isEmpty() ? 0 : Math.min((t.right() - t.left()) * .47, t.halfLabel() + .35);
            begin("", appearance.bracketWidth(), false, false);
            for (int side : new int[]{-1, 1}) {
                double start = side < 0 ? t.left() : t.right();
                double inner = center + side * gap;
                boolean hook = side < 0 ? t.leftHook() : t.rightHook();
                if (hook && appearance.curved()) {
                    double span = inner - start;
                    move(start, t.yAt(start) + t.hook());
                    cubic(start + span * .18, t.yAt(start), start + span * .64,
                            t.yAt(start + span * .64), inner, t.yAt(inner));
                    continue;
                }
                if (hook) {
                    move(start, t.yAt(start) + t.hook());
                    line(start, t.yAt(start));
                } else move(start, t.yAt(start));
                line(inner, t.yAt(inner));
            }
            end();
            if (appearance.color() != NoteColors.BLACK) restore();
        }
        if (!value.isEmpty()) {
            if (appearance.numberColor() != NoteColors.BLACK) color(appearance.numberColor());
            double baseline = t.y() + .32 * t.size();
            if (TupletLabel.symbols(value, appearance)) {
                double factor = t.symbolScale();
                double x = center - t.halfLabel();
                for (int i = 0; i < value.length(); i++) {
                    var symbol = TupletLabel.symbol(value.charAt(i));
                    double y = t.y() + (symbol.height() / 2 - symbol.descent()) * factor;
                    music(symbol.code(), x, y, 4 * factor);
                    x += symbol.width() * factor;
                }
            } else if (Metronome.contains(value)) {
                scale(center, baseline, t.size() / Metronome.SIZE);
                text(value, 0, 0, Align.CENTER, new Type(Metronome.SIZE, appearance.bold(), appearance.italic()), false);
                restore();
            } else if (!appearance.families().isEmpty()) {
                var font = new Score.TextStyle(appearance.bold(), appearance.italic(), t.size())
                        .withFamilies(appearance.families()).withColor(appearance.numberColor());
                styled(new StyledText(value, java.util.List.of(new StyledText.Run(value, font))), center, baseline, Align.CENTER);
            } else text(value, center, baseline, Align.CENTER,
                    new Type(t.size(), appearance.bold(), appearance.italic()), false);
            if (appearance.numberColor() != NoteColors.BLACK) restore();
        }
    }

    private void hairpin(Hairpin h) {
        double x = h.x(), end = h.endX();
        if (h.niente()) {
            double size = Math.min(4, (end - x) * 4 / .9);
            double advance = .536 * size / 4;
            boolean left = h.leftGap() == 0;
            music(0xe541, left ? x : end - advance, left ? h.y() : h.endY(), size);
            if (left) x += advance;
            else end -= advance;
        }
        if (h.wavy()) {
            for (int side : new int[]{1, -1})
                wave("HairpinWave", x, h.y() + side * h.leftGap(), end, h.endY() + side * h.rightGap(), 1.15, .56);
            return;
        }
        var stroke = h.stroke();
        if (!stroke.solid()) {
            double rise = Math.abs(h.endY() - h.y()) + Math.abs(h.leftGap() - h.rightGap());
            stroke = stroke.fitted(StrictMath.hypot(end - x, rise));
        }
        begin("Hairpin", h.width(), false, stroke);
        for (int side : new int[]{1, -1}) {
            move(x, h.y() + side * h.leftGap());
            line(end, h.endY() + side * h.rightGap());
        }
        end();
    }

    private void extension(ExtensionLine e) {
        double x = e.x(), endX = e.endX(), y = e.y();
        switch (e.kind()) {
            case FIGURE -> segment(x, y, endX, y, .09);
            case TRILL, WAVE -> musicWave(x, y, endX, y, true);
            case DASHES, SOLID, BRACKET, NATIVE_TEXT -> {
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
                    if (notch.split()) {
                        line(center - half, y + notch.height());
                        move(center + half, y + notch.height());
                        line(center + half, y);
                    } else {
                        line(center, y + notch.height());
                        line(center + half, y);
                    }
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
            double scale = o.style().glyphScale();
            if (glyph == null) {
                var font = o.style().textFont(true, 1, TextMetrics.NATIVE_REFERENCE_SPACE_MM);
                if (font == null) {
                    var type = Score.TextStyle.standard(Score.Mark.OCTAVE);
                    label(new Label(Score.Mark.OCTAVE, o.label(), start, o.y() + .85 * scale,
                            type.withSize(type.size() * scale)));
                } else {
                    double baseline = o.y() + (o.below() ? -TextMetrics.inkDescent(o.label()) : TextMetrics.inkAscent(o.label())) * font.size();
                    styled(new StyledText(o.label(), java.util.List.of(new StyledText.Run(o.label(), font))), start, baseline, Align.LEFT);
                }
            } else music(glyph.code, start, o.y() + o.style().glyphBaseline(o.below()), OctaveGlyph.SIZE * scale);
            start += o.style().labelWidth(o.label(), true, 1, TextMetrics.NATIVE_REFERENCE_SPACE_MM)
                    + (o.style().edgeAligned() ? .5 : .25);
        }
        if (!o.style().visible() || start >= o.endX()) return;
        var style = o.style().line();
        double arrow = Math.min(.85, (o.endX() - start) / 2);
        double from = start + lineInset(style.start(), arrow);
        double to = o.endX() - lineInset(style.end(), arrow);
        begin("", style.width(), false, style.stroke().fitted(to - from));
        move(from, o.y());
        line(to, o.y());
        end();
        lineEnd(style.start(), start, o.y(), arrow, style.width());
        if (o.end()) lineEnd(style.end(), o.endX(), o.y(), -arrow, style.width());
    }

    private void multiRest(MultiRest r) {
        double center = (r.left() + r.right()) / 2, y = r.centerY();
        var style = r.style();
        if (r.symbols()) {
            double x = center - style.symbolWidth(r.count()) / 2;
            for (int i = 0; i < r.count() / 4; i++) {
                music(0xe4e1, x, y, 4);
                x += .5 + style.spacing();
            }
            if (r.count() % 4 >= 2) {
                music(0xe4e2, x, y, 4);
                x += .5 + style.spacing();
            }
            if (r.count() % 2 == 1) music(0xe4e3, x, r.wholeY(), 4);
        } else {
            if (r.masked()) {
                double gap = Math.min(r.numberWidth() / 2 + .32, (r.right() - r.left()) / 2);
                segment(r.left(), y, center - gap, y, style.thickness());
                segment(center + gap, y, r.right(), y, style.thickness());
            } else segment(r.left(), y, r.right(), y, style.thickness());
            for (double x : new double[]{r.left(), r.right()})
                segment(x, y - style.height() / 2, x, y + style.height() / 2, style.cap());
        }
        if (!r.numbered()) return;
        var digits = new StringBuilder();
        for (char digit : Integer.toString(r.count()).toCharArray()) digits.append((char) (0xe080 + digit - '0'));
        text(digits.toString(), center, r.numberY(), Align.CENTER, new Type(Face.MUSIC, 4, false, false), false);
    }

    private void slide(Slide s) {
        if (s.style().chordGlyph() != 0) {
            ChordLine.wave(this, s);
            return;
        }
        if (Score.SlideStyle.curved(s.style().shape())) {
            ChordLine.draw(this, s);
            return;
        }
        if (s.style().wavy()) {
            if (s.style().captionStyle() == null) musicWave(s.x(), s.y(), s.endX(), s.endY(), false);
            else glissandoWave(s);
        } else {
            String tag = s.style().shape() == Score.SlideStyle.Shape.STRAIGHT ? "ChordLine" : switch (s.style().line()) {
                case DOTTED -> "DottedSlide";
                case DASHED -> "DashedSlide";
                default -> "Slide";
            };
            begin(tag, s.style().width(), false, s.style().stroke().fitted(s.length()));
            move(s.x(), s.y());
            line(s.endX(), s.endY());
            end();
        }
        double size = s.labelSize();
        if (size == 0) return;
        rotate((s.x() + s.endX()) / 2, (s.y() + s.endY()) / 2,
                StrictMath.atan2(s.endY() - s.y(), s.endX() - s.x()));
        if (s.style().captionStyle() == null) {
            text(s.style().label(), 0, -s.captionOffset(), Align.CENTER, new Type(size, false, true), true);
        } else {
            var style = s.style().captionStyle().withSize(size);
            var label = new StyledText(s.style().label(), java.util.List.of(new StyledText.Run(s.style().label(), style)));
            styled(label, 0, -s.captionOffset(), Align.CENTER);
        }
        restore();
    }

    private void glissandoWave(Slide slide) {
        double length = slide.length();
        if (length <= 0) return;
        double advance = .96;
        int count = Math.max(1, Math.min(512, (int) Math.floor(length / advance)));
        double scale = Math.min(1, length / advance);
        double x = (length - count * advance * scale) / 2;
        rotate(slide.x(), slide.y(), StrictMath.atan2(slide.endY() - slide.y(), slide.endX() - slide.x()));
        text("\ueaaf".repeat(count), x, .222, Align.LEFT, new Type(Face.MUSIC, 4 * scale, false, false, 4), false);
        restore();
    }

    private void arpeggio(Arpeggio a) {
        double x = a.x(), top = a.top(), bottom = a.bottom();
        if (a.style() == Score.RollStyle.BRACKET) {
            begin("Arpeggio", .18, false, false);
            move(x + .8, top);
            line(x, top);
            line(x, bottom);
            line(x + .8, bottom);
            end();
            return;
        }
        if (a.style() != Score.RollStyle.STRAIGHT_UP && a.style() != Score.RollStyle.STRAIGHT_DOWN) {
            Arpeggios.wave(this, a);
            return;
        }
        boolean up = a.style() == Score.RollStyle.STRAIGHT_UP;
        double height = Math.min(1.196, bottom - top);
        begin("RollArrow", .18, false, false);
        move(x, up ? bottom : top);
        line(x, up ? top + height / 2 : bottom - height / 2);
        end();
        music(up ? 0xeb78 : 0xeb7c, x - .456, up ? top + height : bottom, 4, height / .299);
    }

    // Match complete glyphs to the visible span, including ink outside the advances.
    private void musicWave(double x, double y, double right, double bottom, boolean trill) {
        double length = StrictMath.hypot(right - x, bottom - y);
        if (length <= 0) return;
        double period = trill ? .88 : .96;
        double advance = trill ? .948 : .96;
        double left = trill ? .144 : .1;
        int count = (int) Math.max(1, Math.min(512, Math.round((length - (1.224 - advance)) / period)));
        double scale = length / (1.224 + (count - 1) * advance);
        double height = Math.min(trill ? 1.48 : 1, length);
        var type = new Type(Face.MUSIC, 4 * scale, false, false, 4 * height);
        rotate(x, y, StrictMath.atan2(bottom - y, right - x));
        text((trill ? "\ueaa4" : "\ueaaf").repeat(count), left * scale,
                (trill ? .614 : .222) * height, Align.LEFT, type, false);
        restore();
    }

    // Fit whole periods along the line, displacing the controls along its normal.
    private void wave(String tag, double x, double y, double right, double bottom, double period, double amplitude) {
        double dx = right - x, dy = bottom - y, length = StrictMath.hypot(dx, dy);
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
        if (label.mark() == Score.Mark.STRING_TUNINGS) {
            StringTunings.draw(this, label);
            return;
        }
        if (label.mark() == Score.Mark.FIGURED_BASS) {
            int color = label.style().argb();
            if (color != NoteColors.BLACK) color(color);
            FiguredBass.draw(this, label.value(), label.x(), label.y(), label.figureStyle());
            if (color != NoteColors.BLACK) restore();
            return;
        }
        if (label.mark() == Score.Mark.DYNAMIC && label.style().enclosure().visible()) {
            var metrics = DynamicGlyph.measure(label.value(), label.style());
            double scale = DynamicGlyph.scale(label.style());
            var box = metrics.frame(label.style().enclosure());
            boolean colored = label.style().argb() != NoteColors.BLACK;
            if (colored) color(label.style().argb());
            box.border(this, label);
            if (colored && !metrics.compound()) restore();
            double x = label.x() + (box.width() - metrics.width()) / 2;
            if (metrics.compound()) {
                for (int i = 0; i < label.value().length(); i++) {
                    var part = DynamicGlyph.code(label.value().charAt(i));
                    music(part.code, x - part.left(label.style()) * scale, label.y(), 4 * scale * part.horizontalScale(label.style()), 4 * scale);
                    x += (part.width(label.style()) + DynamicGlyph.GAP) * scale;
                }
                if (colored) restore();
            } else {
                var plain = new Label(label.mark(), label.content(), x + metrics.inset(), label.y(),
                        label.style().withEnclosure(Enclosure.NONE));
                labelLine(plain, plain.content(), plain.y());
            }
            return;
        }
        if (label.mark() == Score.Mark.REHEARSAL
                || label.mark() != Score.Mark.HARMONY && label.style().enclosure().visible()) {
            var frame = label.mark() == Score.Mark.INSTRUMENT_CHANGE
                    ? TextFrame.instrumentChange(label.content(), label.style())
                    : label.mark() == Score.Mark.REHEARSAL || Navigation.nativeMark(label.mark()) ? TextFrame.rehearsal(label.content(), label.style())
                    : TextFrame.measure(label.content(), label.style());
            frame.draw(this, label);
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
        if (!content.runs().isEmpty() || content.hasNativeMusic()) {
            if (content.runs().isEmpty())
                content = content.withRuns(java.util.List.of(new StyledText.Run(content.value(), label.style())));
            styled(content, label.x(), y, Align.LEFT);
            return;
        }
        String value = content.value();
        if (label.mark() == Score.Mark.HARMONY) {
            HarmonyLayout.draw(this, value, label.x(), y, Align.LEFT, label.stacks(), label.style(), label.harmonyStructure());
            return;
        }
        var glyph = label.mark() == Score.Mark.DYNAMIC ? DynamicGlyph.find(value) : null;
        if (glyph != null) {
            boolean colored = label.style().argb() != NoteColors.BLACK;
            if (colored) color(label.style().argb());
            double scale = 4 * DynamicGlyph.scale(label.style());
            music(glyph.code, label.x(), y, scale * glyph.horizontalScale(label.style()), scale);
            if (colored) restore();
            return;
        }
        if (!value.isEmpty() && label.style().hasExplicitAppearance()) {
            styled(new StyledText(value, java.util.List.of(new StyledText.Run(value, label.style()))), label.x(), y, Align.LEFT);
            return;
        }
        if (label.mark() == Score.Mark.FINGERING && Fingering.draw(this, value, label.x(), y)) return;
        double x = label.x();
        Type type = switch (label.mark()) {
            case DYNAMIC -> new Type(2 * DynamicGlyph.scale(label.style()), true, true);
            case LEGATO -> new Type(1.5, true, false);
            case FINGERING -> new Type(1.65, false, false);
            case ENDING -> new Type(1.8, true, false);
            case TEMPO -> new Type(1.85, true, false);
            case SIGN, JUMP, REPEAT_MARKER, REPEAT_OPEN_MARKER, REPEAT_JUMP, NAVIGATION_WORDS, WORDS, STICKING, LEFT_GUITAR_FINGERING, RIGHT_GUITAR_FINGERING, GUITAR_HAMMER_FINGERING, STYLED_FINGERING, PLAY_TECHNIQUE, SYSTEM_TEXT, INSTRUMENT_CHANGE, EXPRESSION, EXTENSION ->
                    new Type(label.style().size(), label.style().bold(), label.style().italic());
            default -> new Type(1.8, false, true);
        };
        text(value, x, y, Align.LEFT, type, false);
    }

    private void bracket(Bracket b) {
        double x = b.x(), half = b.width() / 2;
        switch (b.join()) {
            case BRACE -> {
                // The brace glyph spans one em vertically. Stretch the height
                // independently so widely spaced staves keep a narrow waist.
                double height = b.bottom() - b.top();
                if (height > 0) music(0xe000, x - b.width(), b.bottom(), 4 * b.width() / .2774, height);
            }
            case SQUARE -> {
                segment(x, b.top(), x, b.bottom(), b.width());
                for (double y : new double[]{b.top(), b.bottom()}) segment(x - half, y, x + .5 + half, y, b.width());
            }
            case LINE -> segment(x, b.top() - .055, x, b.bottom() + .055, b.width());
            case BRACKET -> {
                segment(x, b.top() - .5 - half, x, b.bottom() + .5 + half, b.width());
                music(0xe003, x - half, b.top() - .5, 4);
                music(0xe004, x - half, b.bottom() + .5, 4);
            }
        }
    }

    static boolean roundJoins(String tag) { return tag.equals("TremoloBar") || tag.equals("StringTunings"); }

    static boolean roundCaps(String tag) {
        return tag.equals("Arpeggio") || tag.equals("DottedSlide") || roundJoins(tag);
    }
}

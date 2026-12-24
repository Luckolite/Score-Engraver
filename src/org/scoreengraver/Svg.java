package org.scoreengraver;

import java.util.Base64;
import static org.scoreengraver.Scene.*;

public final class Svg extends Drawing {
    private final StringBuilder out = new StringBuilder();

    private final boolean rhythmTags;
    private Svg(boolean rhythmTags) { this.rhythmTags = rhythmTags; }

    @Override String rhythmTag(String diagnostic, String ordinary) { return rhythmTags ? diagnostic : ordinary; }

    public static String render(Scene scene, byte[] font) {
        return render(scene, font, 0);
    }

    public static String render(Scene scene, byte[] font, double spaceMm) {
        return render(scene, font, spaceMm, false);
    }

    /** Audit-only SVG metadata; ordinary SVG output is unaffected. */
    static String renderRhythm(Scene scene, byte[] font) {
        return render(scene, font, 0, true);
    }

    private static String render(Scene scene, byte[] font, double spaceMm, boolean rhythmTags) {
        Svg svg = new Svg(rhythmTags);
        StringBuilder out = svg.out;
        out.append("<svg xmlns='http://www.w3.org/2000/svg'");
        if (spaceMm > 0)
            out.append(" width='").append(scene.width() * spaceMm).append("mm' height='")
                    .append(scene.height() * spaceMm).append("mm'");
        out.append(" viewBox='0 0 ").append(scene.width()).append(' ').append(scene.height()).append("'>")
                .append("<style>@font-face{font-family:music;src:url(data:font/otf;base64,")
                .append(Base64.getEncoder().encodeToString(font)).append(")}text{font-family:music}</style>")
                .append("<rect width='100%' height='100%' fill='white'/>");
        svg.draw(scene);
        return out.append("</svg>").toString();
    }

    private void startText(double x, double y, Align align) {
        out.append("<text x='").append(x).append("' y='").append(y).append("' ");
        if (align != Align.LEFT) out.append("text-anchor='").append(align == Align.CENTER ? "middle" : "end").append("' ");
    }

    private void font(Type type) {
        if (type.italic()) out.append("italic ");
        if (type.bold()) out.append("bold ");
        out.append(type.size()).append("px ").append(type.face() == Face.SANS ? "sans-serif" : "serif");
    }

    private void escaped(String value) {
        out.append(value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
    }

    private void inline(String value) {
        if (!Metronome.contains(value)) {
            escaped(value);
            return;
        }
        int start = 0;
        var runs = Metronome.MUSIC.matcher(value);
        while (runs.find()) {
            escaped(value.substring(start, runs.start()));
            out.append("<tspan style='font:").append(Metronome.SIZE).append("px music'>");
            runs.group().chars().forEach(code -> out.append("&#").append(code).append(';'));
            out.append("</tspan>");
            start = runs.end();
        }
        escaped(value.substring(start));
    }

    private void inlineNative(StyledText content, String value, Score.TextStyle style) {
        boolean measured = NativeTextAdvance.applies(content);
        int start = 0;
        for (int i = 0; i < value.length(); i++) {
            var glyph = content.inline(value.charAt(i), style);
            if (glyph == null) continue;
            nativePlain(value.substring(start, i), style, measured);
            out.append("<tspan style='font:").append(glyph.fontSize()).append("px music'");
            if (glyph.baselineShift() != 0) out.append(" baseline-shift='").append(-glyph.baselineShift()).append("'");
            if (glyph.aspect() != 1) out.append(" textLength='").append(glyph.advance()).append("' lengthAdjust='spacingAndGlyphs'");
            out.append(">&#").append((int) value.charAt(i)).append(";</tspan>");
            start = i + 1;
        }
        nativePlain(value.substring(start), style, measured);
    }

    private void nativePlain(String value, Score.TextStyle style, boolean measured) {
        if (value.isEmpty()) return;
        if (measured) out.append("<tspan textLength='").append(NativeTextAdvance.advance(value, style))
                .append("' lengthAdjust='spacingAndGlyphs'>");
        escaped(value);
        if (measured) out.append("</tspan>");
    }

    @Override void raster(Raster image) {
        out.append("<image class='Image' x='").append(image.x()).append("' y='").append(image.y())
                .append("' width='").append(image.width()).append("' height='").append(image.height())
                .append("' preserveAspectRatio='none' href='data:").append(image.asset().mime())
                .append(";base64,").append(Base64.getEncoder().encodeToString(image.asset().bytes())).append("'/>");
    }

    @Override void styled(StyledText content, double x, double y, Align align) {
        startText(x, y, align);
        out.append("xml:space='preserve'>");
        for (var run : content.runs()) {
            var style = run.style();
            out.append("<tspan style='font:");
            font(new Type(style.printedSize(), style.bold(), style.italic()));
            if (!style.families().isEmpty()) {
                out.append(";font-family:");
                for (String name : style.families()) {
                    out.append(TextFonts.generic(name) ? name : "&quot;" + name + "&quot;").append(',');
                }
                out.append("serif");
            }
            if (style.argb() != NoteColors.BLACK) {
                String rgb = Integer.toHexString(style.argb() | 0xff000000).substring(2);
                out.append(";fill:#").append(rgb).append(";color:#").append(rgb);
                if ((style.argb() >>> 24) != 255) out.append(";opacity:").append((style.argb() >>> 24) / 255.0);
            }
            out.append("'");
            if (style.baselineShift() != 0) out.append(" baseline-shift='").append(-style.baselineShift()).append("'");
            out.append(">");
            var rules = style.decoration();
            int spans = decoration("underline", rules.underline())
                    + decoration("overline", rules.overline()) + decoration("line-through", rules.strike());
            if (content.hasNativeMusic() || NativeTextAdvance.applies(content)) inlineNative(content, run.text(), style);
            else inline(run.text());
            for (int i = 0; i < spans; i++) out.append("</tspan>");
            out.append("</tspan>");
        }
        out.append("</text>");
    }

    private int decoration(String line, int count) {
        if (count == 0) return 0;
        out.append("<tspan style='text-decoration-line:").append(line);
        if (count > 1) out.append(";text-decoration-style:double");
        out.append(";text-decoration-thickness:.055em;text-decoration-skip-ink:none");
        if (line.equals("underline")) out.append(";text-underline-offset:.13em");
        out.append("'>");
        return 1;
    }

    private void musicScale(Type type, double y) {
        if (type.height() != type.size()) {
            double ratio = type.height() / type.size();
            out.append("transform='matrix(1 0 0 ").append(ratio).append(" 0 ").append(y * (1 - ratio)).append(")' ");
        }
    }

    @Override void text(String value, double x, double y, Align align, Type type, boolean halo) {
        if (type.face() == Face.MUSIC && value.length() == 1) {
            int backing = Notehead.backing(value.charAt(0));
            if (backing != 0) {
                startText(x, y, align);
                musicScale(type, y);
                out.append("aria-hidden='true' fill='white' font-size='").append(type.size())
                        .append("'>&#").append(backing).append(";</text>");
            }
        }
        startText(x, y, align);
        if (type.face() == Face.MUSIC) {
            if (!value.isEmpty()) {
                int code = value.charAt(0);
                if (code == 0xeaa4) out.append("class='Trill' ");
                if (code == 0xeaaf) out.append("class='Glissando' ");
                if ((code >= 0xe5d1 && code <= 0xe5d3) || (code >= 0xe5dd && code <= 0xe5df)) out.append("class='ChordLine' ");
                if (code == 0xeaa9 || code == 0xeaaa) out.append("class='Arpeggio' ");
                if (code == 0xeaad || code == 0xeaae) out.append("class='RollArrow' ");
            }
            double radius = value.length() == 1 ? Notehead.radius(value.charAt(0)) : 0;
            musicScale(type, y);
            double weight = value.length() == 1 ? Notehead.outlineWeight(value.charAt(0)) : 0;
            if (weight > 0) out.append("stroke='currentColor' stroke-linejoin='round' stroke-width='")
                    .append(weight * type.size() / 4).append("' ");
            if (radius > 0) out.append("data-head-radius='").append(radius).append("' ");
            out.append("font-size='").append(type.size()).append("'>");
            value.codePoints().forEach(code -> out.append("&#").append(code).append(';'));
        } else {
            out.append("xml:space='preserve' style='font:");
            font(type);
            if (halo) out.append(";paint-order:stroke;stroke:white;stroke-width:.28");
            out.append("'>");
            inline(value);
        }
        out.append("</text>");
    }

    @Override void beginSemanticGroup(String tag) {
        out.append("<g class='").append(tag).append("'>");
    }

    @Override void endSemanticGroup() { out.append("</g>"); }

    @Override void rotate(double x, double y, double angle) {
        colorStates.push(colored);
        out.append("<g transform='translate(").append(x).append(' ').append(y)
                .append(") rotate(").append(angle * (180 / Math.PI)).append(")'>");
    }

    @Override void scale(double x, double y, double factor) {
        colorStates.push(colored);
        out.append("<g data-staff-scale='").append(factor).append("' transform='translate(")
                .append(x).append(' ').append(y).append(") scale(").append(factor).append(")'>");
    }

    private record ClipKey(java.util.List<HorizontalClip> ranges, double top, double bottom) {}
    private final java.util.Map<ClipKey, String> clipIds = new java.util.HashMap<>();

    @Override void clip(java.util.List<HorizontalClip> ranges, double top, double bottom) {
        colorStates.push(colored);
        var key = new ClipKey(ranges, top, bottom);
        String id = clipIds.get(key);
        if (id == null) {
            id = "clip-x-" + (clipIds.size() + 1);
            clipIds.put(key, id);
            out.append("<defs><clipPath id='").append(id).append("' clipPathUnits='userSpaceOnUse'>");
            for (HorizontalClip range : ranges)
                out.append("<rect x='").append(range.left()).append("' y='").append(top)
                        .append("' width='").append(range.right() - range.left()).append("' height='").append(bottom - top)
                        .append("'/>");
            out.append("</clipPath></defs>");
        }
        out.append("<g clip-path='url(#").append(id).append(")'>");
    }

    private boolean colored;
    private final java.util.ArrayDeque<Boolean> colorStates = new java.util.ArrayDeque<>();

    @Override void color(int argb) {
        colorStates.push(colored);
        String rgb = "#" + Integer.toHexString(argb | 0xff000000).substring(2);
        out.append("<g fill='").append(rgb).append("' color='").append(rgb).append("'");
        int alpha = argb >>> 24;
        if (alpha != 255) out.append(" opacity='").append(alpha / 255.0).append("'");
        out.append('>');
        colored = true;
    }

    @Override void restore() {
        out.append("</g>");
        colored = colorStates.pop();
    }

    @Override void begin(String tag, double stroke, boolean filled, StrokePattern pattern) {
        out.append("<path ");
        if (!tag.isEmpty()) out.append("class='").append(tag).append("' ");
        if (!filled) out.append("fill='none' ");
        if (stroke > 0) out.append("stroke='").append(colored ? "currentColor" : "black")
                .append("' stroke-width='").append(stroke).append("' ");
        if ((filled || roundJoins(tag)) && stroke > 0) out.append("stroke-linejoin='round' ");
        if (roundCaps(tag) || pattern.cap() == StrokePattern.Cap.ROUND) out.append("stroke-linecap='round' ");
        if (pattern.cap() == StrokePattern.Cap.SQUARE) out.append("stroke-linecap='square' ");
        if (!pattern.solid()) out.append("stroke-dasharray='").append(pattern.ink()).append(' ')
                .append(pattern.gap()).append("' ");
        out.append("d='");
    }

    @Override void move(double x, double y) { out.append('M').append(x).append(' ').append(y); }
    @Override void line(double x, double y) { out.append('L').append(x).append(' ').append(y); }
    @Override void cubic(double ax, double ay, double bx, double by, double x, double y) {
        out.append('C').append(ax).append(' ').append(ay).append(' ').append(bx).append(' ').append(by)
                .append(' ').append(x).append(' ').append(y);
    }
    @Override void close() { out.append('Z'); }
    @Override void end() { out.append("'/>"); }
}

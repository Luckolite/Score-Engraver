package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;

/** Compare drawn symbol inventory to MuseScore or tagged reference SVG. Geometry is evaluated separately. */
public final class Reference {
    private static String category(Ink ink) {
        if (ink instanceof Caption c) return switch (c.role()) {
            case LYRIC -> "Lyrics";
            case INSTRUMENT -> "InstrumentName";
            case MEASURE -> "MeasureNumber";
            default -> "";
        };
        if (ink instanceof Modulation) return "Tempo";
        if (ink instanceof Raster) return "Image";
        if (ink instanceof Diagram d) return d.name().isBlank() ? "" : "Harmony";
        if (ink instanceof TremoloBarStroke) return "TremoloBar";
        if (ink instanceof SymbolMark symbol) return symbol.role().tag;
        if (ink instanceof Arpeggio) return "Arpeggio";
        if (ink instanceof BendStroke b && b.shape() != BendStroke.Shape.LOCAL) return "GuitarBendSegment";
        if (ink instanceof Slide s) return s.style().shape() == Score.SlideStyle.Shape.GLISSANDO ? "GlissandoSegment" : "ChordLine";
        if (ink instanceof Curve c) return switch (c.kind()) {
            case TIE -> "TieSegment";
            case LET_RING -> "LaissezVibSegment";
            default -> "SlurSegment";
        };
        if (ink instanceof Label label) return switch (label.mark()) {
            case FINGERING, LEFT_GUITAR_FINGERING, RIGHT_GUITAR_FINGERING, GUITAR_HAMMER_FINGERING, STYLED_FINGERING -> "Fingering";
            case SIGN, REPEAT_MARKER, REPEAT_OPEN_MARKER -> "Marker";
            case JUMP, REPEAT_JUMP -> "Jump";
            case LEGATO -> "Legato";
            case HARMONY -> "Harmony";
            case TEMPO -> "Tempo";
            case DYNAMIC -> "Dynamic";
            case EXPRESSION -> "Expression";
            case WORDS, NAVIGATION_WORDS -> "StaffText";
            case STICKING -> "Sticking";
            case PLAY_TECHNIQUE -> "PlayTechAnnotation";
            case STRING_TUNINGS -> "StringTunings";
            case EXTENSION -> "TextLineSegment";
            case SYSTEM_TEXT -> "SystemText";
            case INSTRUMENT_CHANGE -> "InstrumentChange";
            case ENDING -> "EndingLabel";
            case REHEARSAL -> "RehearsalMark";
            default -> throw new AssertionError("Unexpected label");
        };
        if (ink instanceof ExtensionLine line) return switch (line.kind()) {
            case PEDAL, PEDAL_HOOK -> "PedalSegment";
            case DASHES, SOLID, BRACKET, NATIVE_TEXT -> "TextLineSegment";
            default -> ""; // Trill waves are repeated glyph paths in MuseScore. SpanAudit checks the line.
        };
        if (ink instanceof Ottava) return "OttavaSegment";
        if (ink instanceof Hairpin) return "HairpinSegment";
        if (ink instanceof Bracket) return "Bracket";
        if (ink instanceof TabNumber) return "Note";
        if (ink instanceof Beam b) return switch (b.stroke()) {
            case BEAM -> "Beam";
            case TREMOLO -> "TremoloSingleChord";
            case ALTERNATING -> "TremoloTwoChord";
            case TAB_HALF -> "Stem";
        };
        if (ink instanceof Line l && l.x() != l.endX() && l.y() != l.endY()) return "StemSlash";
        if (ink instanceof Glyph g) {
            int code = g.code();
            if (code == 0xe22a) return "TremoloSingleChord";
            if (NativeVibrato.glyph(code) != null) return "VibratoSegment";
            if (code >= 0xe240 && code <= 0xe24f) return "Hook";
            if (code == HeadParentheses.OPEN || code == HeadParentheses.CLOSE) return "Parenthesis";
            if (Notehead.radius(code) > 0) return "Note";
            if (g.rest()) return "Rest";
            var symbol = Articulations.symbol(code);
            if (symbol != null) return symbol.ornament() ? "Ornament" : "Articulation";
            if (code >= 0xe4ce && code <= 0xe4d5) return "Breath";
            if (code >= 0xe4c0 && code <= 0xe4cd || code == 0xe4d6) return "Fermata";
            if (StringTechnique.isSign(code)) return "Articulation";
            if (g.noteAccidental()) return "Accidental";
            if (code == 0xe1e7) return "NoteDot";
            if (code == 0xe650 || code == 0xe655) return "PedalSegment";
            if (code == 0xe566) return "Ornament";
        }
        return "";
    }

    private record Result(int pages, int referencePages, int pageErrors, int scoreErrors) {
        boolean exact() { return pages == referencePages && pageErrors == 0; }
    }

    /** Send one score at a time to geometry.py without keeping a second SVG library on disk. */
    private static void streamPages(Path manifest, boolean roster, boolean rhythm, Pagination.Fill fill,
                                    Main.LastSystem ending) throws Exception {
        var out = new java.io.DataOutputStream(new java.io.BufferedOutputStream(System.out));
        for (String row : Files.readAllLines(manifest)) {
            if (row.isBlank()) continue;
            var score = ending.apply(ScoreFiles.read(Path.of(row.split("\t", 2)[0])));
            var layout = Layout.prepare(score, score.paper());
            if (roster) {
                int count = score.staves().size();
                boolean fixed = layout.boxes().stream().allMatch(box -> box.visibleStaves() == count);
                out.writeInt(fixed ? count : 0);
            }
            var pages = layout.pages(fill);
            out.writeInt(pages.size());
            for (var page : pages) {
                String rendered = rhythm ? Svg.renderRhythm(page.scene(), new byte[0]) : Svg.render(page.scene(), new byte[0]);
                byte[] svg = rendered.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                out.writeInt(svg.length);
                out.write(svg);
            }
            out.flush();
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length >= 2 && args.length <= 4 && (args[0].equals("--stream")
                || args[0].equals("--stream-roster") || args[0].equals("--stream-rhythm"))) {
            var fill = args.length >= 3 ? Pagination.Fill.valueOf(args[2]) : Pagination.Fill.SOURCE;
            var ending = args.length == 4 ? Main.LastSystem.valueOf(args[3]) : Main.LastSystem.SOURCE;
            streamPages(Path.of(args[1]), args[0].equals("--stream-roster"), args[0].equals("--stream-rhythm"), fill, ending);
            return;
        }
        if (args.length == 2 && args[0].equals("--batch")) {
            int total = 0, exact = 0, aggregate = 0, references = 0;
            for (String row : Files.readAllLines(Path.of(args[1]))) {
                if (row.isBlank()) continue;
                String[] files = row.split("\t");
                Result result = compare(files, files.length, true, "Input " + ++total + " ");
                references += result.referencePages;
                if (result.exact()) exact++;
                if (result.scoreErrors == 0) aggregate++;
            }
            System.out.printf("%d/%d exact, %d/%d aggregate across %d reference pages%n",
                    exact, total, aggregate, total, references);
            if (total == 0 || exact != total) throw new AssertionError("Incomplete reference match");
            return;
        }
        boolean strict = args.length > 0 && args[args.length - 1].equals("--pages");
        Result result = compare(args, args.length - (strict ? 1 : 0), strict, "");
        if (strict ? !result.exact() : result.scoreErrors > 0) throw new AssertionError("Reference mismatch");
        System.out.println(result.pages + " pages matched" + (strict ? " individually" : " in aggregate"));
    }

    private static Result compare(String[] args, int last, boolean strict, String label) throws Exception {
        if (last < 2) throw new IllegalArgumentException("Input score followed by reference SVG pages");
        var score = ScoreFiles.read(Path.of(args[0]));
        var pages = Layout.pages(score, score.paper());
        boolean nativeInput = args[0].toLowerCase(java.util.Locale.ROOT).matches(".*\\.msc[xz]");
        boolean aligned = pages.size() == last - 1;
        if (strict && !aligned)
            System.err.printf("%sPages %d, reference %d%n", label, pages.size(), last - 1);
        Map<String, Integer> expected = new TreeMap<>(), observed = new TreeMap<>();
        int pageErrors = 0;
        for (int i = 1; i < last; i++) {
            Map<String, Integer> reference = new TreeMap<>();
            readPage(Path.of(args[i]), reference);
            reference.forEach((key, n) -> expected.merge(key, n, Integer::sum));
            if (strict && aligned) {
                Map<String, Integer> actual = new TreeMap<>();
                count(pages.get(i - 1).scene(), actual);
                actual.forEach((key, n) -> observed.merge(key, n, Integer::sum));
                pageErrors += differences(reference, actual, label + "Page " + i, nativeInput);
            }
        }
        if (!strict || !aligned) for (var page : pages) count(page.scene(), observed);
        return new Result(pages.size(), last - 1, pageErrors, differences(expected, observed, label + "Score", nativeInput));
    }

    static void readPage(Path pathName, Map<String, Integer> reference) throws Exception {
        try (var input = Files.newInputStream(pathName)) {
            var nodes = Xml.parse(input).getElementsByTagName("*");
            var rolls = new RollPaths();
            var wedges = new WedgePaths();
            for (int j = 0; j < nodes.getLength(); j++) {
                var tag = nodes.item(j).getAttributes().getNamedItem("class");
                if (tag != null && tag.getNodeValue().equals("OttavaSegment")
                        && !nodes.item(j).getNodeName().equals("path")) continue;
                if (tag == null) continue;
                String name = tag.getNodeValue();
                // A TAB bend exports an unfilled curve and a separate filled arrowhead.
                if (name.equals("GuitarBendSegment") && nodes.item(j) instanceof org.w3c.dom.Element path
                        && !"none".equals(path.getAttribute("fill"))) continue;
                // A single-chord path can contain several disconnected strokes.
                if ((name.equals("TremoloSingleChord") || name.equals("TremoloTwoChord"))
                        && nodes.item(j) instanceof org.w3c.dom.Element path) {
                    int strokes = (int) path.getAttribute("d").chars().filter(c -> c == 'M' || c == 'm').count();
                    reference.merge(name, strokes, Integer::sum);
                    continue;
                }
                // MuseScore associates the round augmentation dot under TAB with its stem.
                if (name.equals("Stem") && nodes.item(j) instanceof org.w3c.dom.Element stem
                        && stem.getNodeName().equals("path") && stem.getAttribute("d").matches(
                        "M0,0( C[-0-9.eE+, ]+){4}0,0")) name = "NoteDot";
                if (name.equals("Tuplet") && nodes.item(j).getNodeName().equals("polyline"))
                    name = "TupletBracket";
                if ((name.equals("Tempo") || name.equals("Note")) && nodes.item(j) instanceof org.w3c.dom.Element mask
                        && "#ffffff".equalsIgnoreCase(mask.getAttribute("fill"))) continue;
                // Unfinished legacy slurs may export as a single move with no drawn segment.
                if (name.equals("SlurSegment") && nodes.item(j) instanceof org.w3c.dom.Element path
                        && path.getAttribute("d").matches("[Mm][-0-9.eE+, ]+")) continue;
                if (name.equals("HairpinSegment") && wedges.secondArm((org.w3c.dom.Element) nodes.item(j))) continue;
                if (name.equals("Arpeggio") && rolls.continues((org.w3c.dom.Element) nodes.item(j))) continue;
                // Transparent reference groups keep their class but draw no paths.
                if (nodes.item(j) instanceof org.w3c.dom.Element group && group.getNodeName().equals("g")
                        && group.getElementsByTagName("*").getLength() == 0) continue;
                reference.merge(switch (name) {
                    case "MultiMeasureRest" -> "Rest";
                    case "TabNoteHead" -> "NoteHead";
                    default -> name;
                }, 1, Integer::sum);
            }
        }
    }

    /** A wedge open at both ends exports as two opposed lines with one horizontal span. */
    private static final class WedgePaths {
        private double[] first;

        boolean secondArm(org.w3c.dom.Element path) {
            String[] values = path.getAttribute("points").trim().split("[, ]+");
            if (values.length != 4) {
                first = null;
                return false;
            }
            double[] line = java.util.Arrays.stream(values).mapToDouble(Double::parseDouble).toArray();
            if (first != null && first[0] == line[0] && first[2] == line[2]
                    && Math.abs(first[1] + line[1] - first[3] - line[3]) < .1
                    && (first[1] - line[1]) * (first[3] - line[3]) > 0) {
                first = null;
                return true;
            }
            first = line;
            return false;
        }
    }

    /** MuseScore emits each wave of a rolled chord as a separate rotated glyph. */
    private static final class RollPaths {
        private double lastX = Double.NaN, lastY;

        boolean continues(org.w3c.dom.Element element) {
            String transform = element.getAttribute("transform");
            if (!transform.startsWith("matrix(") || !transform.endsWith(")")) {
                lastX = Double.NaN;
                return false;
            }
            String[] values = transform.substring(7, transform.length() - 1).split("[, ]+");
            double x = Double.parseDouble(values[4]), y = Double.parseDouble(values[5]);
            double scale = Math.abs(Double.parseDouble(values[1]));
            // One wave is about 73 unscaled SVG units in the reference font.
            double step = Math.abs(y - lastY);
            boolean adjacent = x == lastX && step > 50 * scale && step < 95 * scale;
            lastX = x;
            lastY = y;
            return adjacent;
        }
    }

    static void count(Scene scene, Map<String, Integer> actual) {
        for (Ink ink : Scene.leaves(scene.ink(), false).toList()) {
            if (ink instanceof ExtensionFragment fragment) {
                countExtension(fragment, actual);
                continue;
            }
            if (ink instanceof AmbitusMark range) {
                int accidents = (int) range.parts().stream().filter(p -> p instanceof Glyph g && g.noteAccidental()).count();
                actual.merge("Ambitus", range.parts().size() - accidents, Integer::sum);
                actual.merge("Accidental", accidents, Integer::sum);
                continue;
            }
            // MuseScore exports a path per alternating text and metronome run.
            int paths = 1;
            if (ink instanceof Label l && Metronome.contains(l.value())) {
                var beats = Metronome.MUSIC.matcher(l.value());
                int cursor = 0;
                paths = 0;
                while (beats.find()) {
                    if (!l.value().substring(cursor, beats.start()).isBlank()) paths++;
                    paths++;
                    cursor = beats.end();
                }
                if (!l.value().substring(cursor).isBlank()) paths++;
            }
            if (ink instanceof BendStroke b && b.shape() == BendStroke.Shape.TAB && !b.label().isEmpty())
                actual.merge("GuitarBendText", 1, Integer::sum);
            if (ink instanceof TabNumber number && number.parentheses())
                actual.merge("Parenthesis", 2, Integer::sum);
            // A square or hooked staff bracket emits a shaft and two separate ends.
            if (ink instanceof Bracket b && (b.join() == Score.Join.SQUARE || b.join() == Score.Join.BRACKET))
                paths = 3;
            if (ink instanceof Label l && l.mark() == Score.Mark.STRING_TUNINGS)
                paths = l.value().isEmpty() ? 1 : 2 * l.value().split("[\\n\\t]").length;
            if (ink instanceof Label l && l.style().enclosure().visible()) paths = 2; // frame and text
            if (ink instanceof Label l && Navigation.nativeMark(l.mark()))
                paths = Navigation.pathCount(l.content()) + (l.style().enclosure().visible() ? 1 : 0);
            if (ink instanceof ExtensionLine line) {
                // Each pedal notch joins two native segments. A trill sign
                // leading a wave belongs to the spanner, not a standalone ornament.
                paths += line.changes().size();
                if (line.start() && line.kind() == Score.Extension.Kind.TRILL)
                    actual.merge("Ornament", -1, Integer::sum);
            }
            if (ink instanceof TupletMark t) {
                if (!t.label().isEmpty()) actual.merge("Tuplet", 1, Integer::sum);
                if (t.bracket()) actual.merge("TupletBracket", t.label().isEmpty() ? 1 : 2, Integer::sum);
            } else if (ink instanceof MultiRest r) {
                // Count the rest glyphs or H-bar strokes, then the printed digits.
                actual.merge("MultiMeasureRest", 1, Integer::sum);
                int marks = r.symbols() ? MultiRestStyle.symbolCount(r.count()) : r.masked() ? 4 : 3;
                actual.merge("MMRest", marks + (r.numbered() ? Integer.toString(r.count()).length() : 0), Integer::sum);
            } else actual.merge(category(ink), paths, Integer::sum);
        }
    }

    private static void countExtension(ExtensionFragment fragment, Map<String, Integer> actual) {
        if (fragment.kind().family() == Score.Extension.Kind.PEDAL) {
            boolean label = false;
            for (Ink part : fragment.parts()) {
                if (part instanceof ExtensionLine line) {
                    if (label) { actual.merge("PedalSegment", 1, Integer::sum); label = false; }
                    int paths = 1 + line.changes().size();
                    if (!line.line().stroke().solid()) {
                        if (!line.line().start().equals(DirectionLine.End.NONE)) paths++;
                        if (!line.line().end().equals(DirectionLine.End.NONE)) paths++;
                    }
                    actual.merge("PedalSegment", paths, Integer::sum);
                } else label = true;
            }
            if (label) actual.merge("PedalSegment", 1, Integer::sum);
            return;
        }
        String name = NativeTrill.nativeKind(fragment.kind()) ? "TrillSegment"
                : fragment.kind().family() == Score.Extension.Kind.VIBRATO ? "VibratoSegment"
                : fragment.number().startsWith("hairpin:") ? "HairpinSegment"
                : NativeInstructionLine.sourceType(fragment.number()) + "Segment";
        for (Ink part : fragment.parts()) {
            if (part instanceof Glyph glyph && glyph.accidental()) {
                actual.merge(category(part), 1, Integer::sum);
                continue;
            }
            int paths = 1;
            if (part instanceof ExtensionLine line) {
                if (!line.line().start().equals(DirectionLine.End.NONE)) paths++;
                if (!line.line().end().equals(DirectionLine.End.NONE)) paths++;
            }
            actual.merge(name, paths, Integer::sum);
        }
    }

    private static int differences(Map<String, Integer> reference, Map<String, Integer> actual, String scope, boolean nativeInput) {
        int errors = 0;
        // Tagged references group the strokes of each beam and emit different mark classes.
        // Compare only shapes with a one-to-one counterpart in the tagged export.
        boolean tagged = reference.containsKey("StaffSymbol");
        String[] symbols = tagged ? new String[]{"Note", "Rest", "SlurSegment", "TieSegment", "Dynamic", "HairpinSegment"}
                : new String[]{"Note", "Rest", "NoteDot", "Parenthesis", "Accidental", "SlurSegment", "TieSegment", "LaissezVibSegment",
                "StemSlash", "Hook", "Beam", "TremoloSingleChord", "TremoloTwoChord", "Articulation", "Ornament", "Tempo", "Dynamic",
                "StaffText", "Sticking", "PlayTechAnnotation", "StringTunings", "SystemText", "InstrumentChange", "HairpinSegment", "RehearsalMark", "Expression", "Tuplet", "TupletBracket", "OttavaSegment", "TextLineSegment", "PedalSegment", "Bracket", "Lyrics", "Fermata", "Breath", "Fingering", "GlissandoSegment", "ChordLine", "GuitarBendSegment", "GuitarBendText", "TremoloBar", "Ambitus", "Arpeggio", "MMRest", "Image"};
        if (nativeInput && !tagged) {
            String[] nativeSymbols = {"TrillSegment", "VibratoSegment", "LetRingSegment", "PalmMuteSegment",
                    "RasgueadoSegment", "HarmonicMarkSegment", "GradualTempoChangeSegment", "Symbol", "Marker", "Jump"};
            int original = symbols.length;
            symbols = java.util.Arrays.copyOf(symbols, original + nativeSymbols.length);
            System.arraycopy(nativeSymbols, 0, symbols, original, nativeSymbols.length);
        }
        for (String key : symbols) {
            String name = tagged ? switch (key) {
                case "Note" -> "NoteHead";
                case "Dynamic" -> "DynamicText";
                case "SlurSegment" -> "Slur";
                case "TieSegment" -> "Tie";
                case "HairpinSegment" -> "Hairpin";
                default -> key;
            } : key;
            int count = actual.getOrDefault(key, 0), target = reference.getOrDefault(name, 0);
            if (tagged && key.equals("Rest")) count += actual.getOrDefault("MultiMeasureRest", 0);
            if (count != target) {
                System.err.printf("%s %d, reference %d%n", scope + " " + key, count, target);
                errors++;
            }
        }
        return errors;
    }
}

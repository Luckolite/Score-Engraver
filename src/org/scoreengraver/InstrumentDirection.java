package org.scoreengraver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static java.util.Map.entry;
import static org.scoreengraver.Expressions.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Instrument directions that use a music glyph or a composed registration diagram. */
final class InstrumentDirection {
    private InstrumentDirection() {}

    record Symbol(int code, double width, double height, double descent, double left) {
        Symbol(int code, double width, double height, double descent) { this(code, width, height, descent, 0); }
        Symbol(int code, double width, double height) { this(code, width, height, 0); }
    }
    private static final Map<String, Symbol> SYMBOLS = new HashMap<>(Map.ofEntries(
            entry("pluckedDamp", new Symbol(0xe638, 1.3, 1.3)),
            entry("pluckedDampAll", new Symbol(0xe639, 1.39, 1.38)),
            entry("staffDivideArrowDown", new Symbol(0xe00b, 2.104, 2.104)),
            entry("staffDivideArrowUp", new Symbol(0xe00c, 2.104, 2.104, -1.896)),
            entry("staffDivideArrowUpDown", new Symbol(0xe00d, 2.104, 4.072)),
            entry("miscEyeglasses", new Symbol(0xec62, 4.66, 2)),
            entry("analyticsHauptstimme", new Symbol(0xe860, 2.83, 3)),
            entry("analyticsNebenstimme", new Symbol(0xe861, 2.83, 3.01)),
            entry("analyticsStartStimme", new Symbol(0xe862, 1.2, 3)),
            entry("analyticsEndStimme", new Symbol(0xe863, 1.2, 3)),
            entry("analyticsTheme", new Symbol(0xe864, 2.972, 2.048)),
            entry("analyticsThemeRetrograde", new Symbol(0xe865, 2.972, 2.048)),
            entry("analyticsThemeRetrogradeInversion", new Symbol(0xe866, 2.972, 2.048)),
            entry("analyticsThemeInversion", new Symbol(0xe867, 2.972, 2.048)),
            entry("analyticsTheme1", new Symbol(0xe868, 1.7, 2.008)),
            entry("analyticsInversion1", new Symbol(0xe869, 1.7, 2.008)),
            entry("analyticsChoralmelodie", new Symbol(0xe86a, 5.008, 3)),
            entry("analyticsHauptrhythmus", new Symbol(0xe86b, 5.056, 3)),
            entry("conductorStrongBeat", new Symbol(0xe890, 1.596, 4.096)),
            entry("conductorLeftBeat", new Symbol(0xe891, .796, 4.096)),
            entry("conductorRightBeat", new Symbol(0xe892, .796, 4.096)),
            entry("conductorWeakBeat", new Symbol(0xe893, 1.6, 4.1)),
            entry("conductorBeat2Simple", new Symbol(0xe894, 2.872, 2.012, 0, -.004)),
            entry("conductorBeat3Simple", new Symbol(0xe895, 2.44, 2.008)),
            entry("conductorBeat4Simple", new Symbol(0xe896, 2.024, 2.02)),
            entry("conductorBeat2Compound", new Symbol(0xe897, 2.876, 2.012)),
            entry("conductorBeat3Compound", new Symbol(0xe898, 2.44, 2.008)),
            entry("conductorBeat4Compound", new Symbol(0xe899, 2.02, 2.02)),
            entry("conductorUnconducted", new Symbol(0xe89a, 1.6, 4.08)),
            entry("pictEmptyTrap", new Symbol(0xe6a9, 4.784, 3.12)),
            entry("pictBeaterBox", new Symbol(0xe7eb, 1.568, 3.62, .32))));
    private static final Map<Integer, Symbol> GLYPHS = new HashMap<>();
    private static final Map<Integer, String> NAMES = new HashMap<>();

    static {
        Percussion.register(SYMBOLS);
        Fingering.register(SYMBOLS);
        DynamicGlyph.register(SYMBOLS);
        NotationComponents.register(SYMBOLS);
        StringTechnique.SIGNS.forEach((name, s) -> SYMBOLS.put(name,
                new Symbol(s.code(), s.width(), s.ascent() + s.descent(), s.descent(), s.left())));
        ranks("RH3", 0xe8a0, "Piccolo Clarinet UpperTremolo8 LowerTremolo8 Bassoon Oboe Violin ImitationMusette "
                + "AuthenticMusette Organ Harmonium Bandoneon Accordion Master TwoChoirs TremoloLower8ve "
                + "TremoloUpper8ve DoubleTremoloLower8ve DoubleTremoloUpper8ve FullFactory");
        ranks("RH4", 0xe8b4, "Soprano Alto Tenor Master SoftBass SoftTenor BassAlto");
        ranks("LH2", 0xe8bb, "8Round 16Round 8Plus16Round MasterRound MasterPlus16Round FullMasterRound");
        ranks("LH3", 0xe8c1, "8Square 2Square Double8Square 2Plus8Square TuttiSquare");
        SYMBOLS.forEach((name, symbol) -> {
            GLYPHS.put(symbol.code(), symbol);
            NAMES.put(symbol.code(), name);
        });
    }

    private static void ranks(String hand, int code, String stops) {
        for (String stop : stops.split(" ")) {
            SYMBOLS.put("accdn" + hand + "Ranks" + stop, stop.endsWith("Square")
                    ? new Symbol(code, 2.56, 3.14) : new Symbol(code, 3.13, 3.13));
            code++;
        }
    }

    static Symbol glyph(int code) {
        if (code < 0xe000 || code > 0xf8ff) return null;
        var symbol = GLYPHS.get(code);
        // Beat units keep Metronome's dedicated layout and copied-text semantics.
        return symbol != null || code >= 0xeca0 && code <= 0xecb7 ? symbol : SmuflGlyphs.find(code);
    }

    static String characterClass() {
        var codes = new StringBuilder();
        GLYPHS.keySet().forEach(codes::appendCodePoint);
        return codes.append(SmuflGlyphData.CHARACTER_CLASS).toString();
    }

    static String inline(String name) {
        var symbol = find(name);
        return symbol == null ? "" : Character.toString(symbol.code());
    }

    // Keep inline signs meaningful when copying a cue from the PDF.
    static String caption(int code) {
        var dynamic = DynamicGlyph.code(code);
        if (dynamic != null) return dynamic.text;
        String finger = Fingering.caption(code);
        if (finger != null) return finger;
        String component = NotationComponents.caption(code);
        if (component != null) return component;
        String name = NAMES.get(code);
        if (name == null) name = SmuflGlyphs.name(code);
        if (name == null) return Character.toString(code);
        return switch (name) {
            case "dynamicCrescendoHairpin" -> "<";
            case "dynamicDiminuendoHairpin" -> ">";
            case "dynamicMessaDiVoce" -> "<>";
            case "dynamicNienteForHairpin" -> "niente";
            case "dynamicHairpinParenthesisLeft" -> "(";
            case "dynamicHairpinParenthesisRight" -> ")";
            case "dynamicHairpinBracketLeft" -> "[";
            case "dynamicHairpinBracketRight" -> "]";
            case "dynamicCombinedSeparatorColon" -> ":";
            case "dynamicCombinedSeparatorHyphen" -> "-";
            case "dynamicCombinedSeparatorSpace" -> " ";
            case "dynamicCombinedSeparatorSlash" -> "/";
            case "pictXyl" -> "xylophone";
            case "pictMar" -> "marimba";
            default -> name.replaceFirst("^(pict|misc|strings|plucked)", "")
                    .replaceFirst("^accdn", "accordion ")
                    .replaceAll("(?<=[a-z])(?=[A-Z])", " ").toLowerCase(java.util.Locale.ROOT);
        };
    }

    static double descent(String text) {
        double depth = 0;
        for (int i = 0; i < text.length(); i++) {
            var symbol = glyph(text.charAt(i));
            if (symbol != null) depth = Math.max(depth, symbol.descent());
        }
        return depth * Metronome.SIZE / 4;
    }

    // The music run is drawn at a fixed height regardless of the surrounding font size.
    static double extraWidth(String text, double size) {
        double extra = 0;
        for (int i = 0; i < text.length(); i++) {
            var symbol = glyph(text.charAt(i));
            if (symbol != null) extra += Math.max(0, symbol.width() * Metronome.SIZE / 4 - size);
        }
        return extra;
    }

    static Symbol find(String name) {
        return SYMBOLS.get(name);
    }

    static Symbol literal(String name) {
        if (name.isEmpty()) return null;
        var specialized = find(name);
        return specialized == null ? SmuflGlyphs.find(name) : specialized;
    }

    static void musicXml(Element item, Time time, List<Direction> out, String placement) {
        String symbol = switch (item.getTagName()) {
            case "staff-divide" -> switch (item.getAttribute("type")) {
                case "down" -> "staffDivideArrowDown";
                case "up" -> "staffDivideArrowUp";
                case "up-down" -> "staffDivideArrowUpDown";
                default -> "";
            };
            case "harp-pedals" -> pedals(item, false);
            case "accordion-registration" -> "accordion:" + (has(item, "accordion-high") ? 1 : 0)
                    + Math.max(0, Math.min(3, number(item, "accordion-middle", 0)))
                    + (has(item, "accordion-low") ? 1 : 0);
            case "damp" -> "pluckedDamp";
            case "damp-all" -> "pluckedDampAll";
            case "string-mute" -> "off".equals(item.getAttribute("type")) ? "stringsMuteOff" : "stringsMuteOn";
            case "eyeglasses" -> "miscEyeglasses";
            case "principal-voice" -> {
                String sign = item.getAttribute("symbol");
                if (sign.equals("none")) yield "";
                if (item.getAttribute("type").equals("stop")) yield "analyticsEndStimme";
                yield switch (sign) {
                    case "Hauptstimme" -> "analyticsHauptstimme";
                    case "Nebenstimme" -> "analyticsNebenstimme";
                    default -> "analyticsStartStimme";
                };
            }
            default -> "";
        };
        String override = item.getAttribute("smufl");
        if (literal(override) != null) symbol = override;
        if (!symbol.isEmpty()) {
            double normal = symbol.startsWith("pict") ? .78 : 1;
            out.add(MarkAppearance.symbolDirection(time, Mark.INSTRUMENT_SYMBOL, symbol, placement.equals("below"), item, normal, false));
        }
        else if (item.getTagName().equals("scordatura")) {
            String tuning = scordatura(item);
            if (!tuning.isEmpty()) out.add(new Direction(time, Mark.WORDS, tuning, placement.equals("below"),
                    TextStyle.standard(Mark.WORDS).withSize(1.5)));
        } else if (item.getTagName().equals("other-direction") && !item.getTextContent().isBlank())
            out.add(new Direction(time, Mark.WORDS, item.getTextContent().strip(), placement.equals("below"),
                    Enclosure.musicXml(item, false)));
    }

    // Keep the supplied string order and octaves. A partial tuning may omit
    // both unchanged strings and string numbers, so never infer either.
    private static String scordatura(Element item) {
        var result = new StringBuilder();
        int count = 0;
        for (Element accord : children(item, "accord")) {
            String step = text(accord, "tuning-step"), octave = text(accord, "tuning-octave");
            if (step.length() != 1 || !"ABCDEFG".contains(step) || octave.isEmpty()) continue;
            if (count > 0) result.append(count % 4 == 0 ? "\n" : "   ");
            count++;
            String number = accord.getAttribute("string").strip();
            if (!number.isEmpty()) {
                String sign = inline("guitarString" + number);
                result.append(sign.isEmpty() ? number : sign).append(" = ");
            }
            result.append(step);
            String raw = text(accord, "tuning-alter", "0");
            if (raw.contains("e") || raw.contains("E")) throw new IllegalArgumentException("Invalid tuning alteration");
            var alter = new java.math.BigDecimal(raw).stripTrailingZeros();
            switch (alter.toString()) {
                case "0" -> result.append(octave);
                case "1", "2" -> result.append("\u266f".repeat(alter.intValue())).append(octave);
                case "-1", "-2" -> result.append("\u266d".repeat(-alter.intValue())).append(octave);
                default -> result.append(octave).append(alter.signum() > 0 ? " (+" : " (")
                        .append(alter.movePointRight(2).toPlainString()).append("\u00a2)");
            }
        }
        return result.toString();
    }

    static void nativeHarp(Element item, Time time, List<Direction> out, String placement, Element defaults) {
        boolean diagram = number(item, "isDiagram", 1) != 0;
        String prefix = diagram ? "harpPedalDiagram" : "harpPedalTextDiagram";
        var root = item.getOwnerDocument().getDocumentElement();
        boolean modern = root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty();
        var scope = NativeTextSizing.scope(defaults, prefix, StyledText.NativeScale.Scope.STAFF);
        boolean below = (placement.isBlank() && !diagram) || placement.equals("below") || placement.equals("down");
        if (diagram) {
            String symbol = pedals(item, true);
            if (symbol.isEmpty()) return;
            var style = TextStyle.standard(Mark.INSTRUMENT_SYMBOL);
            int globalColor = defaults == null ? NoteColors.BLACK
                    : NoteColors.nativeColor(defaults, prefix + "Color", NoteColors.BLACK);
            style = style.withColor(NoteColors.nativeColor(item, globalColor));
            var direction = new Direction(time, Mark.INSTRUMENT_SYMBOL, new StyledText(symbol).nativeScope(scope),
                    below, style, -1, null);
            var position = modern ? LabelPlacement.nativeText(item, defaults, prefix, below) : LabelPlacement.nativeItem(item);
            out.add(direction.positioned(position));
            return;
        }
        // A written change lists only moved pedals. pedalState still holds all seven.
        var style = TextStyle.standard(Mark.WORDS).withSize(modern ? 1.6 : 1.5);
        if (defaults != null) {
            style = NativeText.font(defaults, prefix + "Font", style, false)
                    .withEnclosure(Enclosure.nativeFrame(defaults, prefix + "Frame", style.enclosure()));
        }
        style = Enclosure.nativeItem(item, style);
        var words = NativeText.readAnnotation(item, style, modern);
        if (words.value().isEmpty()) return;
        if (words.runs().isEmpty()) words = new StyledText(words.value().replace(" \n", "\n"));
        if (modern) {
            // Harp text uses 80% of the ordinary native text music-symbol dimensions,
            // regardless of the separately authored size of its note-name letters.
            words = words.nativeMusic(false);
            words = new StyledText(words.value(), words.runs(), words.musicContext(), new StyledText.NativeScale(scope, .8));
        } else words = words.nativeScope(scope);
        var direction = new Direction(time, Mark.WORDS, words, below, style, -1, null);
        if (modern) direction = direction.positioned(LabelPlacement.nativeText(item, defaults, prefix, below));
        out.add(direction);
    }

    static boolean nativeItem(Element item, Time time, List<Direction> out, String placement) {
        List<Element> fields = children(item, "text");
        if (fields.size() != 1) return false;
        var field = fields.get(0);
        String symbol = text(field, "sym");
        if (find(symbol) == null || !field.getTextContent().strip().equals(symbol)) return false;
        if (symbol.isEmpty()) return false;
        out.add(MarkAppearance.symbolDirection(time, Mark.INSTRUMENT_SYMBOL, symbol,
                placement.equals("below") || placement.equals("down"), item, 1, true));
        return true;
    }

    // Left foot D C B, divider, right foot E F G A. Do not invent a
    // tuning for omitted pedals or collapse the space of a missing pedal.
    private static String pedals(Element item, boolean nativeFormat) {
        char[] states = "-------".toCharArray();
        if (nativeFormat) {
            for (Element state : children(item, "pedalState"))
                for (Element pedal : children(state, "string")) {
                    String key = pedal.getAttribute("name"), value = pedal.getTextContent().strip();
                    if (key.length() == 1 && key.charAt(0) >= '0' && key.charAt(0) <= '6'
                            && value.length() == 1 && "012".contains(value))
                        states[key.charAt(0) - '0'] = value.charAt(0);
                }
        } else {
            for (Element pedal : children(item, "pedal-tuning")) {
                String step = text(pedal, "pedal-step");
                int index = step.length() == 1 ? "DCBEFGA".indexOf(step) : -1;
                double alter = decimal(pedal, "pedal-alter", Double.NaN);
                if (index >= 0 && (alter == -1 || alter == 0 || alter == 1)) states[index] = (char) ('1' + (int) alter);
            }
        }
        String value = new String(states);
        return value.equals("-------") ? "" : "harp:" + value;
    }

    static void draw(Located item, List<Ink> ink, MarkRows rows, double left, double right) {
        var direction = item.direction();
        String key = direction.value();
        var symbol = find(key);
        boolean harp = key.startsWith("harp:") && key.length() == 12;
        boolean accordion = key.startsWith("accordion:") && key.length() == 13;
        boolean literal = symbol == null && !harp && !accordion;
        if (literal) symbol = SmuflGlyphs.find(key);
        if (symbol == null && !harp && !accordion) return;
        double scale = (key.startsWith("pict") ? .78 : 1) * MarkAppearance.symbolScale(direction);
        int color = direction.style().argb();
        double width = (harp ? 8 : accordion ? 3.13 : symbol.width) * scale;
        double depth = (harp ? 3 : accordion ? 3.13 : symbol.height) * scale;
        LabelPlacement position = direction.placement();
        double anchored = position.left(item.x() - width / 2, item.x(), item.measureStart(), width, Align.CENTER);
        double x = Math.max(left, Math.min(right - width, anchored));
        double y = rows.reserve(x - .15, x + width + .15, .05, direction.below(), depth, 0, position);
        if (harp) {
            ink.add(new Glyph(0xe683, x + 3 * scale, y, scale, false, scale, color));
            for (int i = 0; i < 7; i++) {
                int value = key.charAt(i + 5) - '0';
                if (value >= 0 && value <= 2) ink.add(new Glyph(0xe680 + value, x + (i + (i >= 3 ? 1 : 0)) * scale, y, scale, false, scale, color));
            }
        } else if (accordion) {
            ink.add(new Glyph(0xe8c6, x, y, scale, false, scale, color));
            for (int row = 0; row < 3; row++) {
                int dots = key.charAt(10 + row) - '0';
                for (int i = 0; i < dots && i < 3; i++) {
                    double dx = (i - (dots - 1) / 2.0) * .74;
                    ink.add(new Glyph(0xe8ca, x + (1.316 + dx) * scale, y + (-1.316 + (row - 1) * .97) * scale, scale, false, scale, color));
                }
            }
        } else {
            var glyph = new Glyph(symbol.code, x - symbol.left * scale, y - symbol.descent * scale, scale, false, scale, color);
            if (literal) {
                var role = direction.mark() == Mark.LITERAL_ORNAMENT ? SymbolRole.ORNAMENT
                        : direction.eventIndex() >= 0 ? SymbolRole.ARTICULATION : SymbolRole.SYMBOL;
                ink.add(SmuflGlyphs.mark(glyph, symbol, role));
            } else ink.add(glyph);
        }
    }
}

package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.TreeMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Convert chord spellings and inversions to display text independently of playback pitches. */
final class Harmony {
    private static final int[] NATURAL = {0, 2, 4, 5, 7, 9, 11};

    private Harmony() {}

    // MuseScore tonal pitch classes ascend by fifths, starting at F natural for 13.
    static int degree(int tpc) { return Math.floorMod((tpc - 14) * 4, 7); }
    static int alteration(int tpc) { return Math.floorDiv(tpc - 13, 7); }

    private static String accidental(int alter) {
        return switch (alter) {
            case -2 -> "♭♭";
            case -1 -> "♭";
            case 0 -> "";
            case 1 -> "♯";
            case 2 -> "♯♯";
            default -> throw new IllegalArgumentException("Unsupported chord alteration");
        };
    }

    private static HarmonyAlign alignment(String name, HarmonyAlign fallback) {
        return switch (name) {
            case "left" -> HarmonyAlign.LEFT;
            case "center" -> HarmonyAlign.CENTER;
            case "right" -> HarmonyAlign.RIGHT;
            default -> fallback;
        };
    }

    record Defaults(DiagramReader.Defaults diagrams, boolean automatic, boolean minorLower, boolean bassLower,
                    boolean standardBelow, boolean romanBelow, boolean nashvilleBelow, HarmonyFonts fonts,
                    HarmonyAlign align, ChordSpelling spelling, boolean allCaps, HarmonyPositions positions, int capoFret) {
        private static boolean placement(Element element, String name, boolean fallback) {
            return switch (text(element, name)) {
                case "below", "1" -> true;
                case "above", "0" -> false;
                default -> fallback;
            };
        }

        boolean below(Element item) {
            boolean fallback = switch (text(item, "harmonyType")) {
                case "1" -> romanBelow;
                case "2" -> nashvilleBelow;
                default -> standardBelow;
            };
            return placement(item, "placement", fallback);
        }

        private static int capoFret(Element style, String version) {
            int fret = Math.max(0, number(style, "capoPosition", 0));
            boolean legacy = version.startsWith("1.") || version.startsWith("2.") || version.startsWith("3.");
            return number(style, "displayCapoChords", legacy && fret > 0 ? 1 : 0) == 0 ? 0 : fret;
        }

        static Defaults read(Element root, String version) {
            var diagrams = DiagramReader.Defaults.read(root, version);
            for (Element style : children(root, "Style"))
                return new Defaults(diagrams, number(style, "automaticCapitalization", 1) != 0,
                        number(style, "lowerCaseMinorChords", 0) != 0, number(style, "lowerCaseBassNotes", 0) != 0,
                        placement(style, "harmonyPlacement", false), placement(style, "romanNumeralPlacement", true),
                        placement(style, "nashvilleNumberPlacement", false), HarmonyFonts.read(style, version),
                        alignment(text(style, "chordSymPosition"), HarmonyAlign.CENTER), ChordSpelling.read(style),
                        number(style, "allCapsNoteNames", 0) != 0, HarmonyPositions.read(style), capoFret(style, version));
            return new Defaults(diagrams, true, false, false, false, true, false, HarmonyFonts.forVersion(version),
                    HarmonyAlign.CENTER, ChordSpelling.STANDARD, false, HarmonyPositions.DEFAULT, 0);
        }
    }

    private static boolean minorQuality(String name) {
        // The single letters m and M distinguish minor and major. Longer
        // quality aliases are case-insensitive; omit is a degree modifier.
        if (name.isEmpty()) return false;
        if (name.regionMatches(true, 0, "dim", 0, 3) || name.regionMatches(true, 0, "mi", 0, 2)) return true;
        return switch (name.charAt(0)) {
            case '-' -> true;
            case 'o', 'O' -> !name.regionMatches(true, 0, "omit", 0, 4);
            case 'm' -> !name.regionMatches(true, 1, "a", 0, 1) || name.regionMatches(true, 1, "add", 0, 3);
            default -> false;
        };
    }

    private static String nativePitch(int tpc, int letterCase, ChordSpelling spelling) {
        // -1 is F double-flat. Only the next lower value denotes an absent pitch.
        if (tpc < -1) return "";
        int alter = alteration(tpc);
        return spelling.pitch(degree(tpc), alter, accidental(alter), letterCase);
    }

    // A capo raises the sounded pitch. The printed fingering chord is lower
    // by the same number of semitones and retains conventional enharmonic spellings.
    private static int capoTpc(int tpc, int fret) {
        int shift = Math.floorMod(5 * (fret % 12) + 5, 12) - 5;
        int result = tpc + shift;
        while (result < 8) result += 12;
        while (result > 24) result -= 12;
        return result;
    }

    private static String display(Element element, String fallback) {
        return element.hasAttribute("text") ? element.getAttribute("text") : fallback;
    }

    private static String alteration(double value, boolean plusMinus) {
        if (value == 0) return "";
        if (plusMinus && Math.abs(value) == 1) return value > 0 ? "+" : "-";
        if (Math.abs(value) <= 2 && value == Math.rint(value)) return accidental((int) value);
        return "(" + (value > 0 ? "+" : "") + value + ")";
    }

    private record Piece(String text, Element source) {}
    private record Fragment(String value, List<Piece> pieces) {
        void styles(List<HarmonyStructure.StyleRange> result, int start, TextStyle parent) {
            for (Piece piece : pieces) {
                styleRange(result, start, piece.text, piece.source, parent);
                start += piece.text.length();
            }
        }
    }

    private static Fragment fragment(Piece... pieces) {
        StringBuilder value = new StringBuilder();
        for (Piece piece : pieces) value.append(piece.text);
        return new Fragment(value.toString(), List.of(pieces));
    }

    private static boolean hasComponentAppearance(Element element) {
        return HarmonyFonts.hasXmlStyle(element) || element.hasAttribute("relative-x") || element.hasAttribute("relative-y")
                || element.hasAttribute("default-x") || element.hasAttribute("default-y") || requestedQualitySymbol(element) != null;
    }

    private static HarmonyStructure.QualitySymbol requestedQualitySymbol(Element source) {
        return switch (source.getTagName()) {
            case "kind" -> "yes".equals(source.getAttribute("use-symbols"))
                    ? HarmonyStructure.QualitySymbol.forKind(source.getTextContent().strip()) : null;
            case "degree-value" -> HarmonyStructure.QualitySymbol.read(source.getAttribute("symbol"));
            default -> null;
        };
    }

    private static void styleRange(List<HarmonyStructure.StyleRange> result, int start, String text, Element source, TextStyle parent) {
        if (text.isEmpty() || source == null || !hasComponentAppearance(source)) return;
        TextStyle style = HarmonyFonts.musicXml(source, parent);
        Double x = tenths(source, "relative-x"), y = tenths(source, "relative-y");
        Double defaultX = tenths(source, "default-x"), defaultY = tenths(source, "default-y");
        double dx = x == null ? 0 : x, lift = y == null ? 0 : y;
        var origin = defaultX == null && defaultY == null ? null : new HarmonyStructure.ComponentOrigin(start, defaultX, defaultY);
        var symbol = requestedQualitySymbol(source);
        if (symbol != null && text.startsWith(symbol.text)) {
            result.add(new HarmonyStructure.StyleRange(start, start + symbol.text.length(), style, dx, lift, symbol, origin));
            start += symbol.text.length();
            text = text.substring(symbol.text.length());
        }
        if (!text.isEmpty() && (!style.equals(parent) || dx != 0 || lift != 0 || origin != null))
            result.add(new HarmonyStructure.StyleRange(start, start + text.length(), style, dx, lift, null, origin));
    }

    private static Fragment xmlPitch(Element pitch) {
        String name = pitch.getTagName();
        if (name.equals("function")) return fragment(new Piece(pitch.getTextContent().strip(), pitch));
        boolean numeral = name.equals("numeral");
        Piece label = new Piece("", null);
        for (Element step : children(pitch, name + (numeral ? "-root" : "-step")))
            label = new Piece(display(step, step.getTextContent().strip()), step);
        for (Element alter : children(pitch, name + "-alter")) {
            if ("no".equals(alter.getAttribute("print-object"))) continue;
            var sign = new Piece(alteration(decimal(pitch, name + "-alter", 0), false), alter);
            String location = alter.getAttribute("location");
            return location.equals("left") || location.isEmpty() && numeral ? fragment(sign, label) : fragment(label, sign);
        }
        return fragment(label);
    }

    // Numeral keys are local to a single harmony group, even in secondary dominants.
    private static String localKey(Element numeral) {
        if (!numeral.getTagName().equals("numeral")) return "";
        for (Element key : children(numeral, "numeral-key")) {
            if ("no".equals(key.getAttribute("print-object"))) continue;
            int fifths = number(key, "numeral-fifths", 0);
            if (fifths < -7 || fifths > 7) return "";
            boolean minor = text(key, "numeral-mode").endsWith("minor");
            int tonic = (minor ? 17 : 14) + fifths;
            return (minor ? "cdefgab" : "CDEFGAB").charAt(degree(tonic)) + accidental(alteration(tonic)) + ": ";
        }
        return "";
    }

    // A later voice may supply the key for this timestamp. Resolve relative
    // numbers once the measure contains all its signature changes.
    private record NashvilleChord(int root, String quality, int bass) {}

    record Nashville(int index, List<NashvilleChord> chords) {
        Nashville { chords = List.copyOf(chords); }
        private static String numeral(int tpc, int fifths, boolean bass) {
            if (tpc < -1) return "";
            int relative = tpc - fifths;
            int alter = alteration(relative);
            String sign = (alter < 0 ? "♭" : "♯").repeat(Math.abs(alter));
            int number = degree(relative) + 1;
            return bass ? number + sign : sign + number;
        }

        void resolve(Bar bar, List<Direction> directions) {
            var original = directions.get(index);
            int fifths = bar.at(original.time()).key().fifths();
            StringBuilder label = new StringBuilder();
            List<HarmonyStructure.Group> groups = new ArrayList<>();
            for (NashvilleChord chord : chords) {
                if (label.length() > 0) label.append(" | ");
                int start = label.length();
                label.append(numeral(chord.root, fifths, false)).append(chord.quality);
                int separator = -1;
                if (chord.bass >= -1) {
                    separator = label.length();
                    label.append('/').append(numeral(chord.bass, fifths, true));
                }
                if (label.length() > start) groups.add(HarmonyStructure.nativeGroup(start, label.length(), separator,
                        HarmonyStructure.NativeBass.STANDARD));
            }
            String value = label.toString();
            var source = original.harmonyStructure();
            var structure = groups.size() > 1
                    ? HarmonyStructure.nativePolychord(groups, original.style(), source.typography(), source.baselines(),
                            source.musicalParentheses(), HarmonyStructure.NativeBass.STANDARD, source.nativeDivider())
                    : HarmonyStructure.nativeTypography(value, source.typography(), source.baselines(), source.musicalParentheses());
            directions.set(index, new Direction(original.time(), Mark.HARMONY, new StyledText(value), original.below(),
                    original.style(), original.eventIndex(), original.diagram(), null, null, original.stacks(),
                    WedgeStyle.PLAIN, original.harmonyAlign(), original.placement(), null, null, null,
                    FigureStyle.STANDARD, structure.withSpacing(source.minimumSpacing()).withFixedFont(source.fixedFont())));
        }
    }

    static void nativeItem(Element item, Time time, List<Direction> result, Defaults defaults,
                           List<Nashville> numbers) {
        if ("0".equals(text(item, "visible"))) return;
        FretDiagram diagram = null;
        LabelPlacement nestedPosition = null;
        boolean below;
        if (item.getTagName().equals("FretDiagram")) {
            below = Defaults.placement(item, "placement", defaults.diagrams().below());
            diagram = DiagramReader.nativeItem(item, defaults.diagrams());
            var chords = children(item, "Harmony");
            if (chords.isEmpty() || "0".equals(text(chords.get(0), "visible"))) {
                add(result, time, "", below, diagram, List.of());
                return;
            }
            item = chords.get(0);
            boolean chordBelow = defaults.below(item);
            if (below != chordBelow) {
                add(result, time, "", below, diagram, List.of());
                // A separated legend still follows the board's horizontal offset.
                nestedPosition = new LabelPlacement(null, null, diagram.position().coordinates().x(), 0,
                        null, LabelPlacement.Vertical.BASELINE).withScoreCoordinates();
                below = chordBelow;
                diagram = null;
            }
        } else below = defaults.below(item);
        var nested = children(item, "harmonyInfo");
        var entries = nested.isEmpty() ? List.of(item) : nested;
        boolean letterChord = HarmonyFonts.prefix(item).startsWith("chordSymbol");
        boolean numberChord = "2".equals(text(item, "harmonyType"));
        if (!letterChord && !numberChord && entries.size() > 1) entries = entries.subList(0, 1);
        List<NativeChord> chords = new ArrayList<>();
        for (var info : entries) {
            var chord = nativeChord(item, info, defaults);
            if (entries.size() == 1 || !chord.value().isBlank()) chords.add(chord);
        }
        if (chords.isEmpty()) {
            add(result, time, "", below, diagram, List.of());
            return;
        }
        if (numberChord && chords.stream().anyMatch(chord -> chord.root >= -1 || chord.bassTpc >= -1)) {
            var values = chords.stream().map(chord -> new NashvilleChord(chord.root, chord.name, chord.bassTpc))
                    .collect(JavaCompat.immutableList());
            numbers.add(new Nashville(result.size(), values));
        }
        TextStyle style = defaults.fonts().forItem(item);
        if ("1".equals(text(item, "harmonyType")) && defaults.fonts().typography(item, style) == HarmonyStructure.Typography.NATIVE_ROMAN)
            chords.replaceAll(chord -> chord.withName(RomanHarmony.nativeSpelling(chord.name)));
        if (diagram != null) diagram = diagram.withChordStyle(style).withChordSide(below);
        LabelPlacement position = diagram != null ? LabelPlacement.AUTO
                : nestedPosition != null ? nestedPosition : defaults.positions().forItem(item, below);
        var label = nativeLabel(item, chords, defaults, style, letterChord);
        add(result, time, label.value, below, diagram, label.stacks, style, defaults.align(), position, label.structure);
    }

    private record NativeChord(int root, int bassTpc, int rootCase, int bassCase, String pitch, String name, String bass) {
        String value() { return pitch + name + (bass.isEmpty() ? "" : "/" + bass); }

        NativeChord withName(String value) {
            return name.equals(value) ? this : new NativeChord(root, bassTpc, rootCase, bassCase, pitch, value, bass);
        }

        String capo(Defaults defaults) {
            if (root < -1) return value();
            int capoRoot = capoTpc(root, defaults.capoFret());
            String shape = nativePitch(capoRoot, rootCase, defaults.spelling()) + name;
            if (bassTpc >= -1) {
                // Keep the original bass interval spelling relative to the transposed root.
                int capoBass = bassTpc + capoRoot - root;
                while (capoBass < -1) capoBass += 12;
                while (capoBass > 33) capoBass -= 12;
                shape += "/" + nativePitch(capoBass, bassCase, defaults.spelling());
            }
            return shape;
        }
    }

    private static NativeChord nativeChord(Element item, Element info, Defaults defaults) {
        String name = text(info, "name");
        int root = number(info, "root", -2);
        // Legacy Harmony could save literal, non-rooted text in TextBase's text field.
        if (info == item && name.isEmpty() && root < -1) name = text(info, "text");
        int normal = defaults.allCaps() ? 2 : 0;
        int rootCase = defaults.automatic() ? (defaults.minorLower() && minorQuality(name) ? 1 : normal)
                : number(item, "rootCase", 0);
        boolean legacyBass = info == item && !has(info, "bass");
        int bassCase = defaults.automatic() ? (defaults.bassLower() ? 1 : normal)
                : number(item, legacyBass && has(item, "baseCase") ? "baseCase" : "bassCase", 0);
        String pitch = nativePitch(root, rootCase, defaults.spelling());
        name = HarmonyLayout.nativeQuality(pitch, name);
        // Older direct Harmony records spell the slash-bass field "base".
        int bassTpc = number(info, legacyBass ? "base" : "bass", -2);
        return new NativeChord(root, bassTpc, rootCase, bassCase, pitch, name, nativePitch(bassTpc, bassCase, defaults.spelling()));
    }

    private record NativeLabel(String value, List<DegreeStack> stacks, HarmonyStructure structure) {}

    private static NativeLabel nativeLabel(Element item, List<NativeChord> chords, Defaults defaults, TextStyle style, boolean letterChord) {
        HarmonyFonts fonts = defaults.fonts();
        var bass = chords.stream().anyMatch(chord -> !chord.bass.isEmpty()) ? fonts.bass(item) : HarmonyStructure.NativeBass.STANDARD;
        var typography = fonts.typography(item, style);
        var baselines = defaults.positions().baselines();
        StringBuilder label = new StringBuilder();
        StringJoiner capo = new StringJoiner(" | ");
        List<DegreeStack> stacks = new ArrayList<>();
        List<HarmonyStructure.Group> groups = new ArrayList<>();
        boolean transpose = defaults.capoFret() > 0 && letterChord && chords.stream().anyMatch(chord -> chord.root >= -1);
        for (NativeChord chord : chords) {
            if (label.length() > 0) label.append(" | ");
            int start = label.length();
            label.append(chord.value());
            for (DegreeStack stack : fonts.stacks(item, chord.pitch, chord.name)) stacks.add(stack.shifted(start));
            int separator = chord.bass.isEmpty() ? -1 : start + chord.pitch.length() + chord.name.length();
            String shape = transpose ? chord.capo(defaults) : "";
            if (label.length() > start) groups.add(HarmonyStructure.nativeGroup(start, label.length(), separator, bass).withCapoShape(shape));
            if (transpose) capo.add(shape);
        }
        String value = label.toString();
        HarmonyStructure structure;
        if (groups.size() > 1) {
            structure = HarmonyStructure.nativePolychord(groups, style, typography, baselines, fonts.musicalParentheses(), bass, fonts.divider());
        } else {
            structure = HarmonyStructure.nativeTypography(value, typography, baselines, fonts.musicalParentheses(), !stacks.isEmpty());
            if (!groups.isEmpty()) structure = structure.withNativeBass(value, groups.get(0).separatorStart(), style, bass);
        }
        structure = structure.withJazz(value, style, fonts.jazzStyle()).withSpacing(defaults.positions().minimumSpacing())
                .withFixedFont(fonts.fixedFont(item));
        if (transpose) structure = structure.withCapo(value, capo.toString());
        return new NativeLabel(value, List.copyOf(stacks), structure);
    }

    static void musicXml(Element item, Time cursor, Divisions divisions, List<Direction> result) {
        if ("no".equals(item.getAttribute("print-object"))) return;
        Time time = divisions.at(item, cursor);
        // Each root starts a separate harmony-chord group with its own degrees and bass.
        var groups = new StringBuilder();
        var columns = new ArrayList<DegreeStack>();
        var items = children(item, null);
        record Group(int start, Fragment pitch, boolean roman) {}
        var roots = new ArrayList<Group>();
        var arrangement = HarmonyStructure.Arrangement.read(item.getAttribute("arrangement"));
        TextStyle style = HarmonyFonts.musicXml(item);
        var ranges = new ArrayList<HarmonyStructure.StyleRange>();
        boolean styled = items.stream().anyMatch(e -> hasComponentAppearance(e)
                || children(e, null).stream().anyMatch(Harmony::hasComponentAppearance));
        boolean structured = styled || arrangement != HarmonyStructure.Arrangement.DEFAULT || items.stream().anyMatch(e ->
                e.getTagName().equals("bass") && HarmonyStructure.Arrangement.read(e.getAttribute("arrangement")) != HarmonyStructure.Arrangement.DEFAULT);
        List<HarmonyStructure.Group> structureGroups = structured ? new ArrayList<>() : List.of();
        HarmonyAlign align = HarmonyAlign.LEFT;
        boolean functions = true;
        for (int i = 0; i < items.size(); i++) {
            Element root = items.get(i);
            switch (root.getTagName()) {
                case "kind" -> align = alignment(root.getAttribute("halign"), HarmonyAlign.LEFT);
                case "root", "numeral", "function" -> {
                    Fragment pitch = xmlPitch(root);
                    boolean roman = !root.getTagName().equals("root") && RomanHarmony.root(pitch.value);
                    roots.add(new Group(i, pitch, roman));
                    functions &= roman;
                }
            }
        }
        for (int i = 0; i < roots.size(); i++) {
            Group root = roots.get(i);
            int end = i + 1 < roots.size() ? roots.get(i + 1).start() : items.size();
            if (i > 0) groups.append(functions ? "/" : " | ");
            int start = groups.length();
            groups.append(localKey(items.get(root.start())));
            int offset = groups.length();
            var group = items.subList(root.start(), end);
            ChordText text = chord(group, root.pitch(), root.roman(), columns, offset, style, ranges);
            groups.append(text.value);
            if (structured && groups.length() > start) {
                Element kind = group.stream().filter(e -> e.getTagName().equals("kind")).findFirst().orElse(null);
                Scene.Align groupAlign = kind == null ? null : Credits.alignment(kind, null);
                var vertical = kind == null || !kind.hasAttribute("valign") ? null : LabelPlacement.musicXml(kind).vertical();
                structureGroups.add(new HarmonyStructure.Group(start, groups.length(),
                        text.separatorStart < 0 ? -1 : offset + text.separatorStart,
                        text.bassStart < 0 ? -1 : offset + text.bassStart, text.bassArrangement, text.textSeparator,
                        groupAlign, vertical));
            }
        }
        var frames = children(item, "frame");
        FretDiagram diagram = frames.isEmpty() || "no".equals(item.getAttribute("print-frame"))
                ? null : DiagramReader.musicXml(frames.get(0));
        boolean below = "below".equals(item.getAttribute("placement"));
        LabelPlacement position = LabelPlacement.musicXml(item);
        HarmonyStructure structure = HarmonyStructure.authored(arrangement, structureGroups, ranges);
        Element kind = roots.size() == 1 ? items.stream().filter(e -> e.getTagName().equals("kind")).findFirst().orElse(null) : null;
        if (diagram != null) {
            diagram = diagram.withChordStyle(style).withChordSide(below);
            if (kind != null && kind.hasAttribute("halign")) {
                Scene.Align authored = Credits.alignment(kind, null);
                if (authored != null) diagram = diagram.withChordAlignment(authored);
            }
            LabelPlacement board = diagram.position().coordinates();
            if ((authoredCoordinates(position) || structure.absoluteComponents()) && !groups.toString().isBlank()) {
                boolean parentAbsolute = position.measureX() != null || position.staffY() != null;
                if (parentAbsolute || structure.absoluteComponents() || authoredCoordinates(board)) {
                    // A separately positioned chord uses the ordinary harmony
                    // anchor; the grid retains its own authored coordinates.
                    add(result, time, "", below, diagram, List.of());
                    diagram = null;
                } else {
                    // The frame inherits a harmony-relative displacement when
                    // it has no separate authored coordinates of its own.
                    var inherited = new LabelPlacement(board.measureX(), board.staffY(), position.x(), position.y(),
                            board.align(), board.vertical(), board.staffBottom(), board.automatic());
                    diagram = diagram.withPosition(new FretDiagram.Position(inherited, diagram.position().gridBottom(),
                            diagram.position().automatic()));
                }
            }
        }
        if (diagram != null) position = LabelPlacement.AUTO;
        else if (kind != null && kind.hasAttribute("valign"))
            position = new LabelPlacement(position.measureX(), position.staffY(), position.x(), position.y(), position.align(),
                    LabelPlacement.musicXml(kind).vertical(), position.staffBottom(), position.automatic());
        // A polychord retains its own alignment inside the combined label.
        add(result, time, groups.toString(), below, diagram, columns,
                style, roots.size() == 1 ? align : HarmonyAlign.LEFT, position, structure);
    }

    private static boolean authoredCoordinates(LabelPlacement position) {
        return position.measureX() != null || position.staffY() != null || position.x() != 0 || position.y() != 0;
    }

    private record ChordText(String value, int separatorStart, int bassStart, HarmonyStructure.Arrangement bassArrangement,
                             boolean textSeparator) {
        ChordText(String value) { this(value, -1, -1, HarmonyStructure.Arrangement.DEFAULT, false); }
    }

    private static ChordText chord(List<Element> group, Fragment pitch, boolean roman,
                                List<DegreeStack> columns, int offset, TextStyle style, List<HarmonyStructure.StyleRange> ranges) {
        String pitchName = pitch.value;
        Element root = group.get(0), kind = null, inversion = null, bass = null;
        var degrees = new ArrayList<Element>();
        for (Element item : group) {
            switch (item.getTagName()) {
                case "kind" -> kind = item;
                case "inversion" -> inversion = item;
                case "bass" -> bass = item;
                case "degree" -> degrees.add(item);
            }
        }
        if (kind == null) {
            pitch.styles(ranges, offset, style);
            return new ChordText(pitchName);
        }
        String type = kind.getTextContent().strip();
        if (type.equals("none")) {
            String label = display(kind, "N.C.");
            styleRange(ranges, offset, label, kind, style);
            return new ChordText(label);
        }
        String suffix = quality(kind, type);
        if (roman && !kind.hasAttribute("text")) {
            int index = inversion == null || bass != null ? 0 : Integer.parseInt(inversion.getTextContent().strip());
            boolean custom = inversion != null && inversion.hasAttribute("text");
            var symbol = requestedQualitySymbol(kind);
            if (symbol == null) suffix = RomanHarmony.suffix(pitchName, type, index, custom, suffix);
            else if (index > 0 || custom) {
                String figure = RomanHarmony.figure(type, index, custom);
                if (figure != null) suffix = symbol.text + figure;
            }
        }
        pitch.styles(ranges, offset, style);
        styleRange(ranges, offset + pitchName.length(), suffix, kind, style);
        StringBuilder label = new StringBuilder(pitchName).append(suffix);
        boolean round = "yes".equals(kind.getAttribute("parentheses-degrees"));
        boolean square = "yes".equals(kind.getAttribute("bracket-degrees"));
        var rows = new ArrayList<String>();
        int degreeStart = label.length();
        for (Element degree : degrees) {
            if ("no".equals(degree.getAttribute("print-object"))) continue;
            Fragment part = degreeLabel(degree);
            if (part.value.isEmpty()) continue;
            if (rows.isEmpty()) {
                if (round) label.append('(');
                else if (square) label.append('[');
            } else if (round || square) label.append(',');
            part.styles(ranges, offset + label.length(), style);
            label.append(part.value);
            rows.add(part.value);
        }
        if (!rows.isEmpty()) {
            if (round) label.append(')');
            else if (square) label.append(']');
            if (rows.size() > 1 && "yes".equals(kind.getAttribute("stack-degrees"))) {
                var frame = round ? DegreeStack.Frame.ROUND : square ? DegreeStack.Frame.SQUARE : DegreeStack.Frame.NONE;
                columns.add(new DegreeStack(offset + degreeStart, offset + label.length(), rows, frame));
            }
        }
        if (inversion != null && inversion.hasAttribute("text")) {
            String text = inversion.getAttribute("text");
            styleRange(ranges, offset + label.length(), text, inversion, style);
            label.append(text);
        }
        if (bass != null) {
            Fragment bassPitch = xmlPitch(bass);
            var separators = children(bass, "bass-separator");
            if (!bassPitch.value.isEmpty()) {
                int separatorStart = label.length();
                String separator = separators.isEmpty() ? "/" : separators.get(0).getTextContent();
                if (!separators.isEmpty()) styleRange(ranges, offset + separatorStart, separator, separators.get(0), style);
                label.append(separator);
                int bassStart = label.length();
                bassPitch.styles(ranges, offset + bassStart, style);
                label.append(bassPitch.value);
                return new ChordText(label.toString(), separatorStart, bassStart,
                        HarmonyStructure.Arrangement.read(bass.getAttribute("arrangement")), !separators.isEmpty());
            }
        } else if (inversion != null && !inversion.hasAttribute("text") && root.getTagName().equals("root")) {
            String inferred = invertedBass(root, type, degrees, Integer.parseInt(inversion.getTextContent().strip()));
            styleRange(ranges, offset + label.length(), inferred, inversion, style);
            label.append(inferred);
        }
        return new ChordText(label.toString());
    }

    private static Fragment degreeLabel(Element degree) {
        Piece prefix = new Piece("", null), sign = prefix, value = prefix;
        for (Element part : children(degree, null)) {
            String content = part.getTextContent().strip();
            switch (part.getTagName()) {
                case "degree-type" -> prefix = new Piece(display(part, switch (content) {
                    case "add" -> "add";
                    case "subtract" -> "no";
                    default -> "";
                }), part);
                case "degree-alter" -> sign = new Piece(alteration(decimal(degree, "degree-alter", 0),
                        "yes".equals(part.getAttribute("plus-minus"))), part);
                case "degree-value" -> value = new Piece(symbol(part.getAttribute("symbol")) + display(part, content), part);
            }
        }
        return fragment(prefix, sign, value);
    }

    // Keep scale degrees separate from chromatic offsets so an inverted C# major spells its third E#.
    private static String invertedBass(Element root, String type, List<Element> degrees, int index) {
        if (index <= 0) return "";
        int[] tones = switch (type) {
            case "major", "minor", "diminished", "augmented" -> new int[]{3, 5};
            case "major-sixth", "minor-sixth" -> new int[]{3, 5, 6};
            case "dominant", "major-seventh", "minor-seventh", "diminished-seventh", "augmented-seventh",
                    "half-diminished", "major-minor" -> new int[]{3, 5, 7};
            case "major-ninth", "minor-ninth", "dominant-ninth" -> new int[]{3, 5, 7, 9};
            case "major-11th", "minor-11th", "dominant-11th" -> new int[]{3, 5, 7, 9, 11};
            case "major-13th", "minor-13th", "dominant-13th" -> new int[]{3, 5, 7, 9, 11, 13};
            case "suspended-second" -> new int[]{2, 5};
            case "suspended-fourth" -> new int[]{4, 5};
            case "power" -> new int[]{5};
            case "Tristan" -> new int[]{4, 6, 9};
            default -> new int[0];
        };
        var intervals = new TreeMap<Integer, Double>();
        boolean diminished = type.contains("diminished");
        for (int tone : tones) {
            double delta = type.equals("Tristan") ? 1 : switch (tone) {
                case 3 -> diminished || type.startsWith("minor") || type.equals("major-minor") ? -1 : 0;
                case 5 -> diminished ? -1 : type.startsWith("augmented") ? 1 : 0;
                case 7 -> type.equals("diminished-seventh") ? -2 : type.startsWith("major") ? 0 : -1;
                default -> 0;
            };
            intervals.put(tone, delta);
        }
        for (Element degree : degrees) {
            int tone = number(degree, "degree-value", 0);
            if (tone <= 1) continue;
            double delta = decimal(degree, "degree-alter", 0);
            switch (text(degree, "degree-type")) {
                case "subtract" -> intervals.remove(tone);
                case "add" -> intervals.put(tone, delta - (tone == 7 ? 1 : 0));
                case "alter" -> intervals.merge(tone, delta, Double::sum);
            }
        }
        String steps = "CDEFGAB";
        int first = steps.indexOf(text(root, "root-step"));
        if (first < 0 || index > intervals.size()) return "";
        var interval = intervals.entrySet().stream().skip(index - 1).findFirst().orElseThrow();
        int offset = (interval.getKey() - 1) % 7;
        int target = (first + offset) % 7;
        int chromatic = Math.floorMod(NATURAL[target] - NATURAL[first], 12);
        double alter = decimal(root, "root-alter", 0) + NATURAL[offset] - chromatic + interval.getValue();
        return "/" + steps.charAt(target) + alteration(alter, false);
    }

    private static String symbol(String type) {
        var symbol = HarmonyStructure.QualitySymbol.read(type);
        return symbol == null ? "" : symbol.text;
    }

    private static String quality(Element kind, String type) {
        if (!"yes".equals(kind.getAttribute("use-symbols"))) return display(kind, quality(type));
        var symbol = HarmonyStructure.QualitySymbol.forKind(type);
        if (symbol == null) return display(kind, quality(type));
        String extension = switch (type) {
            case "major", "minor", "augmented", "diminished", "half-diminished", "major-minor" -> "";
            default -> quality(type).replaceFirst("^[a-z]+", "");
        };
        return symbol.text + display(kind, extension);
    }

    private static void add(List<Direction> result, Time time, String value, boolean below,
                            FretDiagram diagram, List<DegreeStack> columns) {
        add(result, time, value, below, diagram, columns, HarmonyFonts.BASE, HarmonyAlign.CENTER, LabelPlacement.AUTO);
    }

    private static void add(List<Direction> result, Time time, String value, boolean below,
                            FretDiagram diagram, List<DegreeStack> columns, TextStyle style, HarmonyAlign align,
                            LabelPlacement position) {
        add(result, time, value, below, diagram, columns, style, align, position, HarmonyStructure.NONE);
    }

    private static void add(List<Direction> result, Time time, String value, boolean below,
                            FretDiagram diagram, List<DegreeStack> columns, TextStyle style, HarmonyAlign align,
                            LabelPlacement position, HarmonyStructure structure) {
        if (!value.isBlank() || diagram != null)
            result.add(new Direction(time, Mark.HARMONY, new StyledText(value), below,
                    style, -1, diagram, null, null, columns, WedgeStyle.PLAIN, align)
                    .withHarmonyStructure(structure).positioned(position));
    }

    private static String quality(String kind) {
        return switch (kind) {
            case "major", "other" -> "";
            case "minor" -> "m";
            case "augmented" -> "aug";
            case "diminished" -> "dim";
            case "dominant" -> "7";
            case "major-seventh" -> "maj7";
            case "minor-seventh" -> "m7";
            case "diminished-seventh" -> "dim7";
            case "augmented-seventh" -> "aug7";
            case "half-diminished" -> "m7♭5";
            case "major-minor" -> "m(maj7)";
            case "major-sixth" -> "6";
            case "minor-sixth" -> "m6";
            case "dominant-ninth" -> "9";
            case "major-ninth" -> "maj9";
            case "minor-ninth" -> "m9";
            case "dominant-11th" -> "11";
            case "major-11th" -> "maj11";
            case "minor-11th" -> "m11";
            case "dominant-13th" -> "13";
            case "major-13th" -> "maj13";
            case "minor-13th" -> "m13";
            case "suspended-second" -> "sus2";
            case "suspended-fourth" -> "sus4";
            case "Neapolitan" -> "N6";
            case "Italian" -> "It+6";
            case "French" -> "Fr+6";
            case "German" -> "Ger+6";
            case "pedal" -> " pedal";
            case "Tristan" -> " Tristan";
            case "power" -> "5";
            case "none" -> "N.C.";
            default -> kind;
        };
    }
}

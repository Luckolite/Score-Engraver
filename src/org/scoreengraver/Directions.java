package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Score.Mark.*;
import static org.scoreengraver.Xml.*;

/** Normalize performance directions without turning them into time-consuming events. */
final class Directions {
    private Directions() {}

    static void musicXml(Element direction, Time cursor, Divisions divisions, List<Direction> result) {
        musicXml(direction, cursor, divisions, result, RasterSources.NONE, Map.of());
    }

    static void musicXml(Element direction, Time cursor, Divisions divisions, List<Direction> result,
                         RasterSources.Resolver images, Map<Element, String> wedges) {
        boolean visible = !"no".equals(direction.getAttribute("print-object"));
        Time time = divisions.at(direction, cursor);
        String placement = direction.getAttribute("placement");
        int first = result.size();
        for (Element type : children(direction, "direction-type")) {
            var items = children(type, null);
            for (int i = 0; i < items.size(); i++) {
                Element item = items.get(i);
                boolean printed = visible && !"no".equals(item.getAttribute("print-object"));
                if (!printed && !item.getTagName().equals("octave-shift")) continue;
                int start = result.size();
                switch (item.getTagName()) {
                    case "percussion" -> Percussion.musicXml(item, time, result, placement);
                    case "eyeglasses", "damp", "damp-all", "harp-pedals", "accordion-registration",
                            "principal-voice", "string-mute", "staff-divide", "scordatura", "other-direction" ->
                            InstrumentDirection.musicXml(item, time, result, placement);
                    case "dynamics" -> dynamics(item, time, result, placement);
                    case "image" -> {
                        var image = RasterMark.musicXml(item, images);
                        if (image != null) result.add(Direction.raster(time, placement.equals("below"),
                                image, LabelPlacement.musicXml(item)));
                    }
                    case "segno", "coda" -> result.add(Navigation.musicXmlDirection(item, time, placement.equals("below")));
                    case "words" -> {
                        TextStyle style = Enclosure.musicXml(item, false);
                        boolean jump = Navigation.jumpWords(direction);
                        if (jump && !item.hasAttribute("font-size")) style = style.withSize(2);
                        Mark mark = jump ? NAVIGATION_WORDS : style.italic() && placement.equals("below") ? EXPRESSION : WORDS;
                        var words = new StyledText.Builder();
                        words.append(item.getTextContent(), style);
                        while (i + 1 < items.size() && inlineWords(items.get(i), items.get(i + 1))) {
                            Element next = items.get(++i);
                            words.append(next.getTextContent(), TextMetrics.musicXmlStyle(next, jump ? 2 : 1.8));
                        }
                        addWords(result, time, mark, words.build(style), placement, style);
                    }
                    case "rehearsal" -> addWords(result, time, REHEARSAL,
                            new StyledText(item.getTextContent().strip()), placement, Enclosure.musicXml(item, true));
                    case "metronome" -> {
                        var rhythm = MetricModulation.read(item);
                        if (rhythm == null) continue;
                        if (has(item, "metronome-note") || has(item, "beat-unit-tied")) {
                            result.add(new Direction(time, TEMPO, new StyledText(""),
                                    below(TEMPO, placement), TextStyle.standard(TEMPO), -1, null, null, rhythm));
                        } else {
                            Mark mark = has(item, "per-minute") ? TEMPO : WORDS;
                            add(result, time, mark, Metronome.equation(rhythm), placement);
                        }
                    }
                    case "octave-shift" -> octaveShift(direction, item, time, placement, printed, result);
                    case "pedal", "dashes", "bracket" -> ExtensionReader.musicXml(item, time, placement, result, first);
                    case "wedge" -> {
                        Mark mark = switch (item.getAttribute("type")) {
                            case "crescendo" -> CRESCENDO;
                            case "diminuendo" -> DIMINUENDO;
                            case "stop" -> STOP;
                            case "continue" -> WEDGE_CONTINUE;
                            default -> null;
                        };
                        if (mark != null) wedge(result, time, mark, MusicXmlSpanNumbers.number(item, wedges), placement,
                                WedgeStyle.musicXml(item, mark), LabelPlacement.musicXml(item));
                    }
                }
                if (result.size() > start) {
                    if (item.getTagName().equals("segno") || item.getTagName().equals("coda")) continue;
                    var position = item.getTagName().equals("words") && Navigation.jumpWords(direction)
                            ? Navigation.musicXmlWordsPosition(item, placement.equals("below")) : LabelPlacement.musicXml(item);
                    if (item.getTagName().equals("dynamics") && position.equals(LabelPlacement.AUTO)) {
                        boolean below = below(DYNAMIC, placement);
                        position = new LabelPlacement(null, below ? 2.0 : -1.0, 0, 0, null,
                                LabelPlacement.Vertical.BASELINE, below, true, .5);
                    }
                    placeLabels(result, start, position);
                }
            }
        }
    }

    private static void octaveShift(Element direction, Element item, Time time,
                                    String placement, boolean printed, List<Direction> result) {
        String type = item.getAttribute("type");
        String number = item.getAttribute("number"), voice = text(direction, "voice");
        var position = LabelPlacement.musicXml(item);
        if (type.equals("stop")) {
            result.add(new Direction(time, OCTAVE_END, "stop", placement.equals("below"))
                    .withOctaveSpan(new OctaveSpan(number, voice, 0, printed)).positioned(position));
        } else if (type.equals("continue")) {
            result.add(new Direction(time, OCTAVE_CONTINUE, "continue", placement.equals("below"))
                    .withOctaveSpan(new OctaveSpan(number, voice, 0, printed, OctaveSpan.Continuation.read(direction, item, printed)))
                    .positioned(position));
        } else if (type.equals("up") || type.equals("down")) {
            boolean lower = type.equals("up");
            String size = item.getAttribute("size");
            if (size.isEmpty()) size = "8";
            if (!size.equals("8") && !size.equals("15") && !size.equals("22")) return;
            int amount = size.equals("15") ? 2 : size.equals("22") ? 3 : 1;
            String suffix = size.equals("8") ? lower ? "vb" : "va" : lower ? "mb" : "ma";
            var style = TextStyle.standard(OCTAVE).withColor(NoteColors.color(item, NoteColors.BLACK));
            result.add(new Direction(time, OCTAVE, size + suffix, lower, style)
                    .withOctave(OctaveStyle.musicXml(item, lower, style.argb()))
                    .withOctaveSpan(new OctaveSpan(number, voice, lower ? amount : -amount, printed))
                    .positioned(position));
        }
    }

    private static void placeLabels(List<Direction> result, int start, LabelPlacement position) {
        if (position.equals(LabelPlacement.AUTO)) return;
        for (int i = start; i < result.size(); i++) {
            Direction d = result.get(i);
            if (d.modulation() == null && (d.mark() == WORDS || d.mark() == NAVIGATION_WORDS || d.mark() == STICKING || d.mark() == PLAY_TECHNIQUE || d.mark() == EXPRESSION
                    || d.mark() == TEMPO || d.mark() == REHEARSAL || d.mark() == SYSTEM_TEXT || d.mark() == DYNAMIC
                    || d.mark() == INSTRUMENT_CHANGE))
                result.set(i, d.positioned(position));
        }
    }

    /** Attach note-specific markings to their head even when a grace and main note share a beat. */
    static void attach(List<Direction> result, int start, int eventIndex) {
        for (int i = start; i < result.size(); i++) {
            Direction d = result.get(i);
            result.set(i, d.attached(eventIndex));
        }
    }

    // A single dynamics group can spell one sign in several parts, e.g. sf + mp.
    private static void dynamics(Element item, Time time, List<Direction> result, String placement) {
        var components = children(item, null);
        if (components.isEmpty()) return;
        var style = Enclosure.musicXml(item, false);
        style = style.withSize(TextStyle.standard(DYNAMIC).size() * MarkAppearance.fontScale(item, .45));
        if (components.size() == 1) {
            dynamic(result, time, dynamicText(components.get(0)), placement, style);
            return;
        }
        var value = new StringBuilder();
        var inline = new StringBuilder();
        for (Element symbol : components) {
            String text = dynamicText(symbol);
            value.append(text);
            var glyph = DynamicGlyph.find(text);
            if (glyph == null) inline.append(text);
            else inline.appendCodePoint(glyph.code);
        }
        String combined = value.toString();
        dynamic(result, time, DynamicGlyph.find(combined) == null ? inline.toString() : combined, placement, style);
    }

    private static String dynamicText(Element symbol) {
        return symbol.getTagName().equals("other-dynamics")
                ? DynamicGlyph.named(symbol.getAttribute("smufl"), symbol.getTextContent())
                : symbol.getTagName();
    }

    private static void dynamic(List<Direction> out, Time time, String text, String placement, TextStyle style) {
        if (!text.isBlank()) out.add(new Direction(time, DYNAMIC, text.strip(), below(DYNAMIC, placement), style));
    }

    static void note(Element note, Event event, List<Direction> result, int eventIndex) {
        Time time = event.onset();
        int start = result.size();
        // Some exporters repeat an explicit SMuFL sign in a second notations
        // group. Prefer the named technique regardless of the order of groups.
        var groups = printedNotations(note);
        if (groups.isEmpty()) return;
        var symbols = new ArrayList<Element>();
        for (Element notation : groups) {
            for (Element dynamic : children(notation, "dynamics"))
                dynamics(dynamic, time, result, dynamic.getAttribute("placement"));
            for (Element group : children(notation, "articulations")) {
                for (Element item : children(group, null)) {
                    if (item.getTagName().equals("other-articulation")) symbols.add(item);
                    if ((item.getTagName().equals("breath-mark") || item.getTagName().equals("caesura"))
                            && !"no".equals(item.getAttribute("print-object")))
                        result.add(Breath.musicXml(item, time.plus(event.duration())));
                }
            }
            for (Element ornaments : children(notation, "ornaments")) {
                ExtensionReader.ornaments(ornaments, time, result, event.chordScale());
                symbols.addAll(children(ornaments, "other-ornament"));
            }
            for (Element item : children(notation, "other-notation"))
                if ("single".equals(item.getAttribute("type"))) symbols.add(item);
            for (Element fermata : children(notation, "fermata")) {
                if (!"no".equals(fermata.getAttribute("print-object")))
                    result.add(Fermata.musicXml(fermata, time, FERMATA));
            }
            for (Element group : children(notation, "technical")) {
                for (Element mark : children(group, null)) {
                    if ("no".equals(mark.getAttribute("print-object"))) continue;
                    switch (mark.getTagName()) {
                        case "string" -> {
                            if (!has(group, "fret")) Fingering.stringNumber(mark.getTextContent(),
                                    mark.getAttribute("placement"), time, result);
                        }
                        case "other-technical" -> {
                            if (StemAttachment.recognized(mark.getAttribute("smufl"))
                                    || Articulations.beside(mark.getAttribute("smufl")) != null) continue;
                            if (InstrumentDirection.literal(mark.getAttribute("smufl")) != null) symbols.add(mark);
                            else StringTechnique.musicXml(mark, time, result, start);
                        }
                        case "fingering", "pluck" -> Fingering.musicXml(mark, time, result, start);
                        case "bend" -> Bend.musicXmlBar(mark, time, result);
                        default -> StringTechnique.musicXml(mark, time, result, start);
                    }
                }
            }
        }
        for (Element symbol : symbols) {
            String name = symbol.getAttribute("smufl");
            if (!"no".equals(symbol.getAttribute("print-object")) && Articulations.beside(name) == null)
                StringTechnique.noteSymbol(name, symbol.getAttribute("placement"), time, result, start, symbol, false);
        }
        attach(result, start, eventIndex);
    }

    static void nativeNote(Element note, Time time, List<Direction> result, int eventIndex,
                           Fingering.Visibility fingers, NativeStyle defaults) {
        int start = result.size(), first = start;
        // Chord articulations have already been attached to the first note.
        while (first > 0 && result.get(first - 1).eventIndex() == eventIndex) first--;
        for (var child = note.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element item)) continue;
            if (item.getTagName().equals("Fingering") && fingers.shows(item)) nativeItem(item, time, result, defaults);
            else if (item.getTagName().equals("Symbol") && !"0".equals(text(item, "visible"))) {
                if (NativeSymbol.literalAttached(item)) {
                    NativeSymbol.read(item, time, result);
                    continue;
                }
                String placement = text(item, "placement");
                if (placement.isBlank()) placement = text(item, "direction");
                String name = text(item, "name");
                if (Articulations.beside(name) == null) StringTechnique.noteSymbol(name, placement, time, result, first, item, true);
            }
        }
        attach(result, start, eventIndex);
    }

    record NativeStyle(TextStyle rehearsal, boolean octaveNumbers, WedgeStyle.Defaults hairpins, boolean dynamicsAbove,
                       Enclosure dynamicFrame, DirectionLine.Defaults octaveLine, double octaveScale, Element style, String dynamicMusicFont,
                       NativeSystemObjects systemObjects) {
        static final NativeStyle DEFAULT = new NativeStyle(TextStyle.standard(REHEARSAL), false,
                WedgeStyle.Defaults.STANDARD, false, Enclosure.NONE, OctaveStyle.BARE_DEFAULTS, 1.25, null, "", NativeSystemObjects.NONE);

        static NativeStyle read(Element styles, Element document) {
            var style = children(styles, "Style").stream().findFirst().orElse(null);
            boolean savedModern = document.getAttribute("version").startsWith("4.")
                    && !text(document, "programVersion").isEmpty();
            boolean numbers = style == null ? savedModern : number(style, "ottavaNumbersOnly", savedModern ? 1 : 0) != 0;
            return new NativeStyle(Enclosure.rehearsalStyle(styles, savedModern), numbers,
                    WedgeStyle.Defaults.read(styles, savedModern),
                    style != null && text(style, "dynamicsPlacement").equals("0"),
                    style == null ? Enclosure.NONE : Enclosure.nativeFrame(style, "dynamicsFrame", Enclosure.NONE),
                    style == null ? OctaveStyle.BARE_DEFAULTS : OctaveStyle.DEFAULTS.read(styles, "ottava"),
                    style == null ? 1.25 : Math.max(.1, decimal(style, "ottavaMusicalSymbolSize", 10) / 10), style,
                    nativeDynamicsMusicFont(style, savedModern), NativeSystemObjects.read(document));
        }
    }

    static void nativeItem(Element item, Time time, List<Direction> result) {
        nativeItem(item, time, result, NativeStyle.DEFAULT);
    }

    static void nativeItem(Element item, Time time, List<Direction> result, NativeStyle defaults) {
        nativeItem(item, time, result, defaults, MarkAppearance.NativeArticulation.STANDARD, Fermata.Native.STANDARD, 1);
    }

    static void nativeItem(Element item, Time time, List<Direction> result, NativeStyle defaults,
                           MarkAppearance.NativeArticulation articulation, Fermata.Native fermata, double chordScale) {
        int start = result.size();
        nativeItemContent(item, time, result, defaults, articulation, fermata, chordScale);
        defaults.systemObjects().attach(item, result, start);
    }

    private static void nativeItemContent(Element item, Time time, List<Direction> result, NativeStyle defaults,
                                          MarkAppearance.NativeArticulation articulation, Fermata.Native fermata, double chordScale) {
        if ("0".equals(text(item, "visible"))) return;
        String placement = text(item, "placement");
        if (placement.isBlank()) placement = text(item, "direction");
        int start = result.size();
        switch (item.getTagName()) {
            case "Marker", "Jump" -> Navigation.nativeItem(item, below(JUMP, placement), result, defaults.style);
            case "Breath" -> result.add(MarkAppearance.symbolDirection(time, BREATH, text(item, "symbol"),
                    placement.equals("below") || placement.equals("down"), item, 1, true));
            case "Fingering" -> {
                Fingering.nativeItem(item, Fingering.stringStyle(item) ? richText(item) : "",
                        time, placement, defaults.style(), result);
            }
            case "Ornament", "Fermata", "Articulation" -> {
                String subtype = text(item, "subtype");
                if (subtype.equals("ornamentTrill")) {
                    ExtensionReader.trill(time, below(EXTENSION, placement), result, NoteColors.nativeColor(item, NoteColors.BLACK),
                            articulation.magnification() * chordScale, articulation.distanceDelta());
                } else if (subtype.startsWith("fermata") || item.getTagName().equals("Fermata")) {
                    Direction hold = Fermata.nativeMark(item, subtype, placement, time, fermata);
                    if (!result.contains(hold)) result.add(hold);
                    return;
                } else if (subtype.equals("stringsOpenString"))
                    result.add(MarkAppearance.symbolDirection(time, OPEN_STRING, "open", below(OPEN_STRING, placement), item, 1, true));
                else if (subtype.equals("stringsUpBow") || subtype.equals("stringsDownBow"))
                    result.add(MarkAppearance.symbolDirection(time, BOW, subtype.equals("stringsUpBow") ? "up-bow" : "down-bow",
                            below(BOW, placement), item, 1, true));
                else StringTechnique.nativeItem(item, time, result);
            }
            case "Dynamic" -> {
                String subtype = text(item, "subtype");
                var style = TextStyle.standard(DYNAMIC).withColor(NoteColors.nativeColor(item, "foregroundColor",
                        NoteColors.nativeColor(item, NoteColors.BLACK)))
                        .withMusicFont(defaults.dynamicMusicFont);
                double scale = defaults.style == null ? 1 : decimal(defaults.style, "dynamicsSize", 1);
                if (scale > 0 && Double.isFinite(scale)) style = style.withSize(style.size() * scale);
                if ((placement.isBlank() || placement.equals("auto")) && defaults.dynamicsAbove()) placement = "above";
                if (defaults.dynamicFrame().visible() || has(item, "frameType"))
                    style = style.withEnclosure(Enclosure.nativeFrame(item, "frame", defaults.dynamicFrame()));
                if (has(item, "text")) {
                    var words = NativeText.read(item, style);
                    if (!words.value().isEmpty()) {
                        var glyph = words.value().length() == 1 ? DynamicGlyph.code(words.value().charAt(0)) : null;
                        if (glyph != null) dynamic(result, time, glyph.text, placement, style);
                        else addWords(result, time, DYNAMIC, words, placement, style);
                        placeLabels(result, start, LabelPlacement.nativeDynamic(item, defaults.style, below(DYNAMIC, placement)));
                        return;
                    }
                }
                if (!subtype.equals("other-dynamics") && !subtype.equals("other"))
                    dynamic(result, time, subtype, placement, style);
                placeLabels(result, start, LabelPlacement.nativeDynamic(item, defaults.style, below(DYNAMIC, placement)));
                return;
            }
            case "InstrumentChange" -> {
                TextStyle base = TextStyle.standard(INSTRUMENT_CHANGE).withFlags(true, false);
                Element root = item.getOwnerDocument().getDocumentElement();
                boolean modern = root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty();
                if (modern) base = base.withSize(2);
                if (defaults.style != null) {
                    base = NativeText.font(defaults.style, "instrumentChangeFont", base, false)
                            .withEnclosure(Enclosure.nativeFrame(defaults.style, "instrumentChangeFrame", base.enclosure()));
                    if ((placement.isBlank() || placement.equals("auto"))
                            && number(defaults.style, "instrumentChangePlacement", 0) == 1) placement = "below";
                }
                base = Enclosure.nativeItem(item, base);
                var scope = StyledText.NativeScale.Scope.STAFF;
                var inherited = NativeTextSizing.scope(defaults.style, "instrumentChange", scope);
                var words = NativeText.readAnnotation(item, base, modern).nativeScope(NativeTextSizing.localScope(item, inherited, scope));
                if (modern) words = NativeText.musicSize(words.nativeMusic(false), defaults.style, "instrumentChange", 10, 10);
                addWords(result, time, INSTRUMENT_CHANGE, words, placement, base);
                placeLabels(result, start, LabelPlacement.nativeInstrumentChange(item, defaults.style,
                        below(INSTRUMENT_CHANGE, placement)));
                return;
            }
            case "Symbol" -> NativeSymbol.read(item, time, result);
            case "HarpPedalDiagram" -> InstrumentDirection.nativeHarp(item, time, result, placement, defaults.style());
            case "Expression", "StaffText", "Sticking", "PlayTechAnnotation", "SystemText" -> {
                var root = item.getOwnerDocument().getDocumentElement();
                boolean modern = root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty();
                if (!modern && InstrumentDirection.nativeItem(item, time, result, placement)) return;
                Mark mark = item.getTagName().equals("Sticking") ? STICKING
                        : item.getTagName().equals("Expression") ? EXPRESSION
                        : item.getTagName().equals("PlayTechAnnotation") ? PLAY_TECHNIQUE
                        : item.getTagName().equals("SystemText") || !modern && text(item, "style").equals("System")
                        ? SYSTEM_TEXT : WORDS;
                var named = modern ? NativeAnnotationStyle.named(item) : null;
                String prefix = named == null ? nativeTextPrefix(item, mark) : named.prefix();
                if (mark == STICKING && placement.isBlank() && defaults.style != null)
                    placement = number(defaults.style, "stickingPlacement", 1) == 0 ? "above" : "below";
                TextStyle base = nativeStaffTextStyle(item, defaults.style, mark, prefix, named);
                StyledText words = NativeText.readAnnotation(item, base, modern);
                if (!modern && mark != PLAY_TECHNIQUE && mark != STICKING) {
                    if (Navigation.hasSign(words.value())) mark = SIGN;
                    else if (Navigation.instruction(time, words.value())) mark = JUMP;
                }
                if (mark == WORDS || mark == STICKING || mark == SYSTEM_TEXT || mark == EXPRESSION || mark == PLAY_TECHNIQUE) {
                    var scope = mark == SYSTEM_TEXT ? StyledText.NativeScale.Scope.SCORE : StyledText.NativeScale.Scope.STAFF;
                    var inherited = named == null ? NativeTextSizing.scope(defaults.style, prefix, scope)
                            : named.scope(defaults.style, scope);
                    words = words.nativeScope(NativeTextSizing.localScope(item, inherited, scope));
                    if (modern) {
                        words = words.nativeMusic(mark == PLAY_TECHNIQUE);
                        if (mark != PLAY_TECHNIQUE)
                            words = NativeText.musicSize(words, defaults.style, prefix, named == null ? 10 : named.musicPoints(), 10);
                        if (mark == WORDS && item.getTagName().equals("StaffText") && !base.enclosure().visible())
                            words = words.nativeStaffAdvance();
                        if (mark == EXPRESSION && (placement.isBlank() || placement.equals("auto"))) placement = "below";
                    }
                }
                addWords(result, time, mark, words, placement, base);
                if (mark == STICKING && result.size() > start) {
                    placeLabels(result, start, LabelPlacement.nativeSticking(item, defaults.style, below(mark, placement)));
                    return;
                }
                if (modern && result.size() > start && (mark == WORDS || mark == PLAY_TECHNIQUE || mark == SYSTEM_TEXT
                        || mark == EXPRESSION)) {
                    placeLabels(result, start, LabelPlacement.nativeText(item, defaults.style, prefix, below(mark, placement)));
                    return;
                }
            }
            case "Tempo" -> {
                // Older scores often hide playback-only tempo ramps with white ink.
                for (Element color : children(item, "color")) {
                    if ("0".equals(color.getAttribute("a")) || ("255".equals(color.getAttribute("r"))
                            && "255".equals(color.getAttribute("g")) && "255".equals(color.getAttribute("b")))) return;
                }
                var root = item.getOwnerDocument().getDocumentElement();
                boolean modern = root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty();
                if (!modern) {
                    add(result, time, TEMPO, richText(item), placement);
                    break;
                }
                var base = TextStyle.standard(TEMPO).withSize(2.4).withFlags(true, false).withFamilies(List.of("Edwin"));
                if (defaults.style != null) {
                    base = NativeText.font(defaults.style, "tempoFont", base, false);
                    if ((placement.isBlank() || placement.equals("auto")) && number(defaults.style, "tempoPlacement", 0) == 1)
                        placement = "below";
                }
                base = Enclosure.nativeItem(item, base);
                var scope = StyledText.NativeScale.Scope.SCORE;
                var inherited = NativeTextSizing.scope(defaults.style, "tempo", scope);
                var words = NativeText.readAnnotation(item, base, true)
                        .nativeScope(NativeTextSizing.localScope(item, inherited, scope)).nativeTempoMusic();
                words = NativeText.musicSize(words, defaults.style, "tempo", 20, 20);
                addWords(result, time, TEMPO, words, placement, base);
                placeLabels(result, start, LabelPlacement.nativeText(item, defaults.style, "tempo", below(TEMPO, placement)));
                return;
            }
            case "RehearsalMark" -> {
                var base = Enclosure.nativeItem(item, defaults.rehearsal);
                var root = item.getOwnerDocument().getDocumentElement();
                boolean modern = root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty();
                if (modern && (placement.isBlank() || placement.equals("auto")) && defaults.style != null
                        && number(defaults.style, "rehearsalMarkPlacement", 0) == 1) placement = "below";
                var words = NativeText.readAnnotation(item, base, modern);
                if (modern) {
                    var scope = StyledText.NativeScale.Scope.SCORE;
                    var inherited = NativeTextSizing.scope(defaults.style, "rehearsalMark", scope);
                    words = words.nativeScope(NativeTextSizing.localScope(item, inherited, scope)).nativeMusic(false);
                    words = NativeText.musicSize(words, defaults.style, "rehearsalMark", 14, 10);
                }
                addWords(result, time, REHEARSAL, words, placement, base);
                if (modern) {
                    placeLabels(result, start, LabelPlacement.nativeRehearsal(item, defaults.style, below(REHEARSAL, placement)));
                    return;
                }
            }
            case "Ottava" -> nativeOctave(item, time, result, defaults, item.getAttribute("id"), true);
            case "Spanner" -> {
                if ("Ottava".equals(item.getAttribute("type"))) {
                    if (has(item, "prev")) add(result, time, OCTAVE_END, "stop", placement);
                    for (Element ottava : children(item, "Ottava")) nativeItem(ottava, time, result, defaults);
                    return;
                }
            }
        }
        if (result.size() > start) placeLabels(result, start, LabelPlacement.nativeItem(item));
    }

    private static String nativeDynamicsMusicFont(Element style, boolean savedModern) {
        if (style != null) {
            boolean override = number(style, "dynamicsOverrideFont", 0) != 0;
            String family = text(style, override ? "dynamicsFont" : "musicalSymbolFont");
            if (!family.isBlank()) return family;
        }
        return savedModern ? "Leland" : "";
    }

    private static String nativeTextPrefix(Element item, Mark mark) {
        String style = text(item, "style");
        if (style.matches("user_(?:[1-9]|1[0-2])")) return "user" + style.substring(5);
        if (style.equals("sticking") || mark == STICKING) return "sticking";
        return switch (mark) {
            case SYSTEM_TEXT -> "systemText";
            case EXPRESSION -> "expression";
            default -> "staffText";
        };
    }

    private static TextStyle nativeStaffTextStyle(Element item, Element styles, Mark mark, String prefix,
                                                  NativeAnnotationStyle named) {
        TextStyle base = TextStyle.standard(mark);
        Element root = item.getOwnerDocument().getDocumentElement();
        if (root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty())
            base = base.withSize(2);
        if (named != null) base = named.appearance();
        if (styles != null) {
            base = NativeText.font(styles, prefix + "Font", base, false);
            base = base.withEnclosure(Enclosure.nativeFrame(styles, prefix + "Frame", base.enclosure()));
        }
        base = NativeText.font(item, "", base, false);
        return Enclosure.nativeItem(item, base);
    }

    static void nativeOctave(Element item, Time time, List<Direction> result, NativeStyle defaults,
                             String number, boolean printed) {
        String label = text(item, "subtype");
        if (!label.matches("(8v|15m|22m)[ab]")) return;
        boolean lower = label.endsWith("b");
        boolean numbers = number(item, "numbersOnly", defaults.octaveNumbers ? 1 : 0) != 0;
        String display = numbers ? label.substring(0, label.length() - 2) : label;
        var span = OctaveSpan.standard(OCTAVE, label, lower);
        String opening = OctaveStyle.nativeLabel(defaults.style, label, numbers, false, display);
        String repeated = OctaveStyle.nativeLabel(defaults.style, label, numbers, true, display);
        var fallback = nativeOctaveFallback(item, defaults.style, lower);
        Double distance = nativeOctaveDistance(item, defaults.style);
        var positions = nativeOctaveSegments(item, lower, fallback, distance);
        OctaveStyle.NativeSegment fallbackPosition = null;
        if (fallback != null) fallbackPosition = modernOctavePosition(fallback, lower, false, distance);
        else if (distance != null) {
            var placement = new LabelPlacement(null, null, 0, 0, null,
                    LabelPlacement.Vertical.BASELINE, false, true, distance);
            fallbackPosition = new OctaveStyle.NativeSegment(placement, 0, false);
        }
        var position = fallbackPosition == null ? LabelPlacement.AUTO : fallbackPosition.position();
        if (!positions.isEmpty()) position = positions.get(0).position();
        var appearance = OctaveStyle.nativeItem(item, lower, defaults.octaveLine, defaults.octaveScale, opening, repeated,
                fallbackPosition, positions);
        if ((appearance.start() != null && !appearance.start().isBlank() && OctaveGlyph.find(appearance.start()) == null)
                || (appearance.continuation() != null && !appearance.continuation().isBlank()
                && OctaveGlyph.find(appearance.continuation()) == null)) {
            var font = TextStyle.standard(OCTAVE).withSize(2).withFamilies(List.of("Edwin"));
            if (defaults.style != null) font = NativeText.font(defaults.style, "ottavaFont", font, false);
            font = font.withColor(appearance.line().argb());
            var scope = NativeTextSizing.scope(defaults.style, "ottava", StyledText.NativeScale.Scope.STAFF);
            appearance = appearance.withTextAppearance(new OctaveStyle.TextAppearance(
                    NativeText.font(item, "beginFont", font, false), NativeText.font(item, "continueFont", font, false), scope));
        }
        result.add(new Direction(time, OCTAVE, display, lower,
                TextStyle.standard(OCTAVE).withColor(NoteColors.nativeColor(item, NoteColors.BLACK)))
                .withOctave(appearance)
                .withOctaveSpan(new OctaveSpan(number, "", span.octaves(), printed))
                .positioned(position));
    }

    private static NativeLinePositions.Segment nativeOctaveFallback(Element item, Element style, boolean below) {
        String version = item.getOwnerDocument().getDocumentElement().getAttribute("version");
        if (version.startsWith("2.")) return null;
        var position = style == null ? null : NativeLinePositions.style(style, below ? "ottavaPosBelow" : "ottavaPosAbove");
        if (position == null && version.startsWith("4."))
            position = new NativeLinePositions.Segment(0, below ? 2.0 : -2.0, 0, true);
        return position;
    }

    private static Double nativeOctaveDistance(Element item, Element style) {
        String version = item.getOwnerDocument().getDocumentElement().getAttribute("version");
        if (version.startsWith("2.") || version.isBlank()) return null;
        double fallback = style == null ? .7 : decimal(style, "ottavaMinDistance", .7);
        return Math.max(0, decimal(item, "minDistance", fallback));
    }

    private static OctaveStyle.NativeSegment modernOctavePosition(NativeLinePositions.Segment segment, boolean below,
                                                                 boolean authoredStaff, Double distance) {
        var position = new LabelPlacement(null, segment.y(), segment.x(), 0, null,
                LabelPlacement.Vertical.BASELINE, below, segment.autoplace(), distance);
        return new OctaveStyle.NativeSegment(position, segment.endX(), authoredStaff);
    }

    private static List<OctaveStyle.NativeSegment> nativeOctaveSegments(Element item, boolean below,
                                                                       NativeLinePositions.Segment fallback, Double distance) {
        boolean legacy = item.getOwnerDocument().getDocumentElement().getAttribute("version").startsWith("2.");
        var segments = new ArrayList<OctaveStyle.NativeSegment>();
        boolean authored = false;
        if (legacy) {
            // Legacy segments store their vertical position from the staff top.
            // The saved horizontal coordinate describes the original layout.
            for (var segment : children(item, "Segment")) {
                var positions = children(segment, "pos");
                var position = LabelPlacement.AUTO;
                if (!positions.isEmpty() && positions.get(0).hasAttribute("y")) {
                    double y = Double.parseDouble(positions.get(0).getAttribute("y"));
                    position = new LabelPlacement(null, y, 0, 0, null, LabelPlacement.Vertical.BASELINE, false, false);
                    authored = true;
                }
                var end = children(segment, "off2").stream().findFirst().orElse(null);
                double extension = NativeLinePositions.coordinate(end, "x");
                authored |= extension != 0;
                segments.add(new OctaveStyle.NativeSegment(position, extension));
            }
        } else {
            var source = children(item, "Segment");
            var parsed = NativeLinePositions.read(item, fallback);
            for (int i = 0; i < parsed.size(); i++) {
                Element segment = source.get(i);
                boolean positioned = has(segment, "offset");
                authored |= positioned || has(segment, "off2") || has(segment, "autoplace");
                Double clearance = distance;
                if (has(segment, "minDistance")) clearance = Math.max(0, decimal(segment, "minDistance", .7));
                segments.add(modernOctavePosition(parsed.get(i), below, positioned, clearance));
            }
        }
        return authored ? List.copyOf(segments) : List.of();
    }

    // Native HairPin spans share the same endpoint syntax for wedges and text lines.
    static boolean nativeHairpin(Element pin, Time time, List<Direction> out, int id, WedgeStyle.Defaults defaults) {
        String side = text(pin, "direction");
        if (side.isBlank() || side.equals("auto")) side = text(pin, "placement");
        if (side.isBlank()) side = defaults.below() ? "below" : "above";
        String subtype = text(pin, "subtype");
        if (!subtype.equals("2") && !subtype.equals("3")) {
            Mark mark = switch (subtype) {
                case "0", "" -> CRESCENDO;
                case "1" -> DIMINUENDO;
                default -> null;
            };
            if (mark != null) wedge(out, time, mark, Integer.toString(id), side, WedgeStyle.nativeItem(pin, defaults, below(mark, side)),
                    LabelPlacement.nativeItem(pin));
            return false;
        }
        boolean lower = below(CRESCENDO, side);
        var line = defaults.words().line(pin, lower);
        var style = NativeText.font(pin, "beginFont", defaults.font(), false);
        boolean growing = subtype.equals("2");
        var inherited = growing ? defaults.crescendo() : defaults.diminuendo();
        var scope = inherited.nativeScale().scope();
        var start = (has(pin, "beginText") ? NativeText.styleField(pin, "beginText", style) : inherited).nativeScope(scope);
        var continuation = (has(pin, "continueText") ? NativeText.styleField(pin, "continueText", style)
                : growing ? defaults.crescContinuation() : defaults.dimContinuation()).nativeScope(scope);
        var words = new Extension.LineText(continuation,
                NativeText.styleField(pin, "endText", style).nativeScope(scope), number(pin, "lineVisible", 1) != 0);
        var kind = line.stroke().solid() ? Extension.Kind.SOLID : Extension.Kind.DASHES;
        var span = new Extension(kind, Extension.Action.START, "hairpin:" + id,
                Extension.PedalSign.DEFAULT, line, words);
        out.add(new Direction(time, EXTENSION, start, lower, style, -1, null, span));
        return true;
    }

    private static String richText(Element parent) {
        return NativeText.read(parent, TextStyle.standard(WORDS)).value();
    }

    // Preserve separate labels unless a whitespace boundary indicates a phrase.
    private static boolean inlineWords(Element previous, Element next) {
        if (previous.hasAttribute("enclosure") || next.hasAttribute("enclosure")) return false;
        if (!next.getTagName().equals("words") || "no".equals(next.getAttribute("print-object"))) return false;
        for (String attr : List.of("default-x", "default-y", "relative-x", "relative-y", "halign", "valign"))
            if (next.hasAttribute(attr)) return false;
        String left = previous.getTextContent(), right = next.getTextContent();
        return !left.equals(left.stripTrailing()) || !right.equals(right.stripLeading())
                || "preserve".equals(next.getAttribute("xml:space"));
    }

    private static void addWords(List<Direction> result, Time time, Mark mark, StyledText words,
                                 String placement, TextStyle style) {
        if (words.value().isEmpty()) return;
        if (words.runs().size() == 1) {
            style = words.runs().get(0).style().withEnclosure(style.enclosure());
            if (!style.hasExplicitAppearance()) words = words.withRuns(List.of());
        }
        if (mark == JUMP || mark == SIGN) style = style.withEnclosure(Enclosure.NONE);
        result.add(new Direction(time, mark, words, below(mark, placement), style, -1, null));
    }

    private static void wedge(List<Direction> result, Time time, Mark mark, String number, String placement,
                              WedgeStyle style, LabelPlacement position) {
        result.add(new Direction(time, mark, new StyledText(number.isBlank() ? "1" : number.strip()),
                below(mark, placement), TextStyle.standard(mark), -1, null, null, null, List.of(), style).positioned(position));
    }

    private static void add(List<Direction> result, Time time, Mark mark, String text, String placement) {
        String value = text.strip();
        if (value.isEmpty() && (mark == CRESCENDO || mark == DIMINUENDO || mark == STOP)) value = "1";
        if (!value.isEmpty()) result.add(new Direction(time, mark, value, below(mark, placement)));
    }

    private static boolean below(Mark mark, String placement) {
        return switch (placement) {
            case "above", "up" -> false;
            case "below", "down" -> true;
            default -> mark == DYNAMIC || mark == CRESCENDO || mark == DIMINUENDO || mark == STICKING;
        };
    }
}

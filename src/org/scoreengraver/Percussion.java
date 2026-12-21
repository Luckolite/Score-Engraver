package org.scoreengraver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import org.scoreengraver.InstrumentDirection.Symbol;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Percussion direction names are distinct from the instruments sounding a note. */
final class Percussion {
    private Percussion() {}

    private static final Map<String, Symbol> SYMBOLS = new HashMap<>();
    private static final Map<String, String> XML = new HashMap<>();

    private static void add(String value, String name, int code, double width, double up) {
        add(value, name, code, width, up, .08);
    }

    private static void add(String value, String name, int code, double width, double up, double down) {
        XML.put(value, name);
        SYMBOLS.put(name, new Symbol(code, width, up + down, down));
    }

    private static void tips(String name, int code, double width, double height, double... angled) {
        SYMBOLS.put(name + "Up", new Symbol(code, width, height + .08, .08));
        SYMBOLS.put(name + "Down", new Symbol(code + 1, width, height + .08, .08));
        if (angled.length == 0) return;
        int right = code == 0xe7d9 ? 0xe7ed : code + 2;
        SYMBOLS.put(name + "Right", new Symbol(right, angled[0], angled[1] + .08, .08));
        SYMBOLS.put(name + "Left", new Symbol(right + 1, angled[0], angled[1] + .08, .08));
    }

    static {
        add("glass harmonica", "pictGlassHarmonica", 0xe765, 3.64, 2.08);
        add("glass harp", "pictGlassHarp", 0xe764, 2.66, 1.64);
        add("wind chimes", "pictWindChimesGlass", 0xe6c1, 3.47, 3.12);
        add("agogo", "pictAgogo", 0xe717, 1.77, 2.99);
        add("almglocken", "pictAlmglocken", 0xe712, 1.84, 2.54);
        add("bell", "pictBell", 0xe714, 2.72, 2.97);
        add("bell plate", "pictBellPlate", 0xe713, 2.15, 2.44);
        add("bell tree", "pictBellTree", 0xe71a, 2.16, 3.04);
        add("brake drum", "pictBrakeDrum", 0xe6e1, 3.15, 3.15);
        add("cencerro", "pictCencerro", 0xe716, 1.01, 2.99);
        add("chain rattle", "pictChainRattle", 0xe748, 3.4, 1.31);
        add("Chinese cymbal", "pictChineseCymbal", 0xe726, 5.05, 1.21);
        add("cowbell", "pictCowBell", 0xe711, 1.8, 2.57);
        add("crash cymbals", "pictCrashCymbals", 0xe720, .85, 3.13);
        add("crotale", "pictCrotales", 0xe6ae, 4.71, 1.42);
        add("cymbal tongs", "pictCymbalTongs", 0xe728, 3.19, 1.14);
        add("domed gong", "pictGongWithButton", 0xe733, 2.75, 3.21);
        add("finger cymbals", "pictFingerCymbals", 0xe727, .98, 2.13);
        add("flexatone", "pictFlexatone", 0xe740, 1.45, 3.12);
        add("gong", "pictGong", 0xe732, 2.75, 3.21);
        add("hi-hat", "pictHiHat", 0xe722, 3.13, .85);
        add("high-hat cymbals", "pictHiHatOnStand", 0xe723, 3.13, 3.84);
        add("handbell", "pictHandbell", 0xe715, 2.72, 3.58);
        add("jaw harp", "pictJawHarp", 0xe767, 2, 2);
        add("jingle bells", "pictJingleBells", 0xe719, 3.56, 2.78);
        add("musical saw", "pictMusicalSaw", 0xe766, 3.45, 1.36, .81);
        add("shell bells", "pictShellBells", 0xe718, 2, 2);
        add("sistrum", "pictSistrum", 0xe746, 2.89, 3.18);
        add("sizzle cymbal", "pictSizzleCymbal", 0xe724, 3.13, .56);
        add("sleigh bells", "pictSleighBell", 0xe710, 5.36, 1.95);
        add("suspended cymbal", "pictSuspendedCymbal", 0xe721, 3.13, .34);
        add("tam tam", "pictTamTam", 0xe730, 4.09, 2.99);
        add("tam tam with beater", "pictTamTamWithBeater", 0xe731, 3.94, 2.98);
        add("triangle", "pictTriangle", 0xe700, 4.15, 3.15);
        add("Vietnamese hat", "pictVietnameseHat", 0xe725, 3.87, 2.57);
        add("bamboo scraper", "pictBambooScraper", 0xe6fb, 3.58, 1.23);
        add("board clapper", "pictBoardClapper", 0xe6f7, 3.65, 3.04);
        add("cabasa", "pictCabasa", 0xe743, 1.62, 3.12);
        add("castanets", "pictCastanets", 0xe6f8, 2.14, 2.15);
        add("castanets with handle", "pictCastanetsWithHandle", 0xe6f9, 1.19, 3);
        add("claves", "pictClaves", 0xe6f2, 2.48, 2.99);
        add("football rattle", "pictFootballRatchet", 0xe6f5, 4.8, 2.74);
        add("guiro", "pictGuiro", 0xe6f3, 4, 1.54);
        add("log drum", "pictLogDrum", 0xe6df, 4.67, 2.15);
        add("maraca", "pictMaraca", 0xe741, 1.62, 3.12);
        add("maracas", "pictMaracas", 0xe742, 4.12, 2.92);
        add("quijada", "pictQuijada", 0xe6fa, 4.31, 1.34);
        add("rainstick", "pictRainstick", 0xe747, 1.03, 3.12);
        add("ratchet", "pictRatchet", 0xe6f4, 2.78, 3.15);
        add("reco-reco", "pictRecoReco", 0xe6fc, 4.01, .6);
        add("sandpaper blocks", "pictSandpaperBlocks", 0xe762, 3.74, 2.96);
        add("slit drum", "pictSlitDrum", 0xe6e0, 4.14, 2.15);
        add("temple block", "pictTempleBlocks", 0xe6f1, 3.73, 2.14);
        add("vibraslap", "pictVibraslap", 0xe745, 2.94, 2.09);
        add("whip", "pictWhip", 0xe6f6, 2.8, 3.42);
        add("wood block", "pictWoodBlock", 0xe6f0, 3.13, 2.13);
        add("celesta", "pictCelesta", 0xe6b0, 4.79, 3.12);
        add("chimes", "pictChimes", 0xe6c2, 4.19, 3.45);
        add("glockenspiel", "pictGlsp", 0xe6a0, 4.79, 3.12);
        add("lithophone", "pictLithophone", 0xe6b1, 4.54, 2.99);
        add("mallet", "pictBeaterMallet", 0xe7df, 1.62, 2.98);
        add("marimba", "pictMar", 0xe6a6, 4.79, 3.13);
        add("steel drums", "pictSteelDrums", 0xe6af, 4.22, 3);
        add("tubaphone", "pictTubaphone", 0xe6b2, 4.79, 3.12);
        add("tubular chimes", "pictTubularBells", 0xe6c0, 3.75, 3.11);
        add("vibraphone", "pictVib", 0xe6a7, 4.79, 3.12);
        add("xylophone", "pictXyl", 0xe6a1, 4.79, 3.12);
        add("bass drum", "pictBassDrum", 0xe6d4, 1.53, 3.11);
        add("bass drum on side", "pictBassDrumOnSide", 0xe6d5, 3.11, 1.52);
        add("bongos", "pictBongos", 0xe6dd, 4.92, 3.14);
        add("Chinese tomtom", "pictTomTomChinese", 0xe6d8, 5.1, 2.2);
        add("conga drum", "pictConga", 0xe6de, 2.36, 3.15);
        add("cuica", "pictCuica", 0xe6e4, 2.7, 2.62);
        add("goblet drum", "pictGobletDrum", 0xe6e2, 2.92, 3.15);
        add("Indo-American tomtom", "pictTomTomIndoAmerican", 0xe6da, 5.1, 2.2);
        add("Japanese tomtom", "pictTomTomJapanese", 0xe6d9, 5.1, 2.2);
        add("military drum", "pictSnareDrumMilitary", 0xe6d3, 1.66, 3.94);
        add("snare drum", "pictSnareDrum", 0xe6d1, 3.94, 1.66);
        add("snare drum snares off", "pictSnareDrumSnaresOff", 0xe6d2, 3.94, 1.66);
        add("tabla", "pictTabla", 0xe6e3, 3.06, 2.3);
        add("tambourine", "pictTambourine", 0xe6db, 3.64, 3.65);
        add("tenor drum", "pictTenorDrum", 0xe6d6, 1.66, 4.15);
        add("timbales", "pictTimbales", 0xe6dc, 4.45, 3.15);
        add("tomtom", "pictTomTom", 0xe6d7, 2.15, 2.15);
        add("anvil", "pictAnvil", 0xe701, 3.91, 2.4);
        add("auto horn", "pictCarHorn", 0xe755, 3.88, 1.68);
        add("bird whistle", "pictBirdWhistle", 0xe751, 2.85, 3.15);
        add("cannon", "pictCannon", 0xe761, 3.38, 3.12);
        add("duck call", "pictDuckCall", 0xe757, 4.45, 1.62);
        add("gun shot", "pictPistolShot", 0xe760, 5.08, 2.35);
        add("klaxon horn", "pictKlaxonHorn", 0xe756, 3.2, 3.13);
        add("lions roar", "pictLionsRoar", 0xe763, 2.86, 2.58);
        add("lotus flute", "pictLotusFlute", 0xe75a, 3.52, 1.11);
        add("megaphone", "pictMegaphone", 0xe759, 4.1, 3.13);
        add("police whistle", "pictPoliceWhistle", 0xe752, 3.96, 2.16);
        add("siren", "pictSiren", 0xe753, 3.5, 3.15);
        add("slide whistle", "pictSlideWhistle", 0xe750, 3.9, 3.44);
        add("thunder sheet", "pictThundersheet", 0xe744, 4.09, 2.99);
        add("wind machine", "pictWindMachine", 0xe754, 5.57, 3.15);
        add("wind whistle", "pictWindWhistle", 0xe758, 4.9, 1.65);
        add("bow", "pictBeaterBow", 0xe7de, .38, 3.11);
        add("coin", "pictCoins", 0xe7e7, 5.47, 3.3);
        add("drum stick", "pictDrumStick", 0xe7e8, .22, 2.65);
        add("finger", "pictBeaterFinger", 0xe7e4, 2.07, 2.84);
        add("fingernail", "pictBeaterFingernails", 0xe7e6, 1.22, .77);
        add("fist", "pictBeaterFist", 0xe7e5, 2.04, 1.72);
        add("guiro scraper", "pictBeaterGuiroScraper", 0xe7dd, 1.59, 3.14);
        add("hammer", "pictBeaterHammer", 0xe7e1, 2.23, 2.71);
        add("hand", "pictBeaterHand", 0xe7e3, 2.07, 2.98);
        add("jazz stick", "pictBeaterJazzSticksUp", 0xe7d3, .57, 3.24);
        add("knitting needle", "pictBeaterKnittingNeedle", 0xe7e2, 1.13, 3.13);
        add("metal hammer", "pictBeaterMetalHammer", 0xe7e0, 1.59, 2.98);
        add("slide brush on gong", "pictSlideBrushOnGong", 0xe734, 3.39, 1.14);
        add("snare stick", "pictBeaterSnareSticksUp", 0xe7d1, .57, 2.93);
        add("spoon mallet", "pictBeaterSpoonWoodenMallet", 0xe7dc, 1.77, 2.72);
        add("superball", "pictSuperball", 0xe7b2, .92, .92);
        add("triangle beater", "pictBeaterTriangleUp", 0xe7d5, 1.64, 3.15);
        add("triangle beater plain", "pictBeaterTrianglePlain", 0xe7ef, 1.52, 2.54);
        add("wire brush", "pictBeaterWireBrushesUp", 0xe7d7, 1.63, 3.14);
        add("center", "pictCenter1", 0xe7fe, 2.14, 2.14);
        add("rim", "pictOnRim", 0xe7f4, 2.02, 2.02);
        add("cymbal bell", "pictBellOfCymbal", 0xe72a, 3.49, 2.33);
        add("cymbal edge", "pictEdgeOfCymbal", 0xe729, 4.83, 2.14);
        add("timpani", "pictTimpani", 0xe6d0, 3.77, 3.36);
        XML.put("chime hammer", XML.get("hammer"));
        tips("pictBeaterSoftXylophone", 0xe770, .92, 2.96, 1.75, 2.64);
        tips("pictBeaterMediumXylophone", 0xe774, .92, 2.97, 1.75, 2.65);
        tips("pictBeaterHardXylophone", 0xe778, .92, 2.97, 1.75, 2.65);
        tips("pictBeaterWoodXylophone", 0xe77c, .92, 2.98, 1.75, 2.65);
        tips("pictBeaterSoftGlockenspiel", 0xe780, .56, 2.98, 1.65, 2.62);
        tips("pictBeaterHardGlockenspiel", 0xe784, .44, 2.92, 1.6, 2.56);
        tips("pictBeaterSoftTimpani", 0xe788, .87, 3.06, 1.9, 2.83);
        tips("pictBeaterMediumTimpani", 0xe78c, .87, 3.06, 1.9, 2.83);
        tips("pictBeaterHardTimpani", 0xe790, .87, 3.05, 1.9, 2.83);
        tips("pictBeaterWoodTimpani", 0xe794, .87, 3.06, 1.9, 2.83);
        tips("pictBeaterSoftBassDrum", 0xe798, 1.28, 3.05);
        tips("pictBeaterMediumBassDrum", 0xe79a, 1.28, 3.05);
        tips("pictBeaterHardBassDrum", 0xe79c, 1.28, 3.05);
        tips("pictBeaterMetalBassDrum", 0xe79e, 1.28, 3.05);
        tips("pictBeaterDoubleBassDrum", 0xe7a0, 1.28, 3.06);
        tips("pictBeaterSoftYarn", 0xe7a2, 1.1, 3.03, 1.82, 2.71);
        tips("pictBeaterMediumYarn", 0xe7a6, 1.1, 3.04, 1.83, 2.72);
        tips("pictBeaterHardYarn", 0xe7aa, 1.1, 3.03, 1.83, 2.71);
        tips("pictBeaterSuperball", 0xe7ae, .92, 2.52, 1.52, 2.26);
        tips("pictWoundHard", 0xe7b3, .92, 2.98, 1.75, 2.65);
        tips("pictWoundSoft", 0xe7b7, .92, 2.98, 1.75, 2.65);
        tips("pictGumSoft", 0xe7bb, 1.01, 3.05, 1.98, 2.88);
        tips("pictGumMedium", 0xe7bf, 1.01, 3.05, 1.98, 2.88);
        tips("pictGumHard", 0xe7c3, 1.01, 3.05, 1.98, 2.88);
        tips("pictBeaterMetal", 0xe7c7, .92, 2.98, 1.75, 2.65);
        tips("pictBeaterHammerWood", 0xe7cb, 2.25, 3.06);
        tips("pictBeaterHammerPlastic", 0xe7cd, 2.25, 3.06);
        tips("pictBeaterHammerMetal", 0xe7cf, 2.25, 3.06);
        tips("pictBeaterSnareSticks", 0xe7d1, .57, 2.93);
        tips("pictBeaterJazzSticks", 0xe7d3, .57, 3.24);
        tips("pictBeaterTriangle", 0xe7d5, 1.64, 3.15);
        tips("pictBeaterWireBrushes", 0xe7d7, 1.63, 3.14);
        tips("pictBeaterBrassMallets", 0xe7d9, 1.19, 3.16, 2.11, 3.01);
    }

    static void register(Map<String, Symbol> target) { target.putAll(SYMBOLS); }

    static Symbol symbol(String name) {
        return name.startsWith("pict") ? InstrumentDirection.find(name) : null;
    }

    private static String stick(Element stick) {
        String type = text(stick, "stick-type");
        String material = switch (text(stick, "stick-material")) {
            case "soft" -> "Soft";
            case "medium" -> "Medium";
            case "hard" -> "Hard";
            case "shaded" -> "Wood";
            case "x" -> "Metal";
            default -> "";
        };
        String base = switch (type) {
            case "timpani" -> "pictBeater" + material + "Timpani";
            case "xylophone" -> material.equals("Metal") ? "pictBeaterMetal" : "pictBeater" + material + "Xylophone";
            case "bass drum" -> "pictBeater" + material + "BassDrum";
            case "double bass drum" -> "pictBeaterDoubleBassDrum";
            case "glockenspiel" -> "pictBeater" + material + "Glockenspiel";
            case "gum" -> "pictGum" + material;
            case "superball" -> "pictBeaterSuperball";
            case "wound" -> "pictWound" + material;
            case "yarn" -> "pictBeater" + material + "Yarn";
            case "hammer" -> switch (material) {
                case "Wood" -> "pictBeaterHammerWood";
                case "Soft" -> "pictBeaterHammerPlastic";
                case "Metal" -> "pictBeaterHammerMetal";
                default -> "";
            };
            default -> "";
        };
        return base + "Up";
    }

    static void musicXml(Element group, Time time, List<Direction> out, String placement) {
        for (Element item : children(group, null)) {
            String value = item.getTextContent().strip();
            boolean stick = item.getTagName().equals("stick");
            if (item.getTagName().equals("timpani")) value = "timpani";
            String name = item.getAttribute("smufl");
            if (symbol(name) == null && name.startsWith("pict") && InstrumentDirection.literal(name) != null) {
                out.add(MarkAppearance.symbolDirection(time, Mark.INSTRUMENT_SYMBOL, name, placement.equals("below"), item, .78, false));
                continue;
            }
            if (symbol(name) == null) name = stick ? stick(item) : XML.getOrDefault(value, "");
            if (name.endsWith("Up")) {
                String tip = switch (item.getAttribute("tip")) {
                    case "down", "southeast", "southwest" -> "Down";
                    case "northwest", "left" -> "Left";
                    case "northeast", "right" -> "Right";
                    default -> "Up";
                };
                String variant = name.substring(0, name.length() - 2) + tip;
                if (symbol(variant) != null) name = variant;
            }
            boolean below = placement.equals("below");
            if (symbol(name) != null) out.add(new Direction(time, Mark.INSTRUMENT_SYMBOL, name, below));
            else {
                // Preserve the instruction when the font has no matching stick material.
                if (stick) value = (text(item, "stick-material") + " " + text(item, "stick-type") + " stick").strip();
                if (!value.isEmpty()) out.add(new Direction(time, Mark.WORDS, value, below));
            }
        }
    }
}

package org.scoreengraver;

import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.StringTechnique.Sign;

/** Instrument-specific note attachments using the shared technical-sign placement rules. */
final class TechniqueSigns {
    private TechniqueSigns() {}

    static void register(Map<String, Sign> signs) {
        signs.put("brassFlip", new Sign(0xe5e1, 1.52, 1.13));
        signs.put("brassSmear", new Sign(0xe5e2, 1.23, .68));
        signs.put("brassBend", new Sign(0xe5e3, 1.57, 1.13));
        signs.put("brassJazzTurn", new Sign(0xe5e4, 2.48, .98));
        signs.put("brassHarmonMuteClosed", new Sign(0xe5e8, -.296, 1.764, 1.41, .28));
        signs.put("brassHarmonMuteStemHalfLeft", new Sign(0xe5e9, -.216, 1.644, 1.44, .26));
        signs.put("brassHarmonMuteStemHalfRight", new Sign(0xe5ea, -.2, 1.632, 1.44, .26));
        signs.put("brassHarmonMuteStemOpen", new Sign(0xe5eb, -.232, 1.664, 1.44, .24));
        signs.put("brassValveTrill", new Sign(0xe5ef, 1.22, 1.22));
        signs.put("doubleTongueAbove", new Sign(0xe5f0, 1.79, .96));
        signs.put("doubleTongueBelow", new Sign(0xe5f1, 1.79, .96));
        signs.put("tripleTongueAbove", new Sign(0xe5f2, 2.31, .96));
        signs.put("tripleTongueBelow", new Sign(0xe5f3, 2.31, .96));
        signs.put("windClosedHole", new Sign(0xe5f4, 1.22, 1.22));
        signs.put("windThreeQuartersClosedHole", new Sign(0xe5f5, 1.22, 1.22));
        signs.put("windHalfClosedHole1", new Sign(0xe5f6, 1.22, 1.22));
        signs.put("windHalfClosedHole2", new Sign(0xe5f7, 1.22, 1.22));
        signs.put("windHalfClosedHole3", new Sign(0xe5f8, 1.22, 1.22));
        signs.put("windOpenHole", new Sign(0xe5f9, 1.22, 1.22));
        signs.put("windTrillKey", new Sign(0xe5fa, 2.83, 1.54));
        signs.put("pluckedWithFingernails", new Sign(0xe636, 0, 1.6, 1, .01));
        signs.put("pluckedFingernailFlick", new Sign(0xe637, 1.01, 1.6));
        signs.put("keyboardPedalHeel1", new Sign(0xe661, 1.71, 2.13));
        signs.put("keyboardPedalHeel2", new Sign(0xe662, 1.71, 2.13));
        signs.put("keyboardPedalHeel3", new Sign(0xe663, 2, 2));
        signs.put("keyboardPedalToe1", new Sign(0xe664, 1.76, 2.13));
        signs.put("keyboardPedalToe2", new Sign(0xe665, 1.76, 2.13));
        signs.put("keyboardPedalHeelToe", new Sign(0xe666, 1.71, 3.26));
        signs.put("keyboardPedalHeelToToe", new Sign(0xe674, 3.56, 2.92));
        signs.put("keyboardPedalToeToHeel", new Sign(0xe675, 3.55, 2.92));
        signs.put("guitarLeftHandTapping", new Sign(0xe840, 0, 1.59, 1.37, .23));
        signs.put("guitarRightHandTapping", new Sign(0xe841, .79, 1.01));
        signs.put("guitarGolpe", new Sign(0xe842, 1.08, 1.13));
        signs.put("handbellsMartellato", new Sign(0xe810, 1.03, 1.52));
        signs.put("handbellsMartellatoLift", new Sign(0xe811, 1.66, 2.05));
        signs.put("handbellsHandMartellato", new Sign(0xe812, -.064, 1.128, 2.01, 0));
        signs.put("handbellsMutedMartellato", new Sign(0xe813, 1.92, 2.01));
        signs.put("handbellsMalletBellSuspended", new Sign(0xe814, 1.13, 1.70));
        signs.put("handbellsMalletBellOnTable", new Sign(0xe815, 1.13, 1.70));
        signs.put("handbellsMalletLft", new Sign(0xe816, 1.74, 2.23));
        signs.put("handbellsPluckLift", new Sign(0xe817, .93, 2.23));
        signs.put("handbellsSwingUp", new Sign(0xe818, .52, 2.23));
        signs.put("handbellsSwingDown", new Sign(0xe819, .52, 2.23));
        signs.put("handbellsSwing", new Sign(0xe81a, 1.24, 2.29));
        signs.put("handbellsEcho1", new Sign(0xe81b, 1.32, 2.51));
        signs.put("handbellsEcho2", new Sign(0xe81c, .52, 2.16));
        signs.put("handbellsGyro", new Sign(0xe81d, 3.14, 3.13));
        signs.put("handbellsDamp3", new Sign(0xe81e, 2.57, 2.57));
        signs.put("handbellsBelltree", new Sign(0xe81f, 0, 2.13, 3.67, .01));
        signs.put("handbellsTableSingleBell", new Sign(0xe820, 2.93, 4.10));
        signs.put("handbellsTablePairBells", new Sign(0xe821, 3.12, 4.26));
    }

    static String musicXml(Element item, boolean lower) {
        return switch (item.getTagName()) {
            case "brass-bend" -> "brassBend";
            case "flip" -> "brassFlip";
            case "smear" -> "brassSmear";
            case "half-muted" -> "brassMuteHalfClosed";
            case "harmon-mute" -> closure(item, true);
            case "hole" -> closure(item, false);
            case "double-tongue" -> lower ? "doubleTongueBelow" : "doubleTongueAbove";
            case "triple-tongue" -> lower ? "tripleTongueBelow" : "tripleTongueAbove";
            case "heel" -> "keyboardPedalHeel1";
            case "toe" -> "keyboardPedalToe2";
            case "fingernails" -> "pluckedWithFingernails";
            case "golpe" -> "guitarGolpe";
            case "tap" -> "left".equals(item.getAttribute("hand")) ? "guitarLeftHandTapping" : "guitarRightHandTapping";
            case "handbell" -> switch (item.getTextContent().strip()) {
                case "belltree" -> "handbellsBelltree";
                case "damp" -> "handbellsDamp3";
                case "echo" -> "handbellsEcho1";
                case "gyro" -> "handbellsGyro";
                case "hand martellato" -> "handbellsHandMartellato";
                case "mallet lift" -> "handbellsMalletLft";
                case "mallet table" -> "handbellsMalletBellOnTable";
                case "martellato" -> "handbellsMartellato";
                case "martellato lift" -> "handbellsMartellatoLift";
                case "muted martellato" -> "handbellsMutedMartellato";
                case "pluck lift" -> "handbellsPluckLift";
                case "swing" -> "handbellsSwing";
                default -> "";
            };
            default -> "";
        };
    }

    private static String closure(Element item, boolean harmon) {
        for (Element closed : Xml.children(item, harmon ? "harmon-closed" : "hole-closed")) {
            String side = closed.getAttribute("location");
            return switch (closed.getTextContent().strip()) {
                case "yes" -> harmon ? "brassHarmonMuteClosed" : "windClosedHole";
                case "no" -> harmon ? "brassHarmonMuteStemOpen" : "windOpenHole";
                case "half" -> {
                    // The font has only left/right Harmon halves and right/bottom hole halves.
                    // Keep the half-open state for orientations without a dedicated sign.
                    if (harmon) yield side.equals("right") ? "brassHarmonMuteStemHalfRight" : "brassHarmonMuteStemHalfLeft";
                    yield switch (side) {
                        case "right" -> "windHalfClosedHole1";
                        case "bottom" -> "windHalfClosedHole2";
                        default -> "windHalfClosedHole3";
                    };
                }
                default -> "";
            };
        }
        return "";
    }
}

package org.scoreengraver;

import org.w3c.dom.Element;

/** Heads beyond a whole note and explicit display overrides for ordinary durations. */
public enum HeadType {
    AUTO, BREVE, LONGA, MAXIMA, WHOLE, HALF, FILLED;

    static HeadType duration(String type) {
        return switch (type) {
            case "breve" -> BREVE;
            case "long", "longa" -> LONGA;
            case "maxima" -> MAXIMA;
            default -> AUTO;
        };
    }

    int wholeNotes() {
        return switch (this) {
            case BREVE -> 2;
            case LONGA -> 4;
            case MAXIMA -> 8;
            default -> 1;
        };
    }

    boolean longStem() { return this == LONGA || this == MAXIMA; }

    int value(int rhythm) {
        return switch (this) {
            case AUTO -> rhythm;
            case BREVE, LONGA -> 0;
            case MAXIMA -> -1;
            case WHOLE -> 1;
            case HALF -> 2;
            case FILLED -> 4;
        };
    }

    static HeadType nativeScore(Element note, HeadType duration) {
        if (duration.longStem()) return duration;
        return switch (Xml.text(note, "headType")) {
            case "breve" -> BREVE;
            case "whole" -> WHOLE;
            case "half" -> HALF;
            case "quarter" -> FILLED;
            default -> duration;
        };
    }

    static HeadType musicXml(Element note, int rhythm, HeadType duration) {
        if (duration.longStem()) return duration;
        for (var node = note.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element head) || !head.getTagName().equals("notehead")) continue;
            HeadType explicit = Notehead.smuflType(head.getAttribute("smufl"));
            if (explicit != AUTO) return explicit;
            String filled = head.getAttribute("filled");
            if (filled.equals("yes") && rhythm <= 2) return FILLED;
            if (filled.equals("no") && rhythm > 2) return HALF;
            break;
        }
        return duration;
    }
}

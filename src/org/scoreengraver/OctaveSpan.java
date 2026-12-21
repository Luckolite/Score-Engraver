package org.scoreengraver;

import java.util.Map;

/** Identity and pitch scope of a source octave shift, independent of its printed style. */
public record OctaveSpan(String number, String voice, int octaves, boolean printed, Continuation continuation) {
    public OctaveSpan(String number, String voice, int octaves, boolean printed) {
        this(number, voice, octaves, printed, null);
    }

    /** Partial print-style overrides inherit any omitted attributes from the opening bracket. */
    public record Continuation(Integer color, Double dash, Double gap, Double glyphScale, Boolean printed) {
        static Continuation read(org.w3c.dom.Element direction, org.w3c.dom.Element item, boolean printed) {
            Boolean visibility = direction.hasAttribute("print-object") || item.hasAttribute("print-object") ? printed : null;
            return new Continuation(item.hasAttribute("color") ? NoteColors.color(item, NoteColors.BLACK) : null,
                    length(item, "dash-length"), length(item, "space-length"),
                    item.hasAttribute("font-size") ? MarkAppearance.fontScale(item, .8) : null, visibility);
        }

        private static Double length(org.w3c.dom.Element item, String attribute) {
            Double value = Xml.tenths(item, attribute);
            return value != null && value > 0 && Double.isFinite(value) ? value : null;
        }
    }
    public OctaveSpan {
        number = number.isBlank() ? "1" : number.strip();
        voice = voice.strip();
        if (octaves < -3 || octaves > 3) throw new IllegalArgumentException("Invalid octave displacement");
    }

    record Key(String number, String voice, SystemDirections.Route route) implements SystemDirections.RoutedKey<Key> {
        Key(String number, String voice) { this(number, voice, SystemDirections.Route.LOCAL); }
        @Override public Key local() { return new Key(number, voice); }
        @Override public int hashCode() {
            return route.system() ? java.util.Objects.hash(number, voice, route) : 31 * number.hashCode() + voice.hashCode();
        }
    }

    Key key() { return new Key(number, voice); }
    Key key(SystemDirections.Route route) { return new Key(number, voice, route); }

    boolean appliesTo(String candidate) { return voice.isEmpty() || voice.equals(candidate); }

    static OctaveSpan standard(Score.Mark mark, String value, boolean below) {
        int amount = mark != Score.Mark.OCTAVE ? 0 : value.startsWith("15") ? 2 : value.startsWith("22") ? 3 : 1;
        return new OctaveSpan("1", "", below ? amount : -amount, true);
    }

    /** Prefer an exact endpoint; an omitted voice can close a unique matching range. */
    static Key matching(Map<Key, ?> active, Key requested) {
        if (active.containsKey(requested)) return requested;
        if (!requested.voice.isEmpty()) {
            Key unscoped = new Key(requested.number, "", requested.route);
            return active.containsKey(unscoped) ? unscoped : null;
        }
        Key only = null;
        for (Key key : active.keySet()) {
            if (!key.number.equals(requested.number) || !key.route.equals(requested.route)) continue;
            if (only != null) return null;
            only = key;
        }
        return only;
    }
}

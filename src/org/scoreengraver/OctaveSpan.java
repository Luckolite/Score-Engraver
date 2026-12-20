package org.scoreengraver;

import java.util.Map;

/** Identity and pitch scope of a source octave shift, independent of its printed style. */
public record OctaveSpan(String number, String voice, int octaves, boolean printed) {
    public OctaveSpan {
        number = number.isBlank() ? "1" : number.strip();
        voice = voice.strip();
        if (octaves < -3 || octaves > 3) throw new IllegalArgumentException("Invalid octave displacement");
    }

    record Key(String number, String voice) {}

    Key key() { return new Key(number, voice); }

    boolean appliesTo(String candidate) { return voice.isEmpty() || voice.equals(candidate); }

    static OctaveSpan standard(Score.Mark mark, String value, boolean below) {
        int amount = mark == Score.Mark.OCTAVE_END ? 0 : value.startsWith("15") ? 2 : value.startsWith("22") ? 3 : 1;
        return new OctaveSpan("1", "", below ? amount : -amount, true);
    }

    /** Prefer an exact endpoint; an omitted voice can close a unique matching range. */
    static Key matching(Map<Key, ?> active, Key requested) {
        if (active.containsKey(requested)) return requested;
        if (!requested.voice.isEmpty()) {
            Key unscoped = new Key(requested.number, "");
            return active.containsKey(unscoped) ? unscoped : null;
        }
        Key only = null;
        for (Key key : active.keySet()) {
            if (!key.number.equals(requested.number)) continue;
            if (only != null) return null;
            only = key;
        }
        return only;
    }
}

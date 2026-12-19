package org.scoreengraver;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Compare musical content independently of XML order, chord order and voice numbering. */
public final class Compare {
    private record Sound(int staff, int bar, Time start, Time length, Integer step, double alter, int grace, Fret fret,
                         Notehead head, boolean unpitched) {}

    private static Map<Sound, Integer> sounds(Score score) {
        Map<Sound, Integer> counts = new HashMap<>();
        for (int i = 0; i < score.staves().size(); i++) {
            var staff = score.staves().get(i);
            for (int j = 0; j < staff.size(); j++) {
                for (Event event : staff.get(j).events()) {
                    Sound key = new Sound(i, j, event.onset(), event.duration(), event.step(),
                            event.alteration(), event.graceIndex(), staff.get(j).tab() ? event.style().fret() : null,
                            event.style().head(), event.style().unpitched());
                    counts.merge(key, 1, Integer::sum);
                }
            }
        }
        return counts;
    }

    private static void compareSignatures(Score expected, Score actual) {
        if (expected.staves().size() != actual.staves().size()) throw new AssertionError("Staff count");
        for (int i = 0; i < expected.staves().size(); i++) {
            var a = expected.staves().get(i);
            var b = actual.staves().get(i);
            if (a.size() != b.size()) throw new AssertionError("Measure count");
            for (int j = 0; j < a.size(); j++) {
                Bar x = a.get(j), y = b.get(j);
                if (x.lines() != y.lines()) throw new AssertionError("Staff line count");
                if (!tuplets(x).equals(tuplets(y)))
                    throw new AssertionError("Tuplet mismatch at staff " + i + ", measure " + j);
                if (!lyrics(x).equals(lyrics(y)))
                    throw new AssertionError("Lyric mismatch at staff " + i + ", measure " + j);
                if (!harmonies(x).equals(harmonies(y)))
                    throw new AssertionError("Chord symbols at staff " + i + ", measure " + j);
                if (!x.signatures().equals(y.signatures()) || x.tabLines() != y.tabLines())
                    throw new AssertionError("Signature mismatch at staff " + i + ", measure " + j);
            }
        }
    }

    private record Group(Time start, Time end, int actual, int normal, boolean continued, boolean continues) {}

    private static Map<Group, Integer> tuplets(Bar bar) {
        Map<Group, Integer> groups = new HashMap<>();
        for (Tuplet span : bar.tuplets())
            groups.merge(new Group(span.start(), span.end(), span.actual(), span.normal(),
                    span.continued(), span.continues()), 1, Integer::sum);
        return groups;
    }

    private record Syllable(Time onset, String verse, String text, boolean above, boolean hyphen) {}

    private static Map<Syllable, Integer> lyrics(Bar bar) {
        var result = new HashMap<Syllable, Integer>();
        for (var event : bar.events())
            for (var lyric : event.style().lyrics())
                if (!lyric.text().isEmpty()) result.merge(new Syllable(event.onset(), lyric.verse(),
                        lyric.text(), lyric.above(), lyric.hyphen()), 1, Integer::sum);
        return result;
    }

    private static java.util.List<Direction> harmonies(Bar bar) {
        return bar.directions().stream().filter(d -> d.mark() == Mark.HARMONY).toList();
    }

    public static void main(String[] paths) throws Exception {
        if (paths.length < 2) throw new IllegalArgumentException("Expected two or more paths");
        Score reference = ScoreFiles.read(Path.of(paths[0]));
        var expected = sounds(reference);
        for (int i = 1; i < paths.length; i++) {
            Score candidate = ScoreFiles.read(Path.of(paths[i]));
            compareSignatures(reference, candidate);
            if (!reference.groups().equals(candidate.groups())) throw new AssertionError("Staff groups");
            if (!reference.form().equals(candidate.form()))
                throw new AssertionError("Barlines, repeats or endings differ");
            var actual = sounds(candidate);
            if (!actual.equals(expected)) {
                expected.forEach((key, count) -> actual.merge(key, -count, Integer::sum));
                actual.values().removeIf(count -> count == 0);
                actual.entrySet().stream().limit(4).forEach(System.err::println);
                throw new AssertionError(actual.size() + " differing event keys for " + paths[i]);
            }
            System.out.printf("%s matches %d events%n", paths[i],
                    actual.values().stream().mapToInt(Integer::intValue).sum());
        }
    }
}

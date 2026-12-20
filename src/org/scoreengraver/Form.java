package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Boundary indices count completed measures. Ending spans are half-open. */
public record Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                   Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings,
                   Set<Integer> hiddenBarlines, BarlineStyle strokes) {
    public Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings,
                Set<Integer> hiddenBarlines) {
        this(rules, forwards, endings, multipleRests, doubleKeyWarnings, doubleMeterWarnings, hiddenBarlines,
                BarlineStyle.DEFAULT);
    }

    public Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings) {
        this(rules, forwards, endings, multipleRests, doubleKeyWarnings, doubleMeterWarnings, Set.of());
    }

    public Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                Map<Integer, Integer> multipleRests) {
        this(rules, forwards, endings, multipleRests, true, false);
    }

    public Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings) {
        this(rules, forwards, endings, Map.of());
    }

    public enum Rule { SINGLE, DOUBLE, FINAL, REVERSE, HEAVY, HEAVY_DOUBLE, BACKWARD, NONE }
    public record Ending(int first, int end, String label, boolean closed) {}

    public Form {
        java.util.Objects.requireNonNull(strokes);
        hiddenBarlines = Set.copyOf(hiddenBarlines);
        multipleRests = Map.copyOf(multipleRests);
        rules = Map.copyOf(rules);
        forwards = Set.copyOf(forwards);
        endings = List.copyOf(endings);
    }

    static Form plain(int count) {
        return new Form(Map.of(count, Rule.FINAL), Set.of(), List.of());
    }

    public Rule at(int boundary) {
        return rules.getOrDefault(boundary, Rule.SINGLE);
    }
}

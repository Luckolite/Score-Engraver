package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Boundary indices count completed measures. Ending spans are half-open. */
public record Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                   Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings,
                   Set<Integer> hiddenBarlines, BarlineStyle strokes, Map<Integer, Map<Integer, Rule>> staffRules,
                   MultiRestStyle restStyle) {
    public Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings,
                Set<Integer> hiddenBarlines, BarlineStyle strokes, Map<Integer, Map<Integer, Rule>> staffRules) {
        this(rules, forwards, endings, multipleRests, doubleKeyWarnings, doubleMeterWarnings, hiddenBarlines, strokes,
                staffRules, MultiRestStyle.DEFAULT);
    }

    public Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings,
                Set<Integer> hiddenBarlines, BarlineStyle strokes) {
        this(rules, forwards, endings, multipleRests, doubleKeyWarnings, doubleMeterWarnings, hiddenBarlines, strokes, Map.of());
    }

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

    public enum Rule {
        SINGLE, DOUBLE, FINAL, REVERSE, HEAVY, HEAVY_DOUBLE, BACKWARD, NONE, DASHED, DOTTED, SHORT, TICK;
        boolean light() { return this == SINGLE || this == DASHED || this == DOTTED || this == SHORT || this == TICK; }
    }
    public record Ending(int first, int end, String label, boolean closed, EndingStyle style) {
        public Ending(int first, int end, String label, boolean closed) {
            this(first, end, label, closed, EndingStyle.DEFAULT);
        }
    }

    public Form {
        java.util.Objects.requireNonNull(strokes);
        java.util.Objects.requireNonNull(restStyle);
        hiddenBarlines = Set.copyOf(hiddenBarlines);
        multipleRests = Map.copyOf(multipleRests);
        rules = Map.copyOf(rules);
        var overrides = new java.util.HashMap<Integer, Map<Integer, Rule>>();
        staffRules.forEach((boundary, parts) -> overrides.put(boundary, Map.copyOf(parts)));
        staffRules = Map.copyOf(overrides);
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

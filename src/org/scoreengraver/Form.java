package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Boundary indices count completed measures. Ending spans are half-open. */
public record Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                   Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings,
                   Set<Integer> hiddenBarlines, BarlineStyle strokes, Map<Integer, Map<Integer, Rule>> staffRules,
                   MultiRestStyle restStyle, Map<Integer, List<InlineRule>> inlineRules) {
    public Form(Map<Integer, Rule> rules, Set<Integer> forwards, List<Ending> endings,
                Map<Integer, Integer> multipleRests, boolean doubleKeyWarnings, boolean doubleMeterWarnings,
                Set<Integer> hiddenBarlines, BarlineStyle strokes, Map<Integer, Map<Integer, Rule>> staffRules,
                MultiRestStyle restStyle) {
        this(rules, forwards, endings, multipleRests, doubleKeyWarnings, doubleMeterWarnings, hiddenBarlines,
                strokes, staffRules, restStyle, Map.of());
    }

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
    /** A visible rule at a rhythmic position inside a measure. */
    public record InlineRule(int staff, Score.Time time, Rule rule, boolean forward, boolean backward) {
        public InlineRule(int staff, Score.Time time, Rule rule) { this(staff, time, rule, false, false); }
        public InlineRule {
            java.util.Objects.requireNonNull(time);
            java.util.Objects.requireNonNull(rule);
            if (staff < 0) throw new IllegalArgumentException("Invalid inline staff");
        }
        boolean repeat() { return forward || backward; }
        boolean sameRule(InlineRule other) {
            return other != null && rule == other.rule && forward == other.forward && backward == other.backward;
        }
    }

    public record EndingRoute(Set<Integer> local, boolean top, boolean authoredTop) {
        static final EndingRoute LEGACY = new EndingRoute(Set.of(), true, false);
        public EndingRoute { local = Set.copyOf(local); }

        static EndingRoute musicXml(String system, int staff) {
            return switch (system) {
                case "none" -> new EndingRoute(Set.of(staff), false, false);
                case "only-top" -> new EndingRoute(Set.of(), true, true);
                case "also-top" -> new EndingRoute(Set.of(staff), true, true);
                default -> LEGACY;
            };
        }

        EndingRoute merge(EndingRoute other) {
            var staves = new java.util.HashSet<>(local);
            staves.addAll(other.local);
            return new EndingRoute(staves, top || other.top, authoredTop || other.authoredTop);
        }

        boolean prints(int staff, int leading, int visibleTop) {
            return local.contains(staff) || top && staff == (authoredTop ? visibleTop : leading);
        }
    }

    public record Ending(int first, int end, String label, boolean closed, EndingStyle style, EndingRoute route) {
        public Ending(int first, int end, String label, boolean closed, EndingStyle style) {
            this(first, end, label, closed, style, EndingRoute.LEGACY);
        }
        public Ending(int first, int end, String label, boolean closed) {
            this(first, end, label, closed, EndingStyle.DEFAULT);
        }
        Ending withRoute(EndingRoute scope) { return new Ending(first, end, label, closed, style, scope); }
        boolean sameSpan(Ending other) {
            return first == other.first && end == other.end && closed == other.closed && label.equals(other.label);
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
        var inline = new java.util.HashMap<Integer, List<InlineRule>>();
        inlineRules.forEach((bar, marks) -> inline.put(bar, List.copyOf(marks)));
        inlineRules = Map.copyOf(inline);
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

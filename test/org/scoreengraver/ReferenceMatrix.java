package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Pairwise comparisons on the intersection of local reference manifests. */
public final class ReferenceMatrix {
    private static final List<String> SYMBOLS =
            List.of("Note", "SlurSegment", "TieSegment", "Dynamic", "HairpinSegment");
    private static final Map<String, String> TAGGED = Map.of(
            "Note", "NoteHead", "SlurSegment", "Slur", "TieSegment", "Tie",
            "Dynamic", "DynamicText", "HairpinSegment", "Hairpin");

    private record Manifest(String name, Map<Path, List<Path>> scores) {}

    private record Inventory(List<List<Integer>> pages, List<Integer> total) {
        static Inventory from(List<Map<String, Integer>> pages, boolean tagged) {
            var canonical = pages.stream().map(page -> SYMBOLS.stream()
                    .map(key -> page.getOrDefault(tagged ? TAGGED.get(key) : key, 0)).toList()).toList();
            var total = new ArrayList<Integer>();
            for (int i = 0; i < SYMBOLS.size(); i++) {
                int count = 0;
                for (var page : canonical) count += page.get(i);
                total.add(count);
            }
            return new Inventory(canonical, List.copyOf(total));
        }
    }

    private static final class Agreement {
        int strict, aggregate;
        void compare(Inventory a, Inventory b) {
            if (a.pages.equals(b.pages)) strict++;
            if (a.total.equals(b.total)) aggregate++;
        }
    }

    private static Manifest manifest(String value) throws Exception {
        int separator = value.indexOf('=');
        if (separator <= 0 || separator == value.length() - 1)
            throw new IllegalArgumentException("Reference argument must be name=manifest.tsv");
        var scores = new LinkedHashMap<Path, List<Path>>();
        for (String line : Files.readAllLines(Path.of(value.substring(separator + 1)))) {
            if (line.isBlank()) continue;
            String[] fields = line.split("\\t");
            if (fields.length < 2) throw new IllegalArgumentException("Missing reference pages");
            Path score = Path.of(fields[0]).toAbsolutePath().normalize();
            var pages = java.util.Arrays.stream(fields).skip(1).map(Path::of).toList();
            if (scores.putIfAbsent(score, pages) != null)
                throw new IllegalArgumentException("Duplicate score in reference manifest");
        }
        return new Manifest(value.substring(0, separator), scores);
    }

    private static Inventory reference(List<Path> paths) throws Exception {
        var pages = new ArrayList<Map<String, Integer>>();
        boolean tagged = false;
        for (Path path : paths) {
            var page = new TreeMap<String, Integer>();
            Reference.readPage(path, page);
            tagged |= page.containsKey("StaffSymbol");
            pages.add(page);
        }
        return Inventory.from(pages, tagged);
    }

    private static Inventory actual(Path input) throws Exception {
        Score score = ScoreFiles.read(input);
        var pages = new ArrayList<Map<String, Integer>>();
        for (var page : Layout.pages(score, score.paper())) {
            var counts = new TreeMap<String, Integer>();
            Reference.count(page.scene(), counts);
            pages.add(counts);
        }
        return Inventory.from(pages, false);
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("Expected at least two named reference manifests");
        var manifests = new ArrayList<Manifest>();
        var names = new ArrayList<>(List.of("Score Engraver"));
        for (String arg : args) {
            var manifest = manifest(arg);
            if (names.contains(manifest.name)) throw new IllegalArgumentException("Duplicate renderer name");
            manifests.add(manifest);
            names.add(manifest.name);
        }
        var common = new java.util.LinkedHashSet<>(manifests.get(0).scores.keySet());
        for (var manifest : manifests) common.retainAll(manifest.scores.keySet());
        if (common.isEmpty()) throw new IllegalArgumentException("No common scores");

        int n = names.size();
        int[] pageTotals = new int[n];
        var agreement = new Agreement[n][n];
        for (int a = 0; a < n; a++)
            for (int b = a + 1; b < n; b++) agreement[a][b] = new Agreement();

        for (Path input : common) {
            var inventories = new ArrayList<Inventory>();
            inventories.add(actual(input));
            for (var manifest : manifests) inventories.add(reference(manifest.scores.get(input)));
            for (int a = 0; a < n; a++) {
                pageTotals[a] += inventories.get(a).pages.size();
                for (int b = a + 1; b < n; b++)
                    agreement[a][b].compare(inventories.get(a), inventories.get(b));
            }
        }

        System.out.printf("%d common scores; five common symbol categories%n", common.size());
        for (int i = 0; i < n; i++) System.out.printf("%s: %d pages%n", names.get(i), pageTotals[i]);
        System.out.println("Pair | Equal per-page inventory | Equal aggregate inventory");
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                var result = agreement[a][b];
                System.out.printf(java.util.Locale.ROOT, "%s / %s | %d/%d (%.1f%%) | %d/%d (%.1f%%)%n",
                        names.get(a), names.get(b), result.strict, common.size(),
                        100.0 * result.strict / common.size(), result.aggregate, common.size(),
                        100.0 * result.aggregate / common.size());
            }
        }
    }
}

package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;

public final class Main {
    private Main() {}

    enum LastSystem {
        SOURCE, JUSTIFY, RAGGED;

        Score apply(Score score) {
            return switch (this) {
                case SOURCE -> score;
                case JUSTIFY -> score.withLastSystemFillLimit(0);
                case RAGGED -> score.withLastSystemFillLimit(1);
            };
        }
    }

    static Score applyStaves(Score score, String option) {
        return switch (option) {
            case "--staves=source" -> score;
            case "--staves=fit" -> score.withStaffVisibility(StaffVisibility.FIT);
            case "--staves=all" -> score.withStaffVisibility(StaffVisibility.ALL);
            case "--staves=hide-empty" -> score.withStaffVisibility(StaffVisibility.HIDE_EMPTY);
            case "--staves=keep-first" -> score.withStaffVisibility(StaffVisibility.KEEP_FIRST_SYSTEM);
            default -> throw new IllegalArgumentException("Unknown option " + option);
        };
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3)
            throw new IllegalArgumentException("input-score Bravura.otf output.svg|output.pdf [--pages] [--staff-mm=height|--fit-staff-mm=minimum] [--staves=source|all|hide-empty|keep-first|fit] [--reflow=source|pages|all] [--reset-stretch] [--turns=source|rests] [--fill=mode] [--last-system=source|justify|ragged]");
        boolean paged = false, resetStretch = false;
        Reflow reflow = Reflow.SOURCE;
        Pagination.Turns turns = Pagination.Turns.SOURCE;
        Double staffMm = null, minimumMm = null;
        String staves = "--staves=source";
        LastSystem ending = LastSystem.SOURCE;
        Pagination.Fill fill = Pagination.Fill.SOURCE;
        for (int i = 3; i < args.length; i++) {
            switch (args[i]) {
                case "--pages" -> paged = true;
                case "--reflow=source" -> reflow = Reflow.SOURCE;
                case "--reflow=pages" -> reflow = Reflow.PAGES;
                case "--reflow=all" -> reflow = Reflow.ALL;
                case "--reset-stretch" -> resetStretch = true;
                case "--turns=source" -> turns = Pagination.Turns.SOURCE;
                case "--turns=rests" -> turns = Pagination.Turns.RESTS;
                case "--last-system=source" -> ending = LastSystem.SOURCE;
                case "--last-system=justify" -> ending = LastSystem.JUSTIFY;
                case "--last-system=ragged" -> ending = LastSystem.RAGGED;
                case "--fill=source" -> fill = Pagination.Fill.SOURCE;
                case "--fill=balanced" -> fill = Pagination.Fill.BALANCED;
                case "--fill=justify" -> fill = Pagination.Fill.JUSTIFY;
                case "--fill=ragged" -> fill = Pagination.Fill.RAGGED;
                case "--fill=ragged-last" -> fill = Pagination.Fill.RAGGED_LAST;
                default -> {
                    if (args[i].startsWith("--staves=")) staves = args[i];
                    else if (args[i].startsWith("--staff-mm="))
                        staffMm = Double.parseDouble(args[i].substring("--staff-mm=".length()));
                    else if (args[i].startsWith("--fit-staff-mm="))
                        minimumMm = Double.parseDouble(args[i].substring("--fit-staff-mm=".length()));
                    else throw new IllegalArgumentException("Unknown option " + args[i]);
                }
            }
        }
        var input = applyStaves(ending.apply(ScoreFiles.read(Path.of(args[0]))), staves);
        var score = reflow.apply(input, resetStretch);
        byte[] font = Files.readAllBytes(Path.of(args[1]));
        boolean pdf = args[2].toLowerCase(java.util.Locale.ROOT).endsWith(".pdf");
        if (!paged && !pdf && score.visibility() == StaffVisibility.FIT)
            throw new IllegalArgumentException("Fitting empty staves requires PDF output or --pages");
        if (!paged && !pdf && turns != Pagination.Turns.SOURCE)
            throw new IllegalArgumentException("Page turns require PDF output or --pages");
        if (!paged && !pdf && fill != Pagination.Fill.SOURCE)
            throw new IllegalArgumentException("Page fill requires PDF output or --pages");
        if (paged || pdf) {
            Paper paper = staffMm == null ? score.paper() : score.paper().withStaffHeightMm(staffMm);
            if (minimumMm != null && staffMm != null)
                throw new IllegalArgumentException("Choose either fixed or fitted staff height");
            var print = minimumMm == null ? new StaffFit(paper, Layout.pages(score, paper, fill, turns))
                    : StaffFit.fit(score, paper, minimumMm, fill, turns);
            paper = print.paper();
            var pages = print.pages();
            if (minimumMm != null) System.out.printf(java.util.Locale.ROOT, "Staff height %.3f mm%n", paper.spaceMm() * 4);
            if (pdf) {
                Files.write(Path.of(args[2]), Pdf.render(pages, font, paper.spaceMm()));
            } else {
                String base = args[2].replaceFirst("(?i)[.]svg$", "");
                for (int i = 0; i < pages.size(); i++) {
                    String svg = Svg.render(pages.get(i).scene(), font, paper.spaceMm());
                    Files.writeString(Path.of(base + "-" + (i + 1) + ".svg"), svg);
                }
            }
            System.out.printf("%d pages%n", pages.size());
            return;
        }
        if (staffMm != null || minimumMm != null) throw new IllegalArgumentException("Staff size requires PDF output or --pages");
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        Files.writeString(Path.of(args[2]), Svg.render(scene, font));
        System.out.printf("%d staves, %d measures, %d anchors%n",
                score.staves().size(), score.staves().get(0).size(), scene.anchors().size());
    }
}

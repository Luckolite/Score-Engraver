package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import static org.scoreengraver.Scene.*;

/** Native frames follow their music through line fitting, page turns and margin changes. */
final class FrameTest {
    private static final String BAR = "<Measure><voice><Rest><durationType>measure</durationType></Rest></voice>%s</Measure>";

    private static Score read(Path file, String content) throws Exception {
        Files.writeString(file, "<museScore><Score><Staff id='1'>" + content + "</Staff></Score></museScore>");
        return ScoreFiles.read(file);
    }

    private static Caption caption(Scene scene, String text) {
        var found = scene.ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.text().equals(text)).toList();
        if (found.size() != 1) throw new AssertionError("Expected one frame caption " + text);
        return found.get(0);
    }

    static void run(Path file) throws Exception {
        String opening = "<VBox><height>10</height><Text><style>title</style><text>Prelude</text></Text></VBox>";
        String fixed = "<VBox><height>6</height><boxAutoSize>0</boxAutoSize>"
                + "<Text><style>subtitle</style><text>Finale</text></Text></VBox>";
        String bar = BAR.formatted("");
        var score = read(file, opening + bar + fixed + bar);
        var paper = new Paper(100, 150, 5, 5, 5, 5, 2);
        var scene = Layout.pages(score, paper).get(0).scene();
        var first = scene.anchors().get(0);
        var last = scene.anchors().get(1);
        if (score.credits().size() != 1 || first.top() != 22 || last.top() - first.top() != 24
                || caption(scene, "Prelude").y() >= first.top() || caption(scene, "Finale").y() <= first.top() + 4
                || caption(scene, "Finale").y() >= last.top())
            throw new AssertionError("Frame spacing and caption placement");

        String margins = "<leftMargin>12</leftMargin><rightMargin>4</rightMargin><topMargin>2</topMargin>";
        String inset = fixed.replace("<Text>", margins + "<Text>");
        var shifted = Layout.pages(read(file, opening + bar + inset + bar), paper).get(0).scene();
        var a = caption(scene, "Finale");
        var b = caption(shifted, "Finale");
        if (Math.abs(b.x() - a.x() - 2) > 1e-6 || Math.abs(b.y() - a.y() - 1) > 1e-6)
            throw new AssertionError("Frame margins must stay in millimetres");

        String page = BAR.formatted("<LayoutBreak><subtype>page</subtype></LayoutBreak>");
        String words = "<TBox><Text><style>frame</style><text>Quietly</text></Text></TBox>";
        String tail = words.replace("Quietly", "End");
        var book = read(file, opening + page + fixed + words + bar + tail);
        var pages = Layout.pages(book, paper);
        var end = pages.get(1).scene();
        double staff = end.anchors().get(0).top();
        if (pages.size() != 2 || pages.get(1).first() != 1
                || !(caption(end, "Finale").y() < caption(end, "Quietly").y()
                && caption(end, "Quietly").y() < staff && caption(end, "End").y() > staff + 4))
            throw new AssertionError("Section, page and trailing frame order");

        // A large cached height for auto-sized text must not create an empty page.
        var inflated = read(file, opening.replace(">10<", ">300<") + bar + fixed + bar);
        var compact = Layout.pages(inflated, paper);
        if (compact.size() != 1 || compact.get(0).end() != 2
                || compact.get(0).scene().anchors().get(0).top() >= 30)
            throw new AssertionError("Auto-sized frame forced a page turn");
        var blank = read(file, "<VBox><height>20</height></VBox>" + bar);
        if (Layout.pages(blank, paper).get(0).scene().anchors().get(0).top() < 25)
            throw new AssertionError("Missing blank frame space");

        String hidden = fixed.replace("<VBox>", "<VBox><visible>0</visible>");
        var plain = read(file, bar + hidden + bar);
        if (!plain.systemLayout().frames().isEmpty() || Layout.prepare(plain, paper).boxes().size() != 1)
            throw new AssertionError("Hidden frame created a break");
        independentPages(file, paper);
        legacySpacing(file, paper);
        modernSpacing(file, paper);
    }

    private static void legacySpacing(Path file, Paper paper) throws Exception {
        String title = "<VBox><height>10</height><Text><style>Title</style><text>Legacy title</text></Text></VBox>";
        String measure = "<Measure><Chord><durationType>whole</durationType><Note><pitch>60</pitch></Note></Chord></Measure>";
        String template = "<museScore version='2.06'><Score><Style><frameSystemDistance>%s</frameSystemDistance></Style>"
                + "<Staff id='1'>%s" + measure + "</Staff></Score></museScore>";
        for (int gap : new int[]{3, 7, 12}) {
            Files.writeString(file, template.formatted(gap, title));
            var page = Layout.pages(ScoreFiles.read(file), paper).get(0).scene();
            double expected = paper.top() + 10 + 2 * gap;
            if (Math.abs(page.anchors().get(0).top() - expected) > 1e-6)
                throw new AssertionError("Legacy frame requires independent top and bottom gaps");
            double baseline = caption(page, "Legacy title").y();
            if (baseline < paper.top() || baseline > paper.top() + 5)
                throw new AssertionError("Legacy title should keep its page-top position as the staff moves down");
        }
        String two = "<VBox><height>5</height></VBox>" + title;
        Files.writeString(file, template.formatted(7, two));
        var page = Layout.pages(ScoreFiles.read(file), paper).get(0).scene();
        if (Math.abs(page.anchors().get(0).top() - paper.top() - 43) > 1e-6)
            throw new AssertionError("Adjacent legacy frames retain both authored gaps");
    }

    private static void modernSpacing(Path file, Paper paper) throws Exception {
        String template = "<museScore version='%s'><Score><Style><frameSystemDistance>%s</frameSystemDistance></Style>"
                + "<Staff id='1'>%s" + BAR.formatted("") + "</Staff></Score></museScore>";
        String auto = "<VBox><height>5</height><topGap>4</topGap></VBox>";
        String fixed = "<VBox><height>5</height><boxAutoSize>0</boxAutoSize></VBox>";
        String pair = fixed + fixed.replace(">5<", ">10<");
        for (String version : new String[]{"3.02", "4.70"}) {
            for (int gap : new int[]{3, 7, 12}) {
                Files.writeString(file, template.formatted(version, gap, auto));
                double top = Layout.pages(ScoreFiles.read(file), paper).get(0).scene().anchors().get(0).top();
                if (Math.abs(top - paper.top() - 10 - gap) > 1e-6)
                    throw new AssertionError("Modern empty auto-sized frame and authored system gap");
                Files.writeString(file, template.formatted(version, gap, fixed));
                top = Layout.pages(ScoreFiles.read(file), paper).get(0).scene().anchors().get(0).top();
                if (Math.abs(top - paper.top() - 5 - gap) > 1e-6)
                    throw new AssertionError("Modern fixed frame keeps its actual height");
            }
            Files.writeString(file, template.formatted(version, 7, pair));
            double top = Layout.pages(ScoreFiles.read(file), paper).get(0).scene().anchors().get(0).top();
            double expected = paper.top() + 15 + (version.startsWith("3.") ? 21 : 14);
            if (Math.abs(top - expected) > 1e-6)
                throw new AssertionError("Native frame adjacency follows its version-specific gap model");
        }
    }

    private static void independentPages(Path file, Paper paper) throws Exception {
        String frame = "<VBox><height>10</height><Text><style>title</style><text>%s</text></Text>%s</VBox>";
        String turn = "<LayoutBreak><subtype>page</subtype></LayoutBreak>";
        String content = frame.formatted("Cover", turn) + BAR.formatted("")
                + frame.formatted("Interlude", turn) + frame.formatted("Second music", "")
                + BAR.formatted(turn) + frame.formatted("Back cover", "");
        var score = read(file, content);
        var pages = Layout.pages(score, paper);
        if (pages.size() != 4 || pages.get(0).first() != pages.get(0).end()
                || pages.get(3).first() != pages.get(3).end())
            throw new AssertionError("Independent cover and back pages");
        if (!pages.get(0).scene().anchors().isEmpty() || !pages.get(3).scene().anchors().isEmpty()
                || pages.get(1).scene().anchors().size() != 1 || pages.get(2).scene().anchors().size() != 1)
            throw new AssertionError("Frame pages contain music at the wrong boundary");
        var continuous = Layout.engrave(score, paper.width());
        String[] titles = {"Cover", "Interlude", "Second music", "Back cover"};
        for (int i = 0; i < titles.length; i++) {
            Caption label = caption(pages.get(i).scene(), titles[i]);
            if (label.y() < paper.top() || label.y() > paper.height() - paper.bottom())
                throw new AssertionError("Frame outside printable area");
            caption(continuous, titles[i]);
        }
    }
}

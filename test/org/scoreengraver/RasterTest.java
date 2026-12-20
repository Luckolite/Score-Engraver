package org.scoreengraver;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.scoreengraver.TestScores.check;

final class RasterTest {
    private RasterTest() {}

    static RasterAsset sample() throws java.io.IOException {
        var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffff0000);
        image.setRGB(1, 0, 0xff00ff00);
        image.setRGB(0, 1, 0x800000ff);
        image.setRGB(1, 1, 0xffffffff);
        var bytes = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", bytes);
        return RasterAsset.read(bytes.toByteArray());
    }

    private static String score(String path) {
        return """
                <score-partwise version="4.0"><part-list><score-part id="P1"><part-name>Study</part-name></score-part></part-list>
                <part id="P1"><measure number="1"><direction placement="above"><direction-type>
                <image source="%s" type="image/png" width="24" height="36" halign="center"/>
                </direction-type></direction><note><pitch><step>G</step><octave>4</octave></pitch>
                <duration>1</duration><type>quarter</type></note></measure></part></score-partwise>
                """.formatted(path);
    }

    private static Scene.Raster render(Path score) throws Exception {
        var input = ScoreFiles.read(score);
        var pages = Layout.pages(input, input.paper());
        check(pages.size() == 1, "Image direction page count");
        return Scene.leaves(pages.get(0).scene().ink()).filter(Scene.Raster.class::isInstance)
                .map(Scene.Raster.class::cast).findFirst().orElseThrow();
    }

    static void run(Path file) throws Exception {
        RasterAsset asset = sample();
        check(asset.width() == 2 && asset.height() == 2 && asset.mime().equals("image/png"), "PNG header");
        try {
            RasterAsset.read(java.util.Arrays.copyOf(asset.bytes(), 33));
            throw new AssertionError("Truncated PNG accepted");
        } catch (IllegalArgumentException expected) { /* No image data or end chunk. */ }

        var jpeg = new BufferedImage(3, 5, BufferedImage.TYPE_INT_RGB);
        var jpegBytes = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(jpeg, "jpeg", jpegBytes);
        var jpg = RasterAsset.read(jpegBytes.toByteArray());
        check(jpg.width() == 3 && jpg.height() == 5 && jpg.mime().equals("image/jpeg"), "JPEG header");
        String inline = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(asset.bytes());
        check(asset.equals(RasterSources.NONE.read(inline)), "Inline image resolution");
        var image = Files.createTempFile(file.getParent(), "engraver-picture-", ".png");
        try {
            Files.write(image, asset.bytes());
            Files.writeString(file, score(image.getFileName().toString()));
            var raster = render(file);
            check(raster.asset().equals(asset) && Math.abs(raster.width() - 2.4) < 1e-7
                    && Math.abs(raster.height() - 3.6) < 1e-7, "Authored image dimensions");
            String svg = Svg.render(new Scene(20, 20, List.of(raster), List.of()), new byte[0]);
            check(svg.contains("data:image/png;base64,"), "SVG embeds image");
            Files.writeString(file, """
                    <score-partwise><credit page="2"><credit-image source="%s" type="image/png"
                    default-x="200" default-y="1000" width="20" height="20"/></credit>
                    <part><measure><note><rest/><duration>1</duration><type>quarter</type></note></measure>
                    <measure><print new-page="yes"/><note><rest/><duration>1</duration><type>quarter</type></note></measure>
                    </part></score-partwise>
                    """.formatted(inline));
            var creditScore = ScoreFiles.read(file);
            var creditPages = Layout.pages(creditScore, creditScore.paper());
            check(creditPages.size() == 2 && creditPages.get(0).scene().ink().stream()
                    .noneMatch(Scene.Raster.class::isInstance), "Credit image page selection");
            var credit = creditPages.get(1).scene().ink().stream().filter(Scene.Raster.class::isInstance)
                    .map(Scene.Raster.class::cast).findFirst().orElseThrow();
            check(credit.pageCredit() && Math.abs(credit.x() - 20) < 1e-7
                    && Math.abs(credit.y() - creditScore.paper().height() + 100) < 1e-7,
                    "Credit uses page origin");
            check(Regression.verifyPages(creditScore) == 2, "Credit image page checks");

            try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
                member(zip, "META-INF/container.xml", """
                        <container><rootfiles><rootfile full-path="score.musicxml"/></rootfiles></container>
                        """.getBytes(StandardCharsets.UTF_8));
                member(zip, "score.musicxml", score("Pictures/swatch.png").getBytes(StandardCharsets.UTF_8));
                member(zip, "Pictures/swatch.png", asset.bytes());
            }
            check(render(file).asset().equals(asset), "Archive image resolution");

            try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
                member(zip, "META-INF/container.xml",
                        "<container><rootfiles><rootfile full-path='score.mscx'/></rootfiles></container>"
                                .getBytes(StandardCharsets.UTF_8));
                member(zip, "score.mscx", """
                        <museScore><Score><Staff id="1">
                        <VBox><height>10</height><Image><path>swatch.png</path><size w="4" h="4"/>
                        <sizeIsSpatium>1</sizeIsSpatium></Image><LayoutBreak><subtype>page</subtype></LayoutBreak></VBox>
                        <Measure><voice><Image><path>Pictures/swatch.png</path><size w="2" h="2"/>
                        <sizeIsSpatium>1</sizeIsSpatium></Image><Chord><durationType>whole</durationType>
                        <Note><pitch>67</pitch></Note></Chord></voice></Measure>
                        </Staff></Score></museScore>
                        """.getBytes(StandardCharsets.UTF_8));
                member(zip, "Pictures/swatch.png", asset.bytes());
            }
            var nativeScore = ScoreFiles.read(file);
            var pages = Layout.pages(nativeScore, nativeScore.paper());
            check(pages.size() == 2 && pages.get(0).scene().anchors().isEmpty()
                    && pages.get(1).scene().anchors().size() == 1, "Native image-only frame page");
            for (var page : pages) check(Scene.leaves(page.scene().ink()).filter(Scene.Raster.class::isInstance)
                    .map(Scene.Raster.class::cast).filter(r -> r.asset().equals(asset)).count() == 1,
                    "Native frame and timed image assets");

            Path nested = Files.createTempDirectory(file.getParent(), "engraver-image-scope-");
            Path nestedScore = nested.resolve("score.musicxml");
            try {
                Files.writeString(nestedScore, score("../" + image.getFileName()));
                var rejected = ScoreFiles.read(nestedScore);
                check(Scene.leaves(Layout.pages(rejected, rejected.paper()).get(0).scene().ink())
                        .noneMatch(Scene.Raster.class::isInstance), "Reject existing assets outside score directory");
            } finally {
                Files.deleteIfExists(nestedScore);
                Files.deleteIfExists(nested);
            }
        } finally {
            Files.deleteIfExists(image);
        }
    }

    private static void member(ZipOutputStream zip, String name, byte[] bytes) throws java.io.IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }
}

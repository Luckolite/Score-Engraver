package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Image dimensions in staff spaces, as authored by the score. */
public record RasterMark(RasterAsset asset, double width, double height) {
    public RasterMark {
        if (asset == null || !Double.isFinite(width + height) || width <= 0 || height <= 0)
            throw new IllegalArgumentException("Invalid image size");
    }

    static RasterMark nativeItem(Element item, RasterSources.Resolver resolver, Paper paper) {
        if (text(item, "visible").equals("0")) return null;
        String path = text(item, "path");
        if (path.isBlank()) path = text(item, "storePath");
        RasterAsset asset = resolver.read(path);
        if (asset == null) return null;
        double unit = number(item, "sizeIsSpatium", 1) == 0 ? 1 / paper.spaceMm() : 1;
        Double width = null, height = null;
        for (var size : children(item, "size")) {
            if (size.hasAttribute("w")) width = Double.parseDouble(size.getAttribute("w")) * unit;
            if (size.hasAttribute("h")) height = Double.parseDouble(size.getAttribute("h")) * unit;
        }
        return sized(asset, width, height);
    }

    static RasterMark musicXml(Element element, RasterSources.Resolver resolver) {
        RasterAsset asset = resolver.read(element.getAttribute("source"));
        if (asset == null) return null;
        return sized(asset, tenths(element, "width"), tenths(element, "height"));
    }

    private static RasterMark sized(RasterAsset asset, Double width, Double height) {
        double ratio = (double) asset.width() / asset.height();
        if (width == null && height == null) height = 4.0;
        if (width == null) width = height * ratio;
        if (height == null) height = width / ratio;
        return width > 0 && height > 0 ? new RasterMark(asset, width, height) : null;
    }
}

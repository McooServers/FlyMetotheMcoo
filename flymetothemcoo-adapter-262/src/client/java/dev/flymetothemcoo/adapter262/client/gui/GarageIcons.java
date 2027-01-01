package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.IconKey;
import dev.hiore.components.IconRegistry;
import dev.hiore.components.SvgDocument;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Crisp 24×24 vector SVG icon set registered with HiOre 2.0's anti-aliased {@link IconRegistry}.
 *
 * <p>All icons use {@code currentColor} so callers can tint them dynamically across active,
 * hover, muted and telemetry states without shipping raster duplicates.</p>
 */
final class GarageIcons {
    static final IconKey SHOWROOM = key("showroom");
    static final IconKey CATALOG = key("catalog");
    static final IconKey SETTINGS = key("settings");
    static final IconKey ABOUT = key("about");
    static final IconKey STAR_EMPTY = key("star_empty");
    static final IconKey STAR_FILLED = key("star_filled");
    static final IconKey TUNING = key("tuning");
    static final IconKey APPEARANCE = key("appearance");
    static final IconKey MAINTENANCE = key("maintenance");
    static final IconKey STATS = key("stats");
    static final IconKey SUMMON = key("summon");
    static final IconKey STORE = key("store");
    static final IconKey SEARCH = key("search");
    static final IconKey LOCK = key("lock");
    static final IconKey TRANSFER = key("transfer");

    private static final String SVG_OPEN =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" "
                    + "fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.8\" "
                    + "stroke-linecap=\"round\" stroke-linejoin=\"round\">";
    private static final String SVG_CLOSE = "</svg>";

    private static final Map<IconKey, String> SOURCES = buildSources();
    private static final List<IconKey> ALL_KEYS = List.copyOf(SOURCES.keySet());
    private static final Rect2f SCRATCH = new Rect2f();
    private static volatile boolean registered;

    private GarageIcons() {
    }

    private static IconKey key(String name) {
        return IconKey.of("flymetothemcoo:svg/icon_" + name);
    }

    private static Map<IconKey, String> buildSources() {
        Map<IconKey, String> map = new LinkedHashMap<>();
        map.put(SHOWROOM, svg("<path d=\"M3 10.5L12 4l9 6.5\"/>"
                + "<path d=\"M5 10v9h14v-9\"/>"
                + "<path d=\"M9 19v-5h6v5\"/>"));
        map.put(CATALOG, svg("<rect x=\"3\" y=\"4\" width=\"7.5\" height=\"7\" rx=\"1.5\"/>"
                + "<rect x=\"13.5\" y=\"4\" width=\"7.5\" height=\"7\" rx=\"1.5\"/>"
                + "<rect x=\"3\" y=\"13.5\" width=\"7.5\" height=\"7\" rx=\"1.5\"/>"
                + "<rect x=\"13.5\" y=\"13.5\" width=\"7.5\" height=\"7\" rx=\"1.5\"/>"));
        map.put(SETTINGS, svg("<circle cx=\"12\" cy=\"12\" r=\"3.2\"/>"
                + "<path d=\"M12 2.8v2.4M12 18.8v2.4M2.8 12h2.4M18.8 12h2.4"
                + "M5.5 5.5l1.7 1.7M16.8 16.8l1.7 1.7M18.5 5.5l-1.7 1.7M7.2 16.8l-1.7 1.7\"/>"));
        map.put(ABOUT, svg("<circle cx=\"12\" cy=\"12\" r=\"9\"/>"
                + "<line x1=\"12\" y1=\"11\" x2=\"12\" y2=\"16.2\"/>"
                + "<circle cx=\"12\" cy=\"7.8\" r=\"0.9\" fill=\"currentColor\" stroke=\"none\"/>"));
        map.put(STAR_EMPTY, svg("<polygon points=\"12,3 14.8,8.7 21,9.6 16.5,14 17.6,20.2 "
                + "12,17.2 6.4,20.2 7.5,14 3,9.6 9.2,8.7\"/>"));
        map.put(STAR_FILLED, "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" "
                + "fill=\"currentColor\" stroke=\"currentColor\" stroke-width=\"1.2\" "
                + "stroke-linejoin=\"round\">"
                + "<polygon points=\"12,3 14.8,8.7 21,9.6 16.5,14 17.6,20.2 "
                + "12,17.2 6.4,20.2 7.5,14 3,9.6 9.2,8.7\"/></svg>");
        map.put(TUNING, svg("<line x1=\"4\" y1=\"7\" x2=\"20\" y2=\"7\"/>"
                + "<line x1=\"4\" y1=\"12\" x2=\"20\" y2=\"12\"/>"
                + "<line x1=\"4\" y1=\"17\" x2=\"20\" y2=\"17\"/>"
                + "<circle cx=\"9\" cy=\"7\" r=\"2.1\" fill=\"currentColor\" stroke=\"none\"/>"
                + "<circle cx=\"15\" cy=\"12\" r=\"2.1\" fill=\"currentColor\" stroke=\"none\"/>"
                + "<circle cx=\"11\" cy=\"17\" r=\"2.1\" fill=\"currentColor\" stroke=\"none\"/>"));
        map.put(APPEARANCE, svg("<path d=\"M12 3a9 9 0 1 0 0 18h1.5a2.2 2.2 0 0 0 1.8-3.5"
                + "c-.5-.7-.4-1.7.3-2.2a2.2 2.2 0 0 1 1.3-.4H19a2 2 0 0 0 2-2A9 9 0 0 0 12 3z\"/>"
                + "<circle cx=\"7.8\" cy=\"11\" r=\"1.1\" fill=\"currentColor\" stroke=\"none\"/>"
                + "<circle cx=\"10.8\" cy=\"7.8\" r=\"1.1\" fill=\"currentColor\" stroke=\"none\"/>"
                + "<circle cx=\"15\" cy=\"8.2\" r=\"1.1\" fill=\"currentColor\" stroke=\"none\"/>"));
        map.put(MAINTENANCE, "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" "
                + "fill=\"currentColor\">"
                + "<path d=\"M21.4 6.1a5.3 5.3 0 0 1-6.9 6.6l-7.2 7.2a2.2 2.2 0 1 1-3.1-3.1l7.2-7.2"
                + "a5.3 5.3 0 0 1 6.6-6.9L15 5.7l3.3 3.3 3.1-2.9z\"/></svg>");
        map.put(STATS, svg("<polyline points=\"3,16 8,10.5 12.5,14 20.5,6\"/>"
                + "<polyline points=\"15.5,6 20.5,6 20.5,11\"/>"
                + "<line x1=\"3\" y1=\"20\" x2=\"21\" y2=\"20\"/>"));
        map.put(SUMMON, svg("<polygon points=\"13,2.5 5,13 11.5,13 10.5,21.5 19,11 12.5,11\"/>"));
        map.put(STORE, svg("<path d=\"M4 13v5a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-5\"/>"
                + "<line x1=\"12\" y1=\"4\" x2=\"12\" y2=\"14\"/>"
                + "<polyline points=\"7.5,9.5 12,14 16.5,9.5\"/>"));
        map.put(SEARCH, svg("<circle cx=\"11\" cy=\"11\" r=\"6.5\"/>"
                + "<line x1=\"15.8\" y1=\"15.8\" x2=\"20.5\" y2=\"20.5\"/>"));
        map.put(LOCK, svg("<rect x=\"5\" y=\"11\" width=\"14\" height=\"9.5\" rx=\"2\"/>"
                + "<path d=\"M8 11V8a4 4 0 0 1 8 0v3\"/>"
                + "<circle cx=\"12\" cy=\"15.8\" r=\"1\" fill=\"currentColor\" stroke=\"none\"/>"));
        map.put(TRANSFER, svg("<polyline points=\"7,5 3.5,8.5 7,12\"/>"
                + "<line x1=\"3.5\" y1=\"8.5\" x2=\"19.5\" y2=\"8.5\"/>"
                + "<polyline points=\"17,12 20.5,15.5 17,19\"/>"
                + "<line x1=\"4.5\" y1=\"15.5\" x2=\"20.5\" y2=\"15.5\"/>"));
        return map;
    }

    private static String svg(String body) {
        return SVG_OPEN + body + SVG_CLOSE;
    }

    static void ensureRegistered() {
        if (!registered) {
            for (Map.Entry<IconKey, String> entry : SOURCES.entrySet()) {
                IconRegistry.registerSvg(entry.getKey(), entry.getValue());
            }
            registered = true;
        }
    }

    static List<IconKey> allKeys() {
        return ALL_KEYS;
    }

    static SvgDocument document(IconKey key) {
        ensureRegistered();
        return IconRegistry.getSvg(key);
    }

    static void draw(IRenderContext ctx, IconKey key, float x, float y, float size, int argb) {
        if (ctx == null || key == null || size <= 0f) {
            return;
        }
        SvgDocument doc = document(key);
        if (doc == null) {
            return;
        }
        SCRATCH.set(x, y, size, size);
        ctx.submitSvg(doc, SCRATCH, argb);
    }
}

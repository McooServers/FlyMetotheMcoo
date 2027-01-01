package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.IconKey;
import dev.hiore.components.IconRegistry;
import dev.hiore.components.SvgDocument;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;

/**
 * Official Fly Me to the Mcoo "Moonlight" vector logo registered with HiOre 2.0's native
 * anti-aliased SVG pipeline so it renders at crisp physical resolution in the title bar,
 * About page and HiOre cross-mod switcher.
 */
public final class GarageBrandLogo {
    public static final IconKey ICON_KEY = IconKey.of("flymetothemcoo:svg/logo_moonlight");

    private static final String SVG_SOURCE =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1024\" height=\"1024\" viewBox=\"0 0 1024 1024\">"
                    + "<title>Fly Me to the Mcoo — Moonlight</title>"
                    + "<path id=\"moon\" fill=\"#FFFDF7\" d=\"M773.609 288.625 L538.903 712 L232.115 712 "
                    + "C285.814 787.854 371.543 839.913 463.614 852.58 C555.3 866.015 651.844 840.094 "
                    + "724.471 782.541 C797.598 725.625 845.664 637.977 854.344 545.718 C863.803 453.765 "
                    + "833.939 358.661 773.609 288.625 Z M192.669 639.921 C248.882 622.505 302.982 598.37 "
                    + "353.639 568.433 C401.955 539.945 447.121 506.302 489.269 469.341 C570.992 397.781 "
                    + "641.002 314.284 709.616 230.427 C649.359 187.931 575.143 165.733 501.448 168.162 "
                    + "C427.907 170.253 355.35 196.844 297.873 242.768 C240.19 288.433 197.95 353.143 "
                    + "179.36 424.326 C160.524 495.15 165.265 571.952 192.669 639.921 Z\"/>"
                    + "<path fill=\"#BBCFE5\" d=\"M232.115 712 C288.227 791.362 379.466 844.494 476.182 854.13 "
                    + "C572.764 864.73 672.993 831.675 744.32 765.699 C686.169 789.863 621.351 797.647 "
                    + "559.132 787.937 C497.499 778.494 438.612 751.941 390.731 712 L232.115 712 Z "
                    + "M192.669 639.921 C229.71 628.426 265.859 614.06 300.685 596.992 C269.156 532.331 "
                    + "258.648 457.701 271.094 386.847 C283.27 315.797 318.427 248.943 370.067 198.646 "
                    + "C289.917 234.587 224.903 302.587 192.594 384.267 C159.833 465.317 159.86 558.891 "
                    + "192.669 639.921 Z\"/>"
                    + "<circle cx=\"371\" cy=\"381\" r=\"59\" fill=\"#D2DCE7\"/>"
                    + "<circle cx=\"469\" cy=\"303\" r=\"26\" fill=\"#D2DCE7\"/>"
                    + "<path id=\"alioth-upper-wing\" fill=\"#38BDF8\" "
                    + "d=\"M126 685 C486 610 656 325 834 124 L523 685 Z\"/>"
                    + "</svg>";

    private static volatile boolean registered;
    private static final Rect2f SCRATCH = new Rect2f();

    private GarageBrandLogo() {
    }

    /** Ensures the SVG logo is registered with HiOre's {@link IconRegistry} (idempotent). */
    public static IconKey ensureRegistered() {
        if (!registered) {
            IconRegistry.registerSvg(ICON_KEY, SVG_SOURCE);
            registered = true;
        }
        return ICON_KEY;
    }

    /** Returns the parsed HiOre {@link SvgDocument} for rendering or unit-test validation. */
    public static SvgDocument document() {
        ensureRegistered();
        return IconRegistry.getSvg(ICON_KEY);
    }

    /** Draws the full-colour vector logo into the square {@code (x, y, size, size)} rect. */
    public static void draw(IRenderContext ctx, float x, float y, float size) {
        if (ctx == null || size <= 0f) {
            return;
        }
        SvgDocument doc = document();
        if (doc == null) {
            return;
        }
        SCRATCH.set(x, y, size, size);
        ctx.submitSvg(doc, SCRATCH, -1);
    }
}

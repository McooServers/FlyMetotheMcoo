package dev.flymetothemcoo.core.appearance;

import java.util.List;

/**
 * The sixteen vanilla Minecraft dye colors in canonical dye order.
 *
 * <p>GUI code can render the palette directly; world rendering only consumes raw RGB. Keeping the
 * palette in {@code core} means the Step 2 advanced customization screen needs no Minecraft
 * color constants of its own.</p>
 */
public final class VanillaDyePalette {
    public static final DyeColor WHITE = new DyeColor("white", 0xF9FFFE, "color.minecraft.white");
    public static final DyeColor LIGHT_GRAY =
            new DyeColor("light_gray", 0x9D9D97, "color.minecraft.light_gray");
    public static final DyeColor GRAY = new DyeColor("gray", 0x474F52, "color.minecraft.gray");
    public static final DyeColor BLACK = new DyeColor("black", 0x1D1D21, "color.minecraft.black");
    public static final DyeColor BROWN = new DyeColor("brown", 0x835432, "color.minecraft.brown");
    public static final DyeColor RED = new DyeColor("red", 0xB02E26, "color.minecraft.red");
    public static final DyeColor ORANGE = new DyeColor("orange", 0xF9801D, "color.minecraft.orange");
    public static final DyeColor YELLOW = new DyeColor("yellow", 0xFED83D, "color.minecraft.yellow");
    public static final DyeColor LIME = new DyeColor("lime", 0x80C71F, "color.minecraft.lime");
    public static final DyeColor GREEN = new DyeColor("green", 0x5E7C16, "color.minecraft.green");
    public static final DyeColor CYAN = new DyeColor("cyan", 0x169C9C, "color.minecraft.cyan");
    public static final DyeColor LIGHT_BLUE =
            new DyeColor("light_blue", 0x3AB3DA, "color.minecraft.light_blue");
    public static final DyeColor BLUE = new DyeColor("blue", 0x3C44AA, "color.minecraft.blue");
    public static final DyeColor PURPLE = new DyeColor("purple", 0x8932B8, "color.minecraft.purple");
    public static final DyeColor MAGENTA =
            new DyeColor("magenta", 0xC74EBD, "color.minecraft.magenta");
    public static final DyeColor PINK = new DyeColor("pink", 0xF38BAA, "color.minecraft.pink");

    /** Canonical dye order: white, light gray, gray, black, brown, red, orange, yellow, ... */
    public static final List<DyeColor> ALL = List.of(
            WHITE, LIGHT_GRAY, GRAY, BLACK, BROWN, RED, ORANGE, YELLOW,
            LIME, GREEN, CYAN, LIGHT_BLUE, BLUE, PURPLE, MAGENTA, PINK);

    private VanillaDyePalette() {
    }

    /**
     * One palette entry.
     *
     * @param id      dye id without the {@code minecraft:} namespace
     * @param rgb     24-bit dye RGB constant
     * @param langKey translation key used by the advanced customization screen
     */
    public record DyeColor(String id, int rgb, String langKey) {
        public DyeColor {
            id = id == null ? "" : id;
            rgb = rgb & 0xFFFFFF;
            langKey = langKey == null ? "" : langKey;
        }
    }
}

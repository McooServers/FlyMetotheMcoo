package dev.flymetothemcoo.core.appearance;

import dev.flymetothemcoo.core.VehicleType;
import java.util.List;

/**
 * Built-in appearance presets for the appearance workshop (Phase 7A / FR-16).
 *
 * <p>Each preset is a complete {@link VehicleAppearance} snapshot, so applying one is a single
 * authoritative appearance update. Factory presets use {@link VehicleAppearance#DEFAULT}; every
 * colour is a valid 24-bit value and ambient animation cycles respect the platform anti-flicker
 * bounds. Ground presets never enable smoke (the platform rejects it for ground vehicles), and
 * AIR presets never enable chassis ambient light (the platform rejects it for AIR vehicles).</p>
 */
public final class OfficialAppearancePresets {
    /** Stable descriptor shown by the appearance GUI. */
    public record AppearancePreset(
            String id,
            String nameKey,
            String fallbackName,
            String descKey,
            String fallbackDesc,
            VehicleAppearance appearance) {
    }

    /** Maximum number of official/pack presets exposed by one workshop list. */
    public static final int MAX_PRESETS = 4;

    private static final List<AppearancePreset> GROUND = List.of(
            preset("ice_blue", "冰蓝夜行", "冷白大灯搭配冰蓝呼吸底盘灯",
                    appearance(0xE6F4FF, -1, true, AmbientLightMode.BREATHE,
                            0x38BDF8, 0x0EA5E9, 4.0f, false, 0xFFFFFF)),
            preset("cyber_neon", "霓虹赛博", "青蓝大灯与紫红尾灯，双色渐变底盘光带",
                    appearance(0x22D3EE, 0xEC4899, true, AmbientLightMode.DUAL_CYCLE,
                            0xA855F7, 0x06B6D4, 4.5f, false, 0xFFFFFF)),
            preset("crimson_track", "烈焰赛道", "暖金大灯搭配猩红常亮底盘灯带",
                    appearance(0xFDE047, 0xEF4444, true, AmbientLightMode.STATIC,
                            0xEF4444, 0xF97316, 4.0f, false, 0xFFFFFF)),
            preset("aurora", "极光幻彩", "纯白大灯搭配 6 秒慢速彩虹底盘流光",
                    appearance(0xFFFFFF, -1, true, AmbientLightMode.RAINBOW,
                            0x38BDF8, 0xA855F7, 6.0f, false, 0xFFFFFF)));

    private static final List<AppearancePreset> AIR = List.of(
            preset("sky_display", "蓝天白烟", "暖白着陆灯与经典白色特技拉烟",
                    appearance(0xFFF6E4, -1, false, AmbientLightMode.OFF,
                            0x38BDF8, 0x93C5FD, 4.5f, true, 0xFFFFFF)),
            preset("red_arrows", "红箭特技", "纯白着陆灯、绯红防撞灯与绯红特技拉烟",
                    appearance(0xFFFFFF, 0xEF4444, false, AmbientLightMode.OFF,
                            0xEF4444, 0xF97316, 4.0f, true, 0xEF4444)),
            preset("golden_wing", "金翼流光", "琥珀金着陆灯、暖金防撞灯与金黄拉烟",
                    appearance(0xFBBF24, 0xFDE047, false, AmbientLightMode.OFF,
                            0xF59E0B, 0xFDE047, 4.0f, true, 0xFACC15)),
            preset("aurora_night", "极光夜航", "冰青着陆灯、紫罗兰防撞灯与青蓝拉烟",
                    appearance(0x67E8F9, 0xA855F7, false, AmbientLightMode.OFF,
                            0x38BDF8, 0xA855F7, 6.0f, true, 0x38BDF8)));

    private OfficialAppearancePresets() {
    }

    /**
     * Returns the immutable official appearance preset list for one vehicle type.
     *
     * @param type vehicle type; {@code null} behaves like {@link VehicleType#AIR}
     */
    public static List<AppearancePreset> forType(VehicleType type) {
        return type == VehicleType.GROUND ? GROUND : AIR;
    }

    private static AppearancePreset preset(String id, String fallbackName, String fallbackDesc,
                                           VehicleAppearance appearance) {
        return new AppearancePreset(id, "flymetothemcoo.preset.appearance." + id,
                fallbackName, "flymetothemcoo.preset.appearance." + id + ".desc",
                fallbackDesc, appearance);
    }

    private static VehicleAppearance appearance(int primary, int accent, boolean ambientEnabled,
                                                AmbientLightMode mode, int ambientPrimary,
                                                int ambientSecondary, float cycleSeconds,
                                                boolean smokeEnabled, int smokeRgb) {
        return new VehicleAppearance(primary, accent, ambientEnabled, mode, ambientPrimary,
                ambientSecondary, cycleSeconds, smokeEnabled, smokeRgb);
    }
}

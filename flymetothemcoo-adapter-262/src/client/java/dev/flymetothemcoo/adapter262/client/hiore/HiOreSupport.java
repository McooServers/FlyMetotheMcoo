package dev.flymetothemcoo.adapter262.client.hiore;

import dev.flymetothemcoo.adapter262.client.net.ClientGuiState;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * HiOre availability gate for the optional client GUI.
 *
 * <p>This class deliberately has no {@code dev.hiore.*} imports: it is safe to load on a client
 * without HiOre. Screen construction is delegated to {@link HiOreScreens}, which is only
 * class-loaded after {@link #isAvailable()} succeeds.</p>
 *
 * <p>Availability requires both the mod id and a version satisfying {@link #MINIMUM_VERSION};
 * an older HiOre would otherwise fail later with {@code NoSuchMethodError} while loading
 * {@link HiOreScreens} instead of degrading safely.</p>
 */
public final class HiOreSupport {
    /** Fabric mod id of the optional GUI dependency. */
    public static final String HIORE_MOD_ID = "hiore";
    /** Minimum HiOre release understood by the current GUI contract. */
    public static final String MINIMUM_VERSION = "26.101.119+26.2";

    /** Result of checking the optional HiOre dependency. */
    public enum Availability {
        /** HiOre is installed at or above {@link #MINIMUM_VERSION}. */
        AVAILABLE,
        /** HiOre is not installed at all. */
        NOT_INSTALLED,
        /** HiOre is installed but its version is below the minimum or cannot be parsed. */
        UNSUPPORTED
    }

    private static final VersionPredicate MINIMUM_VERSION_PREDICATE = parseMinimumVersion();
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/hiore");
    private static final String MISSING_MESSAGE =
            "Fly Me to the Mcoo: the Garage and 3D preview GUI require the HiOre client mod "
                    + "(>= " + MINIMUM_VERSION + "). Install HiOre in your mods folder and restart. "
                    + "Driving, HUD and world vehicle rendering still work without it.";
    private static boolean missingNoticeShown;
    private static volatile Availability cachedAvailability;
    private static volatile String detectedVersion = "";

    private HiOreSupport() {
    }

    /** @return true when a usable HiOre version is present on this client. */
    public static boolean isAvailable() {
        return availability() == Availability.AVAILABLE;
    }

    /** Cached availability; Fabric mod versions cannot change while the game is running. */
    public static Availability availability() {
        Availability cached = cachedAvailability;
        if (cached != null) {
            return cached;
        }
        return detectAvailability();
    }

    private static synchronized Availability detectAvailability() {
        Availability cached = cachedAvailability;
        if (cached != null) {
            return cached;
        }
        Optional<ModContainer> container = FabricLoader.getInstance().getModContainer(HIORE_MOD_ID);
        if (container.isEmpty()) {
            cachedAvailability = Availability.NOT_INSTALLED;
            return cachedAvailability;
        }
        String version = container.get().getMetadata().getVersion().getFriendlyString();
        detectedVersion = version;
        if (isVersionSupported(version)) {
            cachedAvailability = Availability.AVAILABLE;
        } else {
            cachedAvailability = Availability.UNSUPPORTED;
            LOGGER.warn("HiOre version {} does not satisfy the required minimum {}; the Garage/3D "
                            + "preview GUI is disabled until HiOre is updated.",
                    version, MINIMUM_VERSION);
        }
        return cachedAvailability;
    }

    /**
     * Pure version predicate used by {@link #availability()} and unit tests.
     *
     * <p>Uses Fabric Loader's own semantic version parser so build metadata such as
     * {@code 26.101.119+26.2} is handled exactly like the loader handles mod dependency ranges.
     * Null, blank and unparseable strings are treated as unsupported rather than throwing.</p>
     */
    static boolean isVersionSupported(String installedVersion) {
        if (installedVersion == null || installedVersion.isBlank()) {
            return false;
        }
        try {
            return MINIMUM_VERSION_PREDICATE.test(Version.parse(installedVersion.trim()));
        } catch (VersionParsingException exception) {
            return false;
        }
    }

    private static VersionPredicate parseMinimumVersion() {
        try {
            return VersionPredicate.parse(">=" + MINIMUM_VERSION);
        } catch (VersionParsingException exception) {
            throw new IllegalStateException("Invalid HiOre minimum version: " + MINIMUM_VERSION,
                    exception);
        }
    }

    /**
     * Shows the missing/outdated-HiOre chat notice.
     *
     * @param client current client
     * @param force when false the notice is shown at most once per session
     */
    public static void notifyMissing(Minecraft client, boolean force) {
        if (missingNoticeShown && !force) {
            return;
        }
        Availability status = availability();
        if (status == Availability.AVAILABLE) {
            return;
        }
        missingNoticeShown = true;
        String message = status == Availability.NOT_INSTALLED
                ? MISSING_MESSAGE
                : "Fly Me to the Mcoo: the Garage and 3D preview GUI require HiOre >= "
                        + MINIMUM_VERSION + "; detected HiOre " + detectedVersion
                        + ". Update HiOre in your mods folder and restart. Driving, HUD and world "
                        + "vehicle rendering still work without it.";
        if (client.player != null) {
            client.player.sendSystemMessage(Component.literal(message));
        }
        if (status == Availability.NOT_INSTALLED) {
            LOGGER.warn("HiOre {} is not installed; the Garage/3D preview GUI is unavailable.",
                    MINIMUM_VERSION);
        } else {
            LOGGER.warn("HiOre {} is older than the required {}; the Garage/3D preview GUI is "
                            + "unavailable.",
                    detectedVersion, MINIMUM_VERSION);
        }
    }

    /**
     * Handles the client {@code /fmtm garage} command.
     *
     * @return 1 when the request was sent, 0 when HiOre is missing
     */
    public static int openGarageFromCommand(Minecraft client) {
        if (!isAvailable()) {
            notifyMissing(client, true);
            return 0;
        }
        ClientGuiState.requestOpen(client);
        return 1;
    }

    /**
     * Opens (or refreshes) the Garage screen. The caller must have already checked availability
     * where it matters; this method re-checks before touching HiOre-backed classes.
     */
    public static void openGarage(Minecraft client, GuiStatePayload state, int tab) {
        if (!isAvailable()) {
            return;
        }
        HiOreScreens.openGarage(client, state, tab);
    }

    /** Applies a fresh authoritative snapshot to the already-open Garage without rebuilding it. */
    public static void updateGarage(Minecraft client, GuiStatePayload state) {
        if (!isAvailable() || state == null) {
            return;
        }
        HiOreScreens.updateGarage(client, state);
    }

    /** Registers the cross-mod switcher entry when HiOre is present. */
    public static boolean registerModSwitcher() {
        if (!isAvailable()) {
            return false;
        }
        HiOreScreens.registerModSwitcher();
        return true;
    }

    /** @return true when the current screen is the HiOre-backed Garage screen. */
    public static boolean isGarageScreen(Screen screen) {
        return isAvailable() && HiOreScreens.isGarageScreen(screen);
    }
}

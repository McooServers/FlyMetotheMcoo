package dev.flymetothemcoo.adapter262.client.hiore;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Version-gate regression coverage for the optional HiOre dependency. A player who installs an
 * older HiOre must be rejected before any {@code dev.hiore.*} class is loaded.
 */
class HiOreSupportVersionTest {
    @Test
    void rejectsVersionsBelowMinimum() {
        assertFalse(HiOreSupport.isVersionSupported("26.45.52+26.2"));
        assertFalse(HiOreSupport.isVersionSupported("26.74.104+26.2"));
        assertFalse(HiOreSupport.isVersionSupported("26.100.119+26.2"));
        assertFalse(HiOreSupport.isVersionSupported("26.101.118+26.2"));
    }

    @Test
    void acceptsExactMinimumVersion() {
        assertTrue(HiOreSupport.isVersionSupported(HiOreSupport.MINIMUM_VERSION));
        assertTrue(HiOreSupport.isVersionSupported("26.101.119+26.2"));
    }

    @Test
    void acceptsNewerVersions() {
        assertTrue(HiOreSupport.isVersionSupported("26.101.120+26.2"));
        assertTrue(HiOreSupport.isVersionSupported("26.102.0+26.2"));
        assertTrue(HiOreSupport.isVersionSupported("27.0.0+26.3"));
    }

    @Test
    void buildMetadataDoesNotChangeSemanticOrdering() {
        assertTrue(HiOreSupport.isVersionSupported("26.101.119"));
        assertTrue(HiOreSupport.isVersionSupported(" 26.101.119+26.2 "));
    }

    @Test
    void rejectsMissingBlankAndUnparseableVersions() {
        assertFalse(HiOreSupport.isVersionSupported(null));
        assertFalse(HiOreSupport.isVersionSupported(""));
        assertFalse(HiOreSupport.isVersionSupported("   "));
        assertFalse(HiOreSupport.isVersionSupported("not-a-version"));
        assertFalse(HiOreSupport.isVersionSupported("26..53.62"));
    }
}

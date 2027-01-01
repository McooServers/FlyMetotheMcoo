package dev.flymetothemcoo.adapter262.client.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.pack.PackSecurity;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Regression coverage for multi-pack {@code lang/*.json}: two packs shipping the same flat file
 * name must merge per locale instead of overwriting each other, and pruning one manifest must keep
 * the remaining pack's keys intact.
 */
class ClientPackLangOverlayTest {
    @AfterEach
    void clearOverlay() {
        ClientPackLangOverlay.clear();
    }

    @Test
    void twoPacksWithSameLangFileNameMergeAndSurviveSelectivePrune() {
        String zhA = sha("{\"pack.a.name\":\"阿尔法\",\"pack.a.desc\":\"甲简介\"}");
        String enA = sha("{\"pack.a.name\":\"Alpha\"}");
        String zhB = sha("{\"pack.b.name\":\"贝塔\",\"pack.b.desc\":\"乙简介\"}");
        String enB = sha("{\"pack.b.name\":\"Beta\"}");

        assertTrue(accept(zhA, "zh_cn.json", "{\"pack.a.name\":\"阿尔法\",\"pack.a.desc\":\"甲简介\"}"));
        assertTrue(accept(enA, "en_us.json", "{\"pack.a.name\":\"Alpha\"}"));
        assertTrue(accept(zhB, "zh_cn.json", "{\"pack.b.name\":\"贝塔\",\"pack.b.desc\":\"乙简介\"}"));
        assertTrue(accept(enB, "en_us.json", "{\"pack.b.name\":\"Beta\"}"));

        assertEquals(4, ClientPackLangOverlay.entryCount());
        assertEquals("阿尔法", ClientPackLangOverlay.resolve("pack.a.name", "zh_cn", "A"));
        assertEquals("贝塔", ClientPackLangOverlay.resolve("pack.b.name", "zh_cn", "B"));
        assertEquals("甲简介", ClientPackLangOverlay.resolve("pack.a.desc", "zh_cn", "A"));
        assertEquals("乙简介", ClientPackLangOverlay.resolve("pack.b.desc", "zh_cn", "B"));
        assertEquals("Alpha", ClientPackLangOverlay.resolve("pack.a.name", "en_us", "A"));
        assertEquals("Beta", ClientPackLangOverlay.resolve("pack.b.name", "en_us", "B"));

        ClientPackLangOverlay.retain(Set.of(zhB, enB));

        assertEquals(2, ClientPackLangOverlay.entryCount());
        assertEquals("A", ClientPackLangOverlay.resolve("pack.a.name", "zh_cn", "A"));
        assertEquals("贝塔", ClientPackLangOverlay.resolve("pack.b.name", "zh_cn", "B"));
        assertEquals("B", ClientPackLangOverlay.resolve("pack.a.name", "en_us", "B"));
        assertEquals("Beta", ClientPackLangOverlay.resolve("pack.b.name", "en_us", "B"));
    }

    @Test
    void missingLocaleFallsBackToEnglishThenDisplayNameNeverLeaksRawKey() {
        String zh = "{\"pack.a.name\":\"阿尔法\"}";
        assertTrue(accept(sha(zh), "zh_cn.json", zh));

        assertEquals("阿尔法", ClientPackLangOverlay.resolve("pack.a.name", "zh_cn", "Alpha"));
        assertEquals("Alpha", ClientPackLangOverlay.resolve("pack.a.name", "fr_fr", "Alpha"));
        assertEquals("Alpha", ClientPackLangOverlay.resolve("pack.missing.name", "zh_cn", "Alpha"));
        assertEquals("Plain Name", ClientPackLangOverlay.resolve("pack.missing.name", "zh_cn",
                "Plain Name"));
    }

    @Test
    void reacceptingUnchangedShaIsAnO1NoOpWithoutRebuild() {
        String json = "{\"pack.a.name\":\"阿尔法\"}";
        String sha = sha(json);
        assertTrue(accept(sha, "zh_cn.json", json));
        int generation = ClientPackLangOverlay.generation();

        assertTrue(accept(sha, "zh_cn.json", json));
        assertTrue(accept(sha, "zh_cn.json", "{\"pack.a.name\":\"should-not-parse\"}"),
                "same content hash with same locale is content-addressed immutable");

        assertEquals(generation, ClientPackLangOverlay.generation(),
                "unchanged reload must not reparse or rebuild merged locale tables");
        assertEquals("阿尔法", ClientPackLangOverlay.resolve("pack.a.name", "zh_cn", "A"));
    }

    @Test
    void batchAcceptRebuildsLocaleTablesOnceForManyNewAssets() {
        String zh = "{\"pack.a.name\":\"阿尔法\"}";
        String en = "{\"pack.a.name\":\"Alpha\"}";
        int before = ClientPackLangOverlay.generation();

        Set<String> accepted = ClientPackLangOverlay.acceptAll(List.of(
                new ClientPackLangOverlay.Asset(sha(zh), "zh_cn.json",
                        zh.getBytes(StandardCharsets.UTF_8)),
                new ClientPackLangOverlay.Asset(sha(en), "en_us.json",
                        en.getBytes(StandardCharsets.UTF_8))));

        assertEquals(2, accepted.size());
        assertEquals(before + 1, ClientPackLangOverlay.generation(),
                "a manifest batch must merge once instead of once per lang asset");
        assertEquals("阿尔法", ClientPackLangOverlay.resolve("pack.a.name", "zh_cn", "A"));
        assertEquals("Alpha", ClientPackLangOverlay.resolve("pack.a.name", "en_us", "A"));
    }

    @Test
    void localeFileNameParserRejectsTraversalAndAcceptsNamespacedLocale() {
        assertEquals("zh_cn", ClientPackLangOverlay.localeOf("zh_cn.json"));
        assertEquals("en_us", ClientPackLangOverlay.localeOf("EN_US.JSON"));
        assertEquals("", ClientPackLangOverlay.localeOf("../zh_cn.json"));
        assertEquals("", ClientPackLangOverlay.localeOf("zh_cn.png"));
    }

    private static boolean accept(String sha, String fileName, String json) {
        return ClientPackLangOverlay.accept(sha, fileName, json.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha(String json) {
        return PackSecurity.sha256Hex(json.getBytes(StandardCharsets.UTF_8));
    }
}
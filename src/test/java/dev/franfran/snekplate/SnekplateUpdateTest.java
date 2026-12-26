package dev.franfran.snekplate;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SnekplateUpdateTest {
    private static final String TARGET = "aarch64-apple-darwin";
    private static final String HASH = "a1".repeat(32);

    private static String release(String version, boolean prerelease) {
        return """
                {"tag_name":"v%s","prerelease":%s,"draft":false,
                 "assets":[{"name":"snekplate-v%s-%s.zip","digest":"sha256:%s"}]}
                """.formatted(version, prerelease, version, TARGET, HASH);
    }

    @Test
    void listsEveryReleaseByVersionInsteadOfDate() {
        String json = "[" + String.join(",", release("0.2.0", false), release("0.10.0", true),
                release("0.9.9", false), release("0.10.0-rc.1", false)) + "]";
        assertEquals(List.of(new SnekplateUpdate("0.10.0", HASH, true),
                        new SnekplateUpdate("0.10.0-rc.1", HASH, true),
                        new SnekplateUpdate("0.9.9", HASH, false),
                        new SnekplateUpdate("0.2.0", HASH, false)),
                SnekplateUpdate.available(json, TARGET));
    }

    @Test
    void offersOnlyStableUpdates() {
        var releases = SnekplateUpdate.available("[" + String.join(",", release("0.2.0", false),
                release("0.10.0", true), release("0.9.9", false), release("1.0.0-rc.1", false)) + "]", TARGET);
        assertEquals("0.9.9", SnekplateUpdate.latestStable(releases, "0.1.0").orElseThrow().version());
        assertEquals("0.9.9", SnekplateUpdate.latestStable(releases, "0.9.9-alpha.4").orElseThrow().version());
        assertTrue(SnekplateUpdate.latestStable(releases, "0.9.9").isEmpty());
        assertTrue(SnekplateUpdate.latestStable(releases, "1.0.0").isEmpty());
    }

    @Test
    void runsThePickedReleaseEvenWhenOlderAndUpdatesOnlyWhenNewer() {
        var pinned = SnekplateUpdate.pinned(TARGET);
        assertEquals(SnekplateRelease.VERSION, pinned.version());
        assertEquals(new SnekplateUpdate("0.0.1", HASH, false), SnekplateUpdate.active("0.0.1", HASH, true, TARGET));
        assertEquals(new SnekplateUpdate("99.0.0", HASH, false), SnekplateUpdate.active("99.0.0", HASH, false, TARGET));
        assertEquals(pinned, SnekplateUpdate.active("0.0.1", HASH, false, TARGET));
        // The pinned version always uses the checksum shipped with the plugin.
        assertEquals(pinned, SnekplateUpdate.active(SnekplateRelease.VERSION, HASH, true, TARGET));
        assertEquals(pinned, SnekplateUpdate.active(null, null, false, TARGET));
        assertEquals(pinned, SnekplateUpdate.active("99.0.0", null, true, TARGET));
        assertEquals(pinned, SnekplateUpdate.active("1.0.0/../../bin", HASH, true, TARGET));
    }

    @Test
    void releaseListKeepsAPickThatIsNoLongerPublished() {
        var published = List.of(new SnekplateUpdate("0.2.0", HASH, false), new SnekplateUpdate("0.2.0-rc.1", HASH, true));
        var withdrawn = new SnekplateSettings.Choice(new SnekplateUpdate("0.1.1", HASH, false));
        assertEquals(List.of("Automatic (stable updates only)", "0.2.0", "0.2.0-rc.1 (prerelease)", "0.1.1"),
                SnekplateSettings.choices(published, SnekplateSettings.Choice.AUTOMATIC, withdrawn, withdrawn)
                        .stream().map(Object::toString).toList());
    }

    @Test
    void ordersPrereleasesAndStableVersions() {
        assertTrue(SnekplateUpdate.newer("1.0.0-rc.10", "1.0.0-rc.2"));
        assertTrue(SnekplateUpdate.newer("1.0.0", "1.0.0-rc.10"));
        assertFalse(SnekplateUpdate.newer("1.0.0-beta", "1.0.0"));
        assertFalse(SnekplateUpdate.newer(null, "0.1.0"));
        assertFalse(SnekplateUpdate.newer("1.0.0/../../bin", "0.1.0"));
    }

    @Test
    void skipsDraftsWrongTargetsAndUnverifiedAssets() {
        String bad = release("2.0.0", true);
        String json = "[" + String.join(",", bad.replace("false", "true"),
                bad.replace(TARGET, "x86_64-pc-windows-msvc"), bad.replace(HASH, "abc"),
                bad.replace("sha256:", "md5:"), bad.replace("v2.0.0", "main"), release("1.2.0", false)) + "]";
        assertEquals(List.of(new SnekplateUpdate("1.2.0", HASH, false)), SnekplateUpdate.available(json, TARGET));
    }

    @Test
    void readsExternalServerVersion() {
        assertEquals("0.1.0", SnekplateSettings.parseVersion("snekplate 0.1.0\r\n"));
        assertEquals("1.0.0-rc.2", SnekplateSettings.parseVersion("snekplate 1.0.0-rc.2"));
        assertNull(SnekplateSettings.parseVersion("another-server 1.0.0"));
        assertNull(SnekplateSettings.parseVersion("snekplate unknown"));
        assertNull(SnekplateSettings.parseVersion(""));
    }

    @Test
    void preservesDailyIntervalAcrossRestarts() {
        long day = TimeUnit.DAYS.toMillis(1);
        assertEquals(0, SnekplateUpdater.delay(0, day));
        assertEquals(0, SnekplateUpdater.delay(day, 2 * day));
        assertEquals(day - 500, SnekplateUpdater.delay(day, day + 500));
        assertEquals(0, SnekplateUpdater.delay(day, day - 1));
    }
}

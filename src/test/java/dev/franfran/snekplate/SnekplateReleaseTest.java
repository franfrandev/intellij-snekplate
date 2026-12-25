package dev.franfran.snekplate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class SnekplateReleaseTest {
    private static final Runnable NEVER = () -> {};

    @TempDir Path tmp;

    private Path zip(Map<String, String> entries) throws IOException {
        Path file = tmp.resolve("archive.zip");
        try (var out = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var e : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(e.getKey()));
                out.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return file;
    }

    private void assertNoLeftovers() throws IOException {
        try (var files = Files.list(tmp)) {
            assertEquals(Optional.empty(), files.filter(p -> p.getFileName().toString().contains(".partial-")).findAny());
        }
    }

    @Test
    void selectsTargetForEachPublishedPlatform() {
        assertEquals(Optional.of("x86_64-unknown-linux-musl"), SnekplateRelease.target("Linux", "amd64"));
        assertEquals(Optional.of("aarch64-unknown-linux-musl"), SnekplateRelease.target("Linux", "aarch64"));
        assertEquals(Optional.of("x86_64-apple-darwin"), SnekplateRelease.target("Mac OS X", "x86_64"));
        assertEquals(Optional.of("aarch64-apple-darwin"), SnekplateRelease.target("Mac OS X", "aarch64"));
        assertEquals(Optional.of("x86_64-pc-windows-msvc"), SnekplateRelease.target("Windows 11", "amd64"));
        assertEquals(Optional.of("aarch64-pc-windows-msvc"), SnekplateRelease.target("Windows 11", "arm64"));
        assertEquals(Optional.empty(), SnekplateRelease.target("Linux", "riscv64"));
        assertEquals(Optional.empty(), SnekplateRelease.target("FreeBSD", "amd64"));
        assertEquals("snekplate.exe", SnekplateRelease.executableName("aarch64-pc-windows-msvc"));
        assertEquals("snekplate", SnekplateRelease.executableName("aarch64-apple-darwin"));
    }

    @Test
    void pinsAChecksumForEveryTarget() {
        assertEquals(6, SnekplateRelease.SHA256.size());
        String tag = "v" + SnekplateRelease.VERSION;
        SnekplateRelease.SHA256.forEach((target, sha) -> {
            assertTrue(sha.matches("[0-9a-f]{64}"), target);
            assertTrue(SnekplateRelease.url(target).toString()
                    .endsWith("/" + tag + "/snekplate-" + tag + "-" + target + ".zip"), target);
        });
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void installsVerifiedArchive() throws IOException {
        Path archive = zip(Map.of("snekplate", "#!/bin/sh\n", "notices/MIT.txt", "MIT"));
        Path dest = tmp.resolve("install");
        SnekplateRelease.install(archive, SnekplateRelease.sha256(archive, NEVER), "snekplate", dest, NEVER);
        assertTrue(Files.isExecutable(dest.resolve("snekplate")));
        assertEquals("MIT", Files.readString(dest.resolve("notices/MIT.txt")));
        assertNoLeftovers();
    }

    @Test
    void replacesAnIncompleteInstall() throws IOException {
        Path archive = zip(Map.of("snekplate.exe", "new"));
        Path dest = Files.createDirectories(tmp.resolve("install"));
        Files.writeString(dest.resolve("stale"), "old");
        SnekplateRelease.install(archive, SnekplateRelease.sha256(archive, NEVER), "snekplate.exe", dest, NEVER);
        assertEquals("new", Files.readString(dest.resolve("snekplate.exe")));
        assertFalse(Files.exists(dest.resolve("stale")));
    }

    @Test
    void rejectsTamperedDownload() throws IOException {
        Path archive = zip(Map.of("snekplate", "original"));
        String pinned = SnekplateRelease.sha256(archive, NEVER);
        Files.write(archive, new byte[] {0}, java.nio.file.StandardOpenOption.APPEND);
        Path dest = tmp.resolve("install");
        var e = assertThrows(IOException.class, () -> SnekplateRelease.install(archive, pinned, "snekplate", dest, NEVER));
        assertTrue(e.getMessage().startsWith("Checksum mismatch"), e.getMessage());
        assertFalse(Files.exists(dest));
        assertNoLeftovers();
    }

    @Test
    void rejectsPathTraversal() throws IOException {
        Path archive = zip(Map.of("../escape", "x", "snekplate", "x"));
        Path dest = tmp.resolve("sub/install");
        assertThrows(IOException.class, () -> SnekplateRelease.install(
                archive, SnekplateRelease.sha256(archive, NEVER), "snekplate", dest, NEVER));
        assertFalse(Files.exists(tmp.resolve("sub/escape")));
        assertFalse(Files.exists(dest));
    }

    @Test
    void rejectsArchiveWithoutExecutable() throws IOException {
        Path archive = zip(Map.of("README.md", "x"));
        Path dest = tmp.resolve("install");
        assertThrows(IOException.class, () -> SnekplateRelease.install(
                archive, SnekplateRelease.sha256(archive, NEVER), "snekplate", dest, NEVER));
        assertFalse(Files.exists(dest));
        assertNoLeftovers();
    }

    @Test
    void cancellationDuringExtractionLeavesNothingBehind() throws IOException {
        Path archive = zip(Map.of("snekplate", "x", "notices/a", "a", "notices/b", "b"));
        String sha = SnekplateRelease.sha256(archive, NEVER);
        int[] calls = {0};
        Runnable cancelLater = () -> { if (++calls[0] > 2) throw new CancellationException(); };
        Path dest = tmp.resolve("install");
        assertThrows(CancellationException.class,
                () -> SnekplateRelease.install(archive, sha, "snekplate", dest, cancelLater));
        assertFalse(Files.exists(dest));
        assertNoLeftovers();
    }

    /** Run with -PreleaseDir=<folder of the pinned release's ZIPs> to check the pins against the real assets. */
    @Test
    @EnabledIfSystemProperty(named = "snekplate.releaseDir", matches = ".+")
    void pinsMatchPublishedArchives() throws IOException {
        Path dir = Path.of(System.getProperty("snekplate.releaseDir"));
        for (var e : SnekplateRelease.SHA256.entrySet()) {
            Path archive = dir.resolve("snekplate-v" + SnekplateRelease.VERSION + "-" + e.getKey() + ".zip");
            assertEquals(e.getValue(), SnekplateRelease.sha256(archive, NEVER), e.getKey());
            Path dest = tmp.resolve(e.getKey());
            SnekplateRelease.install(archive, e.getValue(), SnekplateRelease.executableName(e.getKey()), dest, NEVER);
            assertTrue(Files.isRegularFile(dest.resolve(SnekplateRelease.executableName(e.getKey()))), e.getKey());
        }
    }
}

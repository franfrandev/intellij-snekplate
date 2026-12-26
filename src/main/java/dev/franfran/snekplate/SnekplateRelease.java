package dev.franfran.snekplate;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipInputStream;

/** The pinned Snekplate release: archive names, checksums and verified extraction. */
final class SnekplateRelease {
    static final String VERSION = "0.1.2";

    /** SHA-256 of each published archive, from the v0.1.2 release's .sha256 files. */
    static final Map<String, String> SHA256 = Map.of(
            "x86_64-unknown-linux-musl", "e19944af272dccb027586540e08b03e020523f3b295cdf28a13b4897d33419f4",
            "aarch64-unknown-linux-musl", "c0cd8fb32aa97279cbec675252a9293ecd18374d1ef55af59fe83326b3308df5",
            "x86_64-apple-darwin", "391cbd2e38f923c58691d97a96027f36b6615df74476695d2cd18dffdf0f76cc",
            "aarch64-apple-darwin", "f1fd7954f9dc615e5729ea0e8520a66333ba41ab6e1bb91d4fc94ea42353e636",
            "x86_64-pc-windows-msvc", "e5da70137c3bcef5545c837b6bfa677267e03a571a1c480aa902e93a61062451",
            "aarch64-pc-windows-msvc", "88df354816a709390eaf98e50d5935679b4ee1a6157545c99385b9b3259df143");

    private SnekplateRelease() {}

    /** The release target for a JVM's os.name and os.arch, if one is published. */
    static Optional<String> target(String osName, String osArch) {
        String os = osName.toLowerCase(Locale.ROOT);
        String arch = switch (osArch.toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x86_64";
            case "aarch64", "arm64" -> "aarch64";
            default -> null;
        };
        if (arch == null) return Optional.empty();
        if (os.startsWith("linux")) return Optional.of(arch + "-unknown-linux-musl");
        if (os.startsWith("mac")) return Optional.of(arch + "-apple-darwin");
        if (os.startsWith("windows")) return Optional.of(arch + "-pc-windows-msvc");
        return Optional.empty();
    }

    static Optional<String> currentTarget() {
        return target(System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    static String executableName(String target) {
        return target.contains("windows") ? "snekplate.exe" : "snekplate";
    }

    static URI url(String target) {
        return URI.create("https://github.com/franfrandev/snekplate/releases/download/v" + VERSION
                + "/snekplate-v" + VERSION + "-" + target + ".zip");
    }

    static String sha256(Path file, Runnable checkCanceled) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) {
                checkCanceled.run();
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Verifies {@code archive} against {@code expectedSha256} and extracts it into {@code dest}.
     * Extraction goes to a sibling directory that is moved into place only when complete, so
     * {@code dest} is either absent or a full install, even after a failure or cancellation.
     */
    static void install(Path archive, String expectedSha256, String executable, Path dest, Runnable checkCanceled)
            throws IOException {
        String actual = sha256(archive, checkCanceled);
        if (!actual.equalsIgnoreCase(expectedSha256)) {
            throw new IOException("Checksum mismatch for " + archive.getFileName()
                    + ": expected " + expectedSha256 + ", got " + actual);
        }
        Files.createDirectories(dest.getParent());
        Path staging = dest.resolveSibling(dest.getFileName() + ".partial-" + UUID.randomUUID());
        try {
            extract(archive, staging, checkCanceled);
            Path exe = staging.resolve(executable);
            if (!Files.isRegularFile(exe)) throw new IOException("Archive does not contain " + executable);
            if (!executable.endsWith(".exe")) {
                Files.setPosixFilePermissions(exe, PosixFilePermissions.fromString("rwxr-xr-x"));
            }
            deleteRecursively(dest);
            Files.move(staging, dest, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            deleteRecursively(staging);
        }
    }

    private static void extract(Path archive, Path dir, Runnable checkCanceled) throws IOException {
        Path root = dir.toAbsolutePath().normalize();
        Files.createDirectories(root);
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                checkCanceled.run();
                Path target = root.resolve(entry.getName()).normalize();
                if (!target.startsWith(root) || target.equals(root)) {
                    throw new IOException("Unsafe path in archive: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(zip, target);
                }
            }
        }
    }

    static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}

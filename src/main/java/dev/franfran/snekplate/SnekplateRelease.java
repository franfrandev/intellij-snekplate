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
    static final String VERSION = "0.1.0-alpha.4";

    /** SHA-256 of each published archive, from the v0.1.0-alpha.4 release's .sha256 files. */
    static final Map<String, String> SHA256 = Map.of(
            "x86_64-unknown-linux-musl", "df489b62a26b2557b882584018442e0adf5d1cd8f97e5bac64f8f7604952cd27",
            "aarch64-unknown-linux-musl", "f3405fe2345eda9ccbfef7234d2ea44d533354239b1c292e553e1a31aa73229a",
            "x86_64-apple-darwin", "e3d28818366c356705362fa98ab2b78e7cdd3c4fc91fd4ff1c2d25ad0ccaf98b",
            "aarch64-apple-darwin", "13a52451d12eb1f7338705bc2180b84de5aaffc2042de4f52fb48389f81e9bed",
            "x86_64-pc-windows-msvc", "5967ea474dc1aceaa33de651554fc543da11237e5fab2e5ffd81564ec6a8c5a2",
            "aarch64-pc-windows-msvc", "5acb9247da7f0a8cbedb01c202116ce1522a373b71ba937f42000563e1a9ea88");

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
        return url(VERSION, target);
    }

    static String archiveName(String version, String target) {
        return "snekplate-v" + version + "-" + target + ".zip";
    }

    static URI url(String version, String target) {
        return URI.create("https://github.com/franfrandev/snekplate/releases/download/v" + version
                + "/" + archiveName(version, target));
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

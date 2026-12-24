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
    static final String VERSION = "0.1.0";

    /** SHA-256 of each published archive, from the v0.1.0 release's .sha256 files. */
    static final Map<String, String> SHA256 = Map.of(
            "x86_64-unknown-linux-musl", "f737844edaf693969f00fca37d56ea585a5bf4b1dea453b43d0b572164b050bd",
            "aarch64-unknown-linux-musl", "b9ccfa927c01b537ff47c9885809505b062119483378fd100b55b7993364c449",
            "x86_64-apple-darwin", "b421819d48108628973bbf07da1984e1fe62c55fd563ef40c8440582faaad7b9",
            "aarch64-apple-darwin", "eae9e435dea079b4f5cc77f2df5c82c071369817a45cd0b3357557ceee38ceb4",
            "x86_64-pc-windows-msvc", "d5456311b8877b212516fb2cc7b084820a5bf08af35f4a73853749e7f6fd9605",
            "aarch64-pc-windows-msvc", "0c6c7ae85a4f8857b4edefd4eade8378b40193a46ec5e21daee85b37e1cfad7c");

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

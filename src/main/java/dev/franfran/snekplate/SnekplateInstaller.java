package dev.franfran.snekplate;

import com.intellij.ide.util.PropertiesComponent;
import com.intellij.execution.configurations.PathEnvironmentVariableUtil;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.util.io.HttpRequests;
import com.redhat.devtools.lsp4ij.installation.InstallQuestion;
import com.redhat.devtools.lsp4ij.installation.LanguageServerInstallerBase;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Runs the executable from Settings, else {@code snekplate} on PATH, else a managed copy of the
 * selected release that LSP4IJ installs on demand after verifying its SHA-256.
 */
public final class SnekplateInstaller extends LanguageServerInstallerBase {
    private static final Optional<String> TARGET = SnekplateRelease.currentTarget();

    private static final String VERSION_KEY = "dev.franfran.snekplate.version.";
    private static final String CHECKSUM_KEY = "dev.franfran.snekplate.sha256.";
    private static final String PICKED_KEY = "dev.franfran.snekplate.picked.";

    private static Path managedRoot(String target, String version) {
        return Path.of(PathManager.getSystemPath(), "snekplate", version, target);
    }

    private static Path executable(String target, String version) {
        return managedRoot(target, version).resolve(SnekplateRelease.executableName(target));
    }

    /** The managed release to run, whether or not it is installed yet. */
    static SnekplateUpdate active(String target) {
        var saved = PropertiesComponent.getInstance();
        return SnekplateUpdate.active(saved.getValue(VERSION_KEY + target), saved.getValue(CHECKSUM_KEY + target),
                picked(target), target);
    }

    /** Whether the user picked a release in Settings, which turns off update offers. */
    static boolean picked(String target) {
        return PropertiesComponent.getInstance().getBoolean(PICKED_KEY + target);
    }

    private static Optional<Path> managed() {
        return TARGET.map(t -> executable(t, active(t).version()));
    }

    static Optional<String> managedTarget() {
        return external().isPresent() ? Optional.empty() : TARGET;
    }

    private static Optional<Path> external() {
        String configured = SnekplateSettings.executable();
        if (!configured.isEmpty()) return Optional.of(Path.of(configured));
        File onPath = PathEnvironmentVariableUtil.findInPath("snekplate");
        return Optional.ofNullable(onPath).map(File::toPath);
    }

    static Path resolve() {
        return external().or(SnekplateInstaller::managed).orElse(Path.of("snekplate"));
    }

    @Override
    protected boolean checkServerInstalled(ProgressIndicator indicator) throws IOException {
        Path path = resolve();
        if (Files.isRegularFile(path) && Files.isExecutable(path)) return true;
        if (managed().filter(path::equals).isEmpty()) {
            throw new IOException(TARGET.isEmpty()
                    ? "No Snekplate release exists for " + System.getProperty("os.name") + " "
                      + System.getProperty("os.arch") + ". Build Snekplate and set its path in Vyper (Snekplate) settings."
                    : "Snekplate is unavailable at " + path
                      + ". Clear the executable path in Vyper (Snekplate) settings to enable installation.");
        }
        return false;
    }

    @Override
    protected InstallQuestion getInstallQuestion() {
        return new InstallQuestion("Snekplate " + TARGET.map(t -> active(t).version()).orElse(SnekplateRelease.VERSION),
                TARGET.map(t -> List.of("Download " + SnekplateRelease.url(active(t).version(), t)
                                + " (SHA-256 verified)"))
                        .orElse(List.of()));
    }

    @Override
    protected void install(ProgressIndicator indicator) throws Exception {
        String target = TARGET.orElseThrow(() -> new IOException("No Snekplate release for this platform."));
        SnekplateUpdate release = active(target);
        download(target, release.version(), release.sha256(), indicator);
    }

    /** Installs {@code release} if needed and saves it as the one to run, either picked or as an update. */
    static void use(String target, SnekplateUpdate release, boolean pick, ProgressIndicator indicator)
            throws IOException {
        if (managedTarget().isEmpty() || !pick
                && (picked(target) || !SnekplateUpdate.newer(release.version(), active(target).version()))) {
            throw new IOException("The selected Snekplate installation has changed.");
        }
        // The plugin's own checksum is the authority for the release it pins.
        if (release.version().equals(SnekplateRelease.VERSION)) release = SnekplateUpdate.pinned(target);
        if (!Files.isExecutable(executable(target, release.version()))) {
            download(target, release.version(), release.sha256(), indicator);
        }
        indicator.checkCanceled();
        var saved = PropertiesComponent.getInstance();
        saved.setValue(VERSION_KEY + target, release.version());
        saved.setValue(CHECKSUM_KEY + target, release.sha256());
        saved.setValue(PICKED_KEY + target, pick);
    }

    /** Forgets the saved release: run the pinned one until the user accepts a stable update. */
    static void useAutomatic(String target) {
        var saved = PropertiesComponent.getInstance();
        for (String key : List.of(VERSION_KEY, CHECKSUM_KEY, PICKED_KEY)) saved.unsetValue(key + target);
    }

    private static void download(String target, String version, String checksum, ProgressIndicator indicator)
            throws IOException {
        Path root = managedRoot(target, version);
        Files.createDirectories(root.getParent());
        Path download = Files.createTempFile(root.getParent(), "snekplate-", ".zip");
        try {
            indicator.setText("Downloading Snekplate " + version);
            HttpRequests.request(SnekplateRelease.url(version, target).toString())
                    .productNameAsUserAgent()
                    .saveToFile(download.toFile(), indicator);
            indicator.setText("Verifying and extracting Snekplate");
            SnekplateRelease.install(download, checksum,
                    SnekplateRelease.executableName(target), root, indicator::checkCanceled);
        } finally {
            Files.deleteIfExists(download);
        }
        Path exe = executable(target, version);
        if (!Files.isExecutable(exe)) throw new IOException("Cannot execute " + exe);
    }
}

package dev.franfran.snekplate;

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
 * pinned release that LSP4IJ installs on demand after verifying its SHA-256.
 */
public final class SnekplateInstaller extends LanguageServerInstallerBase {
    private static final Optional<String> TARGET = SnekplateRelease.currentTarget();

    private static Path managedRoot(String target) {
        return Path.of(PathManager.getSystemPath(), "snekplate", SnekplateRelease.VERSION, target);
    }

    private static Optional<Path> managed() {
        return TARGET.map(t -> managedRoot(t).resolve(SnekplateRelease.executableName(t)));
    }

    static Path resolve() {
        String configured = SnekplateSettings.executable();
        if (!configured.isEmpty()) return Path.of(configured);
        File onPath = PathEnvironmentVariableUtil.findInPath("snekplate");
        if (onPath != null) return onPath.toPath();
        return managed().orElse(Path.of("snekplate"));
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
        return new InstallQuestion("Snekplate " + SnekplateRelease.VERSION,
                TARGET.map(t -> List.of("Download " + SnekplateRelease.url(t) + " (SHA-256 verified)"))
                        .orElse(List.of()));
    }

    @Override
    protected void install(ProgressIndicator indicator) throws Exception {
        String target = TARGET.orElseThrow(() -> new IOException("No Snekplate release for this platform."));
        Path root = managedRoot(target);
        Files.createDirectories(root.getParent());
        Path download = Files.createTempFile(root.getParent(), "snekplate-", ".zip");
        try {
            indicator.setText("Downloading Snekplate " + SnekplateRelease.VERSION);
            HttpRequests.request(SnekplateRelease.url(target).toString())
                    .productNameAsUserAgent()
                    .saveToFile(download.toFile(), indicator);
            indicator.setText("Verifying and extracting Snekplate");
            SnekplateRelease.install(download, SnekplateRelease.SHA256.get(target),
                    SnekplateRelease.executableName(target), root, indicator::checkCanceled);
        } finally {
            Files.deleteIfExists(download);
        }
        Path exe = managed().orElseThrow();
        if (!Files.isExecutable(exe)) throw new IOException("Cannot execute " + exe);
    }
}

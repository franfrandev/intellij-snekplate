package dev.franfran.snekplate;

import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.application.ApplicationManager;
import com.redhat.devtools.lsp4ij.LanguageServerFactory;
import com.redhat.devtools.lsp4ij.server.OSProcessStreamConnectionProvider;
import com.redhat.devtools.lsp4ij.server.StreamConnectionProvider;

public final class SnekplateFactory implements LanguageServerFactory {
    @Override
    public SnekplateInstaller createServerInstaller() {
        return new SnekplateInstaller();
    }

    @Override
    public StreamConnectionProvider createConnectionProvider(Project project) {
        String path = SnekplateInstaller.resolve().toString();
        if (SnekplateInstaller.managedTarget().isPresent()) {
            ApplicationManager.getApplication().getService(SnekplateUpdater.class).start();
        }
        var command = new GeneralCommandLine(path, "--stdio")
                .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE);
        return new OSProcessStreamConnectionProvider(command);
    }
}

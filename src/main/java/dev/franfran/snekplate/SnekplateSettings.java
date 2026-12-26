package dev.franfran.snekplate;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.CapturingProcessHandler;
import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.ui.FormBuilder;
import org.semver4j.Semver;

import javax.swing.*;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public final class SnekplateSettings implements Configurable {
    private static final String KEY = "dev.franfran.snekplate.executable";
    private JTextField field;
    private JLabel version;
    private JLabel status;
    private JComboBox<Choice> releases;
    private JButton check;
    private JButton install;
    private SnekplateUpdate available;
    /** The pick being installed, which is only saved once the download succeeds. */
    private Choice installing;
    private int generation;

    /** An entry in the release list. A null release means automatic selection. */
    record Choice(SnekplateUpdate release) {
        static final Choice AUTOMATIC = new Choice(null);

        String version() { return release == null ? null : release.version(); }

        boolean same(Choice other) { return Objects.equals(version(), other.version()); }

        @Override
        public String toString() {
            if (release == null) return "Automatic (stable updates only)";
            return release.version() + (release.prerelease() ? " (prerelease)" : "");
        }
    }

    static String executable() {
        return PropertiesComponent.getInstance().getValue(KEY, "");
    }

    @Override public String getDisplayName() { return "Vyper (Snekplate)"; }

    @Override
    public JComponent createComponent() {
        field = new JTextField(executable(), 40);
        version = new JLabel();
        status = new JLabel();
        releases = new JComboBox<>();
        check = new JButton("Check for Updates");
        install = new JButton();
        check.addActionListener(event -> refresh());
        install.addActionListener(event -> install(available, false));
        var actions = Box.createHorizontalBox();
        actions.add(check);
        actions.add(Box.createHorizontalStrut(8));
        actions.add(install);
        actions.add(Box.createHorizontalGlue());
        showChoices(List.of(), saved());
        refresh();
        return FormBuilder.createFormBuilder()
                .addLabeledComponent("Snekplate executable:", field)
                .addComponent(new JLabel("Leave blank for PATH or a managed installation. Restart Snekplate in LSP4IJ after applying."))
                .addLabeledComponent("Installed version:", version)
                .addLabeledComponent("Managed release:", releases)
                .addComponent(actions)
                .addComponent(status)
                .getPanel();
    }

    private static Choice saved() {
        return SnekplateRelease.currentTarget().filter(SnekplateInstaller::picked)
                .map(target -> new Choice(SnekplateInstaller.active(target))).orElse(Choice.AUTOMATIC);
    }

    /** Automatic first, then every release. Keeps a selected release that is no longer published. */
    static List<Choice> choices(List<SnekplateUpdate> published, Choice... keep) {
        var choices = new ArrayList<Choice>();
        choices.add(Choice.AUTOMATIC);
        published.forEach(release -> choices.add(new Choice(release)));
        for (Choice choice : keep) {
            if (choices.stream().noneMatch(choice::same)) choices.add(choice);
        }
        return choices;
    }

    private Choice selected() { return (Choice) releases.getSelectedItem(); }

    private void showChoices(List<SnekplateUpdate> published, Choice selection) {
        var choices = choices(published, saved(), selection);
        releases.setModel(new DefaultComboBoxModel<>(choices.toArray(Choice[]::new)));
        select(selection);
    }

    /** Match by version: GitHub can mark a release as a prerelease when its version does not. */
    private void select(Choice choice) {
        for (int i = 0; i < releases.getItemCount(); i++) {
            if (releases.getItemAt(i).same(choice)) releases.setSelectedIndex(i);
        }
    }

    static String parseVersion(String output) {
        String[] parts = output.strip().split("\\s+");
        return parts.length == 2 && parts[0].equalsIgnoreCase("snekplate") && Semver.isValid(parts[1])
                ? parts[1] : null;
    }

    private record Result(String version, String message, SnekplateUpdate update, List<SnekplateUpdate> releases) {
        /** Without a release list, the one already shown stays. */
        Result(String version, String message) { this(version, message, null, null); }
    }

    private static Result inspect() throws ExecutionException {
        var path = SnekplateInstaller.resolve();
        var managed = SnekplateInstaller.managedTarget();
        boolean installed = Files.isRegularFile(path) && Files.isExecutable(path);
        String current;
        String label;
        if (managed.isPresent()) {
            current = SnekplateInstaller.active(managed.get()).version();
            label = installed ? current + " (managed)" : "Not installed";
        } else if (!installed) {
            return new Result("Unavailable", "Check the executable path.");
        } else {
            var command = new GeneralCommandLine(path.toString(), "--version");
            var result = new CapturingProcessHandler(command).runProcess(5000, true);
            current = result.isTimeout() || result.getExitCode() != 0 ? null : parseVersion(result.getStdout());
            if (current == null) return new Result("Unknown", "Could not read the executable’s version.");
            label = current + " (external)";
        }
        var target = SnekplateRelease.currentTarget();
        if (target.isEmpty()) return new Result(label, "No downloads for this platform.");
        List<SnekplateUpdate> releases;
        try {
            releases = SnekplateUpdater.releases(target.get());
        } catch (java.io.IOException | com.google.gson.JsonParseException e) {
            return new Result(label, "Could not load releases from GitHub. Try again later.");
        }
        if (managed.isPresent() && !installed) {
            return new Result(label, "Open a Vyper file to install " + current + ".", null, releases);
        }
        if (managed.isPresent() && SnekplateInstaller.picked(target.get())) {
            return new Result(label, "Choose Automatic to receive stable updates.", null, releases);
        }
        var update = SnekplateUpdate.latestStable(releases, current);
        if (update.isEmpty()) return new Result(label, "No newer stable release found.", null, releases);
        String message = "Version " + update.get().version() + " available.";
        return managed.isPresent() ? new Result(label, message, update.get(), releases)
                : new Result(label, message + " Update your external executable manually.", null, releases);
    }

    private void setBusy(boolean busy) {
        check.setEnabled(!busy);
        releases.setEnabled(!busy && SnekplateInstaller.managedTarget().isPresent());
    }

    private void refresh() {
        int request = ++generation;
        install.setVisible(false);
        available = null;
        if (pathModified()) {
            status.setText("Apply the executable path before checking for updates.");
            return;
        }
        setBusy(true);
        version.setText("Reading…");
        status.setText("Checking GitHub…");
        CompletableFuture.supplyAsync(() -> {
            try {
                return inspect();
            } catch (ExecutionException e) {
                return new Result("Unknown", "Could not start Snekplate.");
            }
        }, AppExecutorUtil.getAppExecutorService()).whenCompleteAsync((result, error) -> {
            if (generation != request) return;
            setBusy(false);
            version.setText(error == null ? result.version() : "Unavailable");
            status.setText(error == null ? result.message() : "Could not read Snekplate information.");
            if (error != null) return;
            if (result.releases() != null) showChoices(result.releases(), selected());
            if (result.update() != null) {
                available = result.update();
                install.setText("Install " + available.version());
                install.setVisible(true);
            }
        }, SwingUtilities::invokeLater);
    }

    private void install(SnekplateUpdate release, boolean pick) {
        if (release == null || pathModified()) {
            refresh();
            return;
        }
        int request = ++generation;
        setBusy(true);
        install.setVisible(false);
        status.setText("Installing Snekplate " + release.version() + "…");
        if (pick) installing = new Choice(release);
        ApplicationManager.getApplication().getService(SnekplateUpdater.class)
                .install(SnekplateRelease.currentTarget().orElseThrow(), release, pick, () -> {
                    if (generation != request) return;
                    installing = null;
                    refresh();
                });
    }

    private boolean pathModified() { return !field.getText().strip().equals(executable()); }

    private boolean releaseModified() { return !selected().same(installing != null ? installing : saved()); }

    @Override public boolean isModified() { return pathModified() || releaseModified(); }

    @Override public void reset() {
        if (!isModified()) return;
        field.setText(executable());
        select(saved());
        refresh();
    }

    @Override public void disposeUIResources() {
        generation++;
        field = null;
        version = status = null;
        releases = null;
        install = check = null;
        available = null;
        installing = null;
    }

    @Override
    public void apply() throws ConfigurationException {
        String path = field.getText().strip();
        File file = new File(path);
        if (!path.isEmpty() && (!file.isAbsolute() || !file.isFile() || !file.canExecute())) {
            throw new ConfigurationException("Choose an executable file using its absolute path.");
        }
        PropertiesComponent.getInstance().setValue(KEY, path, "");
        var target = SnekplateInstaller.managedTarget();
        if (target.isEmpty()) {
            // An external executable takes over, so a release picked alongside it has no effect.
            select(saved());
        } else if (releaseModified()) {
            Choice choice = selected();
            if (choice.release() != null) {
                install(choice.release(), true);
                return;
            }
            SnekplateInstaller.useAutomatic(target.get());
            ApplicationManager.getApplication().getService(SnekplateUpdater.class).checkNow();
        }
        refresh();
    }
}

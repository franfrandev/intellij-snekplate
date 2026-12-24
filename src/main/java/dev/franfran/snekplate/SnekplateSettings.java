package dev.franfran.snekplate;

import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.util.ui.FormBuilder;
import javax.swing.JComponent;
import javax.swing.JTextField;
import java.io.File;

public final class SnekplateSettings implements Configurable {
    private static final String KEY = "dev.franfran.snekplate.executable";
    private JTextField field;

    static String executable() {
        return PropertiesComponent.getInstance().getValue(KEY, "");
    }

    @Override public String getDisplayName() { return "Vyper (Snekplate)"; }

    @Override
    public JComponent createComponent() {
        field = new JTextField(executable(), 40);
        return FormBuilder.createFormBuilder()
                .addLabeledComponent("Snekplate executable:", field)
                .addComponent(new javax.swing.JLabel("Enter an absolute path or leave blank for PATH or LSP4IJ installation. Restart Snekplate in LSP4IJ after applying."))
                .getPanel();
    }

    @Override public boolean isModified() { return !field.getText().strip().equals(executable()); }
    @Override public void reset() { field.setText(executable()); }
    @Override public void disposeUIResources() { field = null; }

    @Override
    public void apply() throws ConfigurationException {
        String path = field.getText().strip();
        File file = new File(path);
        if (!path.isEmpty() && !(file.isAbsolute() && file.isFile() && file.canExecute())) {
            throw new ConfigurationException("Choose an executable file using its absolute path.");
        }
        PropertiesComponent.getInstance().setValue(KEY, path, "");
    }
}

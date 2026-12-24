package dev.franfran.snekplate;

import com.intellij.lang.Language;
import com.intellij.openapi.fileTypes.LanguageFileType;
import com.intellij.openapi.util.IconLoader;
import javax.swing.Icon;

public final class VyperFileType extends LanguageFileType {
    public static final VyperFileType INSTANCE = new VyperFileType();

    private VyperFileType() {
        super(new Language("Vyper") {});
    }

    @Override public String getName() { return "Vyper"; }
    @Override public String getDescription() { return "Vyper contract or interface"; }
    @Override public String getDefaultExtension() { return "vy"; }
    @Override public Icon getIcon() { return IconLoader.getIcon("/icons/vyper.svg", VyperFileType.class); }
}

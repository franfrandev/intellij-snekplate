package dev.franfran.snekplate;

import com.intellij.codeInsight.TargetElementEvaluatorEx2;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;

/**
 * The Vyper PSI is flat: every token's parent is the file. Without this, a position with no
 * semantic token (such as the dot in {@code msg.sender}) climbs to the file as its "named
 * element", and Ctrl+hover underlines the whole file.
 */
public final class VyperTargetElementEvaluator extends TargetElementEvaluatorEx2 {
    @Override
    public boolean isAcceptableNamedParent(@NotNull PsiElement parent) {
        return !(parent instanceof PsiFile);
    }
}

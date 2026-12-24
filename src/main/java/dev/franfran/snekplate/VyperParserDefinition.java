package dev.franfran.snekplate;

import com.intellij.extapi.psi.ASTWrapperPsiElement;
import com.intellij.extapi.psi.PsiFileBase;
import com.intellij.lang.ASTNode;
import com.intellij.lang.ParserDefinition;
import com.intellij.lang.PsiParser;
import com.intellij.lexer.Lexer;
import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.project.Project;
import com.intellij.psi.FileViewProvider;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.tree.IFileElementType;
import com.intellij.psi.tree.TokenSet;

public final class VyperParserDefinition implements ParserDefinition {
    private static final IFileElementType FILE = new IFileElementType(VyperFileType.INSTANCE.getLanguage());

    @Override public IFileElementType getFileNodeType() { return FILE; }
    @Override public Lexer createLexer(Project project) { return new VyperLexer(); }
    @Override public TokenSet getCommentTokens() { return TokenSet.create(VyperLexer.COMMENT); }
    @Override public TokenSet getStringLiteralElements() { return TokenSet.create(VyperLexer.STRING); }
    @Override public PsiElement createElement(ASTNode node) { return new ASTWrapperPsiElement(node); }

    @Override
    public PsiParser createParser(Project project) {
        // Keep individual identifier ranges for editor actions. Snekplate resolves their scope.
        return (root, builder) -> {
            var file = builder.mark();
            while (!builder.eof()) builder.advanceLexer();
            file.done(root);
            return builder.getTreeBuilt();
        };
    }

    @Override
    public PsiFile createFile(FileViewProvider provider) {
        return new PsiFileBase(provider, VyperFileType.INSTANCE.getLanguage()) {
            @Override public FileType getFileType() { return VyperFileType.INSTANCE; }
            @Override public String toString() { return "Vyper file"; }
        };
    }
}

package dev.franfran.snekplate;

import com.intellij.lexer.Lexer;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.fileTypes.SyntaxHighlighter;
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase;
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.tree.IElementType;
import java.util.Map;
import static com.intellij.openapi.editor.DefaultLanguageHighlighterColors.*;

public final class VyperHighlighterFactory extends SyntaxHighlighterFactory {
    private static final Map<IElementType, TextAttributesKey> COLORS = Map.of(
            VyperLexer.KEYWORD, KEYWORD, VyperLexer.COMMENT, LINE_COMMENT,
            VyperLexer.STRING, STRING, VyperLexer.NUMBER, NUMBER, VyperLexer.DECORATOR, METADATA);

    @Override
    public SyntaxHighlighter getSyntaxHighlighter(Project project, VirtualFile file) {
        return new SyntaxHighlighterBase() {
            @Override public Lexer getHighlightingLexer() { return new VyperLexer(); }
            @Override public TextAttributesKey[] getTokenHighlights(IElementType type) {
                return pack(COLORS.get(type));
            }
        };
    }
}

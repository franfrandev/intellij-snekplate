package dev.franfran.snekplate;

import com.intellij.lexer.LexerBase;
import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import java.util.Set;

final class VyperLexer extends LexerBase {
    static final IElementType NAME = token("NAME"), KEYWORD = token("KEYWORD"),
            NUMBER = token("NUMBER"), STRING = token("STRING"), COMMENT = token("COMMENT"),
            SYMBOL = token("SYMBOL"), DECORATOR = token("DECORATOR");

    private static IElementType token(String name) {
        return new IElementType(name, VyperFileType.INSTANCE.getLanguage());
    }

    private static final Set<String> KEYWORDS = Set.of(
            "def", "return", "if", "elif", "else", "for", "in", "range", "break", "continue",
            "pass", "assert", "raise", "and", "or", "not", "True", "False", "self", "log",
            "import", "from", "as", "event", "struct", "interface", "flag", "enum", "implements",
            "uses", "exports", "initializes", "extcall", "staticcall", "public", "immutable", "constant");

    private CharSequence buffer;
    private int start, end, limit;
    private IElementType type;

    @Override public int getState() { return 0; }
    @Override public int getTokenStart() { return start; }
    @Override public int getTokenEnd() { return end; }
    @Override public IElementType getTokenType() { return type; }
    @Override public CharSequence getBufferSequence() { return buffer; }
    @Override public int getBufferEnd() { return limit; }

    @Override
    public void start(CharSequence text, int offset, int endOffset, int state) {
        buffer = text;
        end = offset;
        limit = endOffset;
        advance();
    }

    @Override
    public void advance() {
        start = end;
        type = start == limit ? null : scan();
    }

    private boolean pair(char quote) {
        return end + 1 < limit && buffer.charAt(end) == quote && buffer.charAt(end + 1) == quote;
    }

    private IElementType scan() {
        char c = buffer.charAt(end++);
        if (Character.isWhitespace(c)) {
            while (end < limit && Character.isWhitespace(buffer.charAt(end))) end++;
            return TokenType.WHITE_SPACE;
        }
        if (c == '#') {
            while (end < limit && buffer.charAt(end) != '\n') end++;
            return COMMENT;
        }
        if (c == '"' || c == 39) {
            boolean triple = pair(c);
            if (triple) end += 2;
            while (end < limit) {
                char next = buffer.charAt(end++);
                if (next == '\\' && end < limit) end++;
                else if (next == c && (!triple || pair(c))) {
                    if (triple) end += 2;
                    break;
                } else if (!triple && next == '\n') break;
            }
            return STRING;
        }
        if (c == '@' || c == '_' || Character.isLetterOrDigit(c)) {
            while (end < limit && (buffer.charAt(end) == '_' || Character.isLetterOrDigit(buffer.charAt(end)))) end++;
            if (c == '@') return DECORATOR;
            if (Character.isDigit(c)) return NUMBER;
            return KEYWORDS.contains(buffer.subSequence(start, end).toString()) ? KEYWORD : NAME;
        }
        return SYMBOL;
    }
}

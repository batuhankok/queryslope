package me.batuhan.queryslope.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Splits SQL into tokens that are safe to keep. Literals become {@link Kind#PARAMETER} tokens and
 * comments disappear. Input whose meaning differs between databases is rejected instead of guessed.
 */
final class SqlTokenizer {

  enum Kind {
    WORD,
    QUOTED,
    PARAMETER,
    OPERATOR,
    PUNCTUATION
  }

  record Token(Kind kind, String text) {

    boolean is(String expected) {
      return kind != Kind.QUOTED && text.equals(expected);
    }

    boolean isWord(String expected) {
      return kind == Kind.WORD && text.equals(expected);
    }
  }

  /** Signals ambiguous input. It carries no detail because the detail could contain a value. */
  static final class AmbiguousSqlException extends Exception {

    private static final long serialVersionUID = 1L;

    AmbiguousSqlException() {
      super("SQL cannot be redacted reliably", null, false, false);
    }
  }

  private static final String PLACEHOLDER = "?";
  private static final String OPERATOR_CHARS = "=<>!+-*/%|&^~:#";
  private static final String PUNCTUATION_CHARS = "(),.;[]{}";
  private static final Set<String> STRING_PREFIXES = Set.of("n", "b", "x", "e");

  private final String sql;
  private final boolean standard;
  private final List<Token> tokens = new ArrayList<>();
  private int position;

  private SqlTokenizer(String sql, SqlSyntax syntax) {
    this.sql = sql;
    this.standard = syntax == SqlSyntax.STANDARD;
  }

  static List<Token> tokenize(String sql, SqlSyntax syntax) throws AmbiguousSqlException {
    SqlTokenizer tokenizer = new SqlTokenizer(sql, syntax);
    tokenizer.run();
    return tokenizer.tokens;
  }

  private void run() throws AmbiguousSqlException {
    while (position < sql.length()) {
      char c = sql.charAt(position);
      char next = peek(1);
      if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f') {
        position++;
      } else if (c == '-' && next == '-') {
        skipLineComment();
      } else if (c == '/' && next == '*') {
        skipBlockComment();
      } else if (c == '\'') {
        readString(false);
      } else if (c == '"') {
        require(standard);
        readQuotedIdentifier('"');
      } else if (c == '`') {
        readQuotedIdentifier('`');
      } else if (c == '$') {
        readDollar();
      } else if (isDigit(c) || (c == '.' && isDigit(next) && !followsName())) {
        readNumber();
      } else if (isWordStart(c)) {
        readWord();
      } else if (c == '?') {
        add(Kind.PARAMETER, PLACEHOLDER);
        position++;
      } else if (c == ':' && isWordStart(next)) {
        readNamedParameter();
      } else if (OPERATOR_CHARS.indexOf(c) >= 0) {
        readOperator();
      } else if (PUNCTUATION_CHARS.indexOf(c) >= 0) {
        add(Kind.PUNCTUATION, String.valueOf(c));
        position++;
      } else {
        throw new AmbiguousSqlException();
      }
    }
  }

  private void skipLineComment() throws AmbiguousSqlException {
    while (position < sql.length() && sql.charAt(position) != '\n') {
      // Only some databases end a comment at a lone carriage return.
      require(sql.charAt(position) != '\r' || peek(1) == '\n' || position + 1 == sql.length());
      position++;
    }
  }

  private void skipBlockComment() throws AmbiguousSqlException {
    int end = sql.indexOf("*/", position + 2);
    require(end >= 0);
    // MySQL executes /*! ... */, MariaDB executes /*M! ... */ and only some databases nest
    // comments.
    require(peek(2) != '!' && !(peek(2) == 'M' && peek(3) == '!'));
    int nested = sql.indexOf("/*", position + 2);
    require(nested < 0 || nested > end);
    position = end + 2;
  }

  private void readString(boolean backslashEscapes) throws AmbiguousSqlException {
    position++;
    while (true) {
      require(position < sql.length());
      char c = sql.charAt(position);
      if (c == '\'') {
        if (peek(1) != '\'') {
          position++;
          break;
        }
        position += 2;
      } else if (c == '\\' && backslashEscapes) {
        position += 2;
      } else if (c == '\\') {
        int run = position;
        while (run < sql.length() && sql.charAt(run) == '\\') {
          run++;
        }
        // An odd run before a quote escapes it in MySQL but ends the string elsewhere.
        require(run >= sql.length() || sql.charAt(run) != '\'' || (run - position) % 2 == 0);
        position = run;
      } else {
        position++;
      }
    }
    requireNoAdjacentWord();
    add(Kind.PARAMETER, PLACEHOLDER);
  }

  private void readQuotedIdentifier(char quote) throws AmbiguousSqlException {
    int start = position++;
    while (true) {
      require(position < sql.length());
      char c = sql.charAt(position);
      require(!Character.isISOControl(c));
      if (c == quote) {
        if (peek(1) != quote) {
          position++;
          break;
        }
        position++;
      }
      position++;
    }
    add(Kind.QUOTED, sql.substring(start, position));
  }

  private void readDollar() throws AmbiguousSqlException {
    if (isDigit(peek(1))) {
      position++;
      while (isDigit(peek(0))) {
        position++;
      }
      requireNoAdjacentWord();
    } else {
      require(standard);
      int tagEnd = position + 1;
      while (tagEnd < sql.length()
          && (Character.isLetterOrDigit(sql.charAt(tagEnd)) || sql.charAt(tagEnd) == '_')) {
        tagEnd++;
      }
      require(tagEnd < sql.length() && sql.charAt(tagEnd) == '$');
      String delimiter = sql.substring(position, tagEnd + 1);
      int end = sql.indexOf(delimiter, tagEnd + 1);
      require(end >= 0);
      position = end + delimiter.length();
    }
    add(Kind.PARAMETER, PLACEHOLDER);
  }

  private void readNumber() throws AmbiguousSqlException {
    boolean hexadecimal = peek(0) == '0' && (peek(1) == 'x' || peek(1) == 'X');
    while (position < sql.length()) {
      char c = sql.charAt(position);
      boolean exponentSign =
          (c == '+' || c == '-')
              && !hexadecimal
              && (sql.charAt(position - 1) == 'e' || sql.charAt(position - 1) == 'E')
              && isDigit(peek(1));
      if (!isWordPart(c) && c != '.' && !exponentSign) {
        break;
      }
      position++;
    }
    require(peek(0) != '\'');
    add(Kind.PARAMETER, PLACEHOLDER);
  }

  private void readWord() throws AmbiguousSqlException {
    int start = position;
    while (position < sql.length() && isWordPart(sql.charAt(position))) {
      position++;
    }
    String word = sql.substring(start, position).toLowerCase(Locale.ROOT);
    if (peek(0) == '\'') {
      // Only well-known prefixes may touch a string. Oracle q'[...]' for example has its own rules.
      require(STRING_PREFIXES.contains(word));
      readString(standard && word.equals("e"));
    } else if (standard && word.equals("u") && peek(0) == '&' && peek(1) == '\'') {
      position++;
      readString(false);
    } else if (word.equals("true") || word.equals("false")) {
      add(Kind.PARAMETER, PLACEHOLDER);
    } else {
      add(Kind.WORD, word);
    }
  }

  private void readNamedParameter() {
    int start = position++;
    while (position < sql.length() && isWordPart(sql.charAt(position))) {
      position++;
    }
    add(Kind.PARAMETER, sql.substring(start, position).toLowerCase(Locale.ROOT));
  }

  private void readOperator() throws AmbiguousSqlException {
    int start = position;
    while (position < sql.length() && OPERATOR_CHARS.indexOf(sql.charAt(position)) >= 0) {
      char c = sql.charAt(position);
      char next = peek(1);
      boolean commentStart = (c == '-' && next == '-') || (c == '/' && next == '*');
      boolean sign = (c == '+' || c == '-') && next != '>';
      boolean namedParameter = c == ':' && isWordStart(next) && sql.charAt(position - 1) != ':';
      if (position > start && (commentStart || sign || namedParameter)) {
        break;
      }
      // MySQL starts a comment at #, and a stray */ means the comment boundaries were misread.
      require(c != '#' || standard);
      require(c != '*' || next != '/');
      position++;
      if (c == '+' || (c == '-' && next != '>')) {
        break;
      }
    }
    add(Kind.OPERATOR, sql.substring(start, position));
  }

  private boolean followsName() {
    if (tokens.isEmpty() || position == 0) {
      return false;
    }
    Kind last = tokens.get(tokens.size() - 1).kind();
    char previous = sql.charAt(position - 1);
    return (last == Kind.WORD && isWordPart(previous))
        || (last == Kind.QUOTED && (previous == '"' || previous == '`'));
  }

  private void requireNoAdjacentWord() throws AmbiguousSqlException {
    require(!isWordPart(peek(0)) && peek(0) != '"');
  }

  private void add(Kind kind, String text) {
    tokens.add(new Token(kind, text));
  }

  private char peek(int offset) {
    int index = position + offset;
    return index < sql.length() ? sql.charAt(index) : '\0';
  }

  private static void require(boolean condition) throws AmbiguousSqlException {
    if (!condition) {
      throw new AmbiguousSqlException();
    }
  }

  private static boolean isDigit(char c) {
    return c >= '0' && c <= '9';
  }

  private static boolean isWordStart(char c) {
    return Character.isLetter(c) || c == '_' || c == '@';
  }

  private static boolean isWordPart(char c) {
    return Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '@';
  }
}

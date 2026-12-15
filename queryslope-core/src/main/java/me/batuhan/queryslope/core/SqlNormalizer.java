package me.batuhan.queryslope.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import me.batuhan.queryslope.core.SqlShape.Omission;
import me.batuhan.queryslope.core.SqlTokenizer.AmbiguousSqlException;
import me.batuhan.queryslope.core.SqlTokenizer.Kind;
import me.batuhan.queryslope.core.SqlTokenizer.Token;

/** Turns raw SQL into a {@link SqlShape}. */
final class SqlNormalizer {

  private static final Map<String, StatementCategory> VERBS =
      Map.ofEntries(
          Map.entry("select", StatementCategory.SELECT),
          Map.entry("values", StatementCategory.SELECT),
          Map.entry("insert", StatementCategory.INSERT),
          Map.entry("replace", StatementCategory.INSERT),
          Map.entry("update", StatementCategory.UPDATE),
          Map.entry("delete", StatementCategory.DELETE),
          Map.entry("merge", StatementCategory.MERGE),
          Map.entry("upsert", StatementCategory.MERGE),
          Map.entry("call", StatementCategory.CALL),
          Map.entry("exec", StatementCategory.CALL),
          Map.entry("execute", StatementCategory.CALL),
          Map.entry("create", StatementCategory.DDL),
          Map.entry("alter", StatementCategory.DDL),
          Map.entry("drop", StatementCategory.DDL),
          Map.entry("truncate", StatementCategory.DDL));

  private static final Set<String> OTHER_VERBS =
      Set.of(
          "analyze",
          "begin",
          "comment",
          "commit",
          "copy",
          "declare",
          "describe",
          "do",
          "explain",
          "fetch",
          "grant",
          "listen",
          "lock",
          "notify",
          "refresh",
          "release",
          "reset",
          "revoke",
          "rollback",
          "savepoint",
          "set",
          "show",
          "start",
          "table",
          "unlisten",
          "use",
          "vacuum");

  /** Schema objects whose definitions cannot carry credentials outside literals. */
  private static final Set<String> KEPT_SCHEMA_OBJECTS =
      Set.of("index", "schema", "sequence", "table", "view");

  private static final int SCHEMA_OBJECT_SEARCH_TOKENS = 6;

  /**
   * Words that keep a space before an opening parenthesis. Any other word reads as a function name.
   */
  private static final Set<String> SPACED_WORDS =
      Set.of(
          "all",
          "and",
          "any",
          "as",
          "between",
          "by",
          "case",
          "distinct",
          "else",
          "except",
          "exists",
          "from",
          "having",
          "in",
          "intersect",
          "into",
          "is",
          "join",
          "key",
          "like",
          "limit",
          "not",
          "offset",
          "on",
          "or",
          "over",
          "returning",
          "select",
          "set",
          "some",
          "then",
          "union",
          "using",
          "values",
          "when",
          "where",
          "with");

  private SqlNormalizer() {}

  static SqlShape normalize(String sql, SqlSyntax syntax, int maxLength) {
    List<Token> tokens;
    try {
      tokens = SqlTokenizer.tokenize(sql, syntax);
    } catch (AmbiguousSqlException e) {
      // Statement boundaries are uncertain as well, so even the leading verb proves nothing.
      return SqlShape.omitted(StatementCategory.UNKNOWN, Omission.AMBIGUOUS);
    }
    StatementCategory category = categorize(tokens);
    return isTextKept(category, tokens)
        ? SqlShape.normalized(category, render(collapseInLists(tokens)), maxLength)
        : SqlShape.omitted(category, Omission.UNSUPPORTED);
  }

  private static StatementCategory categorize(List<Token> tokens) {
    int verb = leadingWord(tokens);
    if (verb < 0 || hasSeveralStatements(tokens)) {
      return StatementCategory.UNKNOWN;
    }
    String word = tokens.get(verb).text();
    StatementCategory category =
        word.equals("with") ? categorizeAfterCommonTables(tokens, verb) : categoryOf(word);
    // PostgreSQL WITH x AS (DELETE ...) SELECT and H2 FROM FINAL TABLE (INSERT ...) read and write.
    return category == StatementCategory.SELECT ? embeddedWrite(tokens) : category;
  }

  private static StatementCategory categoryOf(String verb) {
    StatementCategory category = VERBS.get(verb);
    if (category != null) {
      return category;
    }
    return OTHER_VERBS.contains(verb) ? StatementCategory.OTHER : StatementCategory.UNKNOWN;
  }

  /** Finds the verb behind an opening parenthesis or the JDBC escape {@code {? = call ...}}. */
  private static int leadingWord(List<Token> tokens) {
    for (int i = 0; i < tokens.size(); i++) {
      Token token = tokens.get(i);
      if (token.kind() == Kind.WORD) {
        return i;
      }
      if (!token.is("(") && !token.is("{") && !token.is("=") && token.kind() != Kind.PARAMETER) {
        return -1;
      }
    }
    return -1;
  }

  private static boolean hasSeveralStatements(List<Token> tokens) {
    boolean terminated = false;
    for (Token token : tokens) {
      if (token.is(";")) {
        terminated = true;
      } else if (terminated) {
        return true;
      }
    }
    return false;
  }

  private static StatementCategory categorizeAfterCommonTables(List<Token> tokens, int with) {
    int depth = 0;
    for (Token token : tokens.subList(with + 1, tokens.size())) {
      if (token.is("(")) {
        depth++;
      } else if (token.is(")")) {
        depth--;
      } else if (depth == 0 && token.kind() == Kind.WORD) {
        StatementCategory category = VERBS.get(token.text());
        if (category == StatementCategory.SELECT || (category != null && category.isWrite())) {
          return category;
        }
      }
    }
    return StatementCategory.UNKNOWN;
  }

  private static StatementCategory embeddedWrite(List<Token> tokens) {
    for (int i = 1; i < tokens.size() - 1; i++) {
      Token token = tokens.get(i);
      if (token.kind() == Kind.WORD
          && tokens.get(i - 1).is("(")
          && isOperandStart(tokens.get(i + 1))) {
        StatementCategory category = VERBS.get(token.text());
        if (category != null && category.isWrite()) {
          return category;
        }
      }
    }
    return StatementCategory.SELECT;
  }

  /**
   * Excludes function calls such as MySQL {@code insert(a, 1, 2, b)} and {@code replace(a, b, c)}.
   */
  private static boolean isOperandStart(Token token) {
    return token.kind() == Kind.WORD || token.kind() == Kind.QUOTED;
  }

  private static boolean isTextKept(StatementCategory category, List<Token> tokens) {
    return switch (category) {
      case SELECT, INSERT, UPDATE, DELETE, MERGE -> true;
      // EXEC accepts unquoted string arguments in SQL Server.
      case CALL -> tokens.get(leadingWord(tokens)).isWord("call");
      // CREATE USER ... IDENTIFIED BY accepts an unquoted password in Oracle.
      case DDL ->
          tokens.stream()
                  .limit(SCHEMA_OBJECT_SEARCH_TOKENS)
                  .anyMatch(token ->
                      token.kind() == Kind.WORD && KEPT_SCHEMA_OBJECTS.contains(token.text()))
              && tokens.stream().noneMatch(token -> token.isWord("identified"));
      case OTHER, UNKNOWN -> false;
    };
  }

  /**
   * Gives {@code IN (?)} and {@code IN (?, ?, ?)} the same shape because only the list length
   * differs.
   */
  private static List<Token> collapseInLists(List<Token> tokens) {
    List<Token> result = new ArrayList<>(tokens.size());
    int i = 0;
    while (i < tokens.size()) {
      result.add(tokens.get(i));
      int end = tokens.get(i).isWord("in") ? endOfValueList(tokens, i + 1) : -1;
      if (end > 0) {
        result.add(new Token(Kind.PUNCTUATION, "("));
        result.add(new Token(Kind.PARAMETER, "?"));
        result.add(new Token(Kind.PUNCTUATION, ","));
        result.add(new Token(Kind.PARAMETER, "..."));
        result.add(new Token(Kind.PUNCTUATION, ")"));
        i = end;
      } else {
        i++;
      }
    }
    return result;
  }

  /** Returns the index behind a parenthesized list of plain values, or -1 if there is none. */
  private static int endOfValueList(List<Token> tokens, int start) {
    if (start >= tokens.size() || !tokens.get(start).is("(")) {
      return -1;
    }
    int i = start + 1;
    while (i < tokens.size()) {
      if (tokens.get(i).is("-") || tokens.get(i).is("+")) {
        i++;
      }
      if (i + 1 >= tokens.size() || tokens.get(i).kind() != Kind.PARAMETER) {
        return -1;
      }
      Token separator = tokens.get(i + 1);
      i += 2;
      if (separator.is(")")) {
        return i;
      }
      if (!separator.is(",")) {
        return -1;
      }
    }
    return -1;
  }

  private static String render(List<Token> tokens) {
    StringBuilder text = new StringBuilder();
    Token previous = null;
    for (Token token : tokens) {
      if (token.is(";")) {
        continue;
      }
      if (previous != null && needsSpace(previous, token)) {
        text.append(' ');
      }
      text.append(token.text());
      previous = token;
    }
    return text.toString();
  }

  private static boolean needsSpace(Token left, Token right) {
    if (left.is("(") || left.is(".") || left.is("[") || left.is("{") || left.is("::")) {
      return false;
    }
    if (right.is(",")
        || right.is(")")
        || right.is(".")
        || right.is("[")
        || right.is("]")
        || right.is("}")
        || right.is("::")) {
      return false;
    }
    if (right.is("(")) {
      return left.kind() != Kind.QUOTED
          && (left.kind() != Kind.WORD || SPACED_WORDS.contains(left.text()));
    }
    return true;
  }
}

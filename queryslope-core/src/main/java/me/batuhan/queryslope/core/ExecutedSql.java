package me.batuhan.queryslope.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Raw input from an instrumentation module. It is reduced to shapes immediately and never retained,
 * and it deliberately exposes no accessors or descriptive {@code toString}.
 *
 * @since 1.0.0
 */
public final class ExecutedSql {

  final List<String> statements;
  final int entriesPerStatement;
  final boolean batch;
  final SqlSyntax syntax;

  /** The parameters of a single execution, or {@code null} for a batch. */
  final List<Object> parameters;

  /** The product name of the database, or {@code null} if it is unknown. */
  final String database;

  private ExecutedSql(
      List<String> statements,
      int entriesPerStatement,
      boolean batch,
      SqlSyntax syntax,
      List<Object> parameters,
      String database) {
    this.statements = statements;
    this.entriesPerStatement = entriesPerStatement;
    this.batch = batch;
    this.syntax = Objects.requireNonNull(syntax, "syntax");
    this.parameters = parameters;
    this.database = database;
  }

  /**
   * Describes a call that executed one statement.
   *
   * @param parameters everything that identifies the bound values, in a stable order. The values
   *     are only compared with other executions and then discarded
   */
  public static ExecutedSql single(String sql, SqlSyntax syntax, List<?> parameters) {
    // Parameters may be null, which List.copyOf rejects.
    List<Object> copy = Collections.unmodifiableList(new ArrayList<>(parameters));
    return new ExecutedSql(List.of(sql), 1, false, syntax, copy, null);
  }

  /**
   * Describes a call that executed one prepared statement with many parameter sets.
   *
   * @param entries the number of parameter sets
   */
  public static ExecutedSql preparedBatch(String sql, int entries, SqlSyntax syntax) {
    if (entries < 0) {
      throw new IllegalArgumentException("entries must not be negative");
    }
    return new ExecutedSql(List.of(sql), entries, true, syntax, null, null);
  }

  /** Describes a call that executed a list of complete statements. */
  public static ExecutedSql statementBatch(List<String> statements, SqlSyntax syntax) {
    return new ExecutedSql(List.copyOf(statements), 1, true, syntax, null, null);
  }

  /** {@return a copy that names the database product, as reported by the JDBC driver} */
  public ExecutedSql onDatabase(String product) {
    return new ExecutedSql(statements, entriesPerStatement, batch, syntax, parameters, product);
  }
}

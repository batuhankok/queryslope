package me.batuhan.queryslope.core;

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

  private ExecutedSql(
      List<String> statements, int entriesPerStatement, boolean batch, SqlSyntax syntax) {
    this.statements = statements;
    this.entriesPerStatement = entriesPerStatement;
    this.batch = batch;
    this.syntax = Objects.requireNonNull(syntax, "syntax");
  }

  /** Describes a call that executed one statement. */
  public static ExecutedSql single(String sql, SqlSyntax syntax) {
    return new ExecutedSql(List.of(sql), 1, false, syntax);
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
    return new ExecutedSql(List.of(sql), entries, true, syntax);
  }

  /** Describes a call that executed a list of complete statements. */
  public static ExecutedSql statementBatch(List<String> statements, SqlSyntax syntax) {
    return new ExecutedSql(List.copyOf(statements), 1, true, syntax);
  }
}

package me.batuhan.queryslope.core;

/**
 * The kind of work a SQL statement asks for, derived from its leading verb.
 *
 * <p>The category describes the statement text only. A {@code SELECT} that calls a function with
 * side effects is still {@link #SELECT}.
 *
 * @since 1.0.0
 */
public enum StatementCategory {

  /** Reads rows, including {@code VALUES} and {@code WITH ... SELECT}. */
  SELECT,

  /** Inserts rows, including MySQL {@code REPLACE}. */
  INSERT,

  /** Updates rows. */
  UPDATE,

  /** Deletes rows. */
  DELETE,

  /** Inserts or updates rows in one statement, such as {@code MERGE} or {@code UPSERT}. */
  MERGE,

  /** Invokes a stored procedure or function. */
  CALL,

  /** Changes the schema, including {@code TRUNCATE}. */
  DDL,

  /**
   * A recognized statement outside the other categories, such as {@code SET} or {@code EXPLAIN}.
   */
  OTHER,

  /**
   * A statement that could not be classified reliably, including several statements sent as one
   * string. It may read or write, so never treat it as harmless.
   */
  UNKNOWN;

  /**
   * Returns {@code true} for {@link #INSERT}, {@link #UPDATE}, {@link #DELETE} and {@link #MERGE}.
   * A {@code false} result does not prove that a statement only reads.
   */
  public boolean isWrite() {
    return this == INSERT || this == UPDATE || this == DELETE || this == MERGE;
  }
}

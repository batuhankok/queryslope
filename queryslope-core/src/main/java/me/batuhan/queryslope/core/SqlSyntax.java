package me.batuhan.queryslope.core;

/**
 * How much is known about the lexical rules of the database that receives a statement.
 *
 * <p>Databases disagree on what {@code "text"} and {@code #} mean. MySQL reads the first as a
 * string literal and the second as a comment, whereas PostgreSQL reads an identifier and an
 * operator. Guessing wrong could expose a value, so ambiguous SQL is only kept when the rules are
 * known.
 *
 * @since 1.0.0
 */
public enum SqlSyntax {

  /**
   * Double quotes delimit identifiers, {@code #} is an operator, {@code $tag$} delimits strings and
   * {@code E'...'} strings use backslash escapes. Matches PostgreSQL and H2.
   */
  STANDARD,

  /** The rules are not known. Statements that depend on them lose their text. */
  UNKNOWN
}

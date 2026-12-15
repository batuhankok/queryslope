package me.batuhan.queryslope.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/**
 * A SQL statement reduced to its structure, with every literal, comment and number removed.
 *
 * <p>Statements that differ only in literals, whitespace, keyword case or {@code IN} list length
 * share one shape. When a statement cannot be redacted with confidence its text is omitted and
 * {@link #omission()} states why.
 *
 * @since 1.0.0
 */
public final class SqlShape {

  /** The reason a shape carries no text. */
  public enum Omission {

    /**
     * The statement contains a construct whose meaning is ambiguous, so it could expose a value.
     */
    AMBIGUOUS,

    /** Statements of this kind may carry secrets outside literals, or are not understood. */
    UNSUPPORTED,

    /** The normalized text exceeds the configured length. The fingerprint remains available. */
    TOO_LONG,

    /** The capture already holds its maximum number of distinct shapes. */
    LIMIT_REACHED
  }

  private static final int FINGERPRINT_BYTES = 8;

  private final StatementCategory category;
  private final String text;
  private final String fingerprint;
  private final Omission omission;

  private SqlShape(StatementCategory category, String text, String fingerprint, Omission omission) {
    this.category = Objects.requireNonNull(category, "category");
    this.text = text;
    this.fingerprint = fingerprint;
    this.omission = omission;
  }

  /**
   * Normalizes a statement.
   *
   * @param sql the raw statement, which is not retained. {@code null} yields an unknown shape
   * @param syntax the lexical rules of the target database
   * @param maxLength the longest text to keep, in characters
   */
  public static SqlShape of(String sql, SqlSyntax syntax, int maxLength) {
    Objects.requireNonNull(syntax, "syntax");
    if (maxLength < 1) {
      throw new IllegalArgumentException("maxLength must be positive");
    }
    return sql == null
        ? omitted(StatementCategory.UNKNOWN, Omission.UNSUPPORTED)
        : SqlNormalizer.normalize(sql, syntax, maxLength);
  }

  static SqlShape normalized(StatementCategory category, String text, int maxLength) {
    String fingerprint = fingerprintOf(text);
    return text.length() > maxLength
        ? new SqlShape(category, null, fingerprint, Omission.TOO_LONG)
        : new SqlShape(category, text, fingerprint, null);
  }

  static SqlShape omitted(StatementCategory category, Omission omission) {
    return new SqlShape(category, null, null, Objects.requireNonNull(omission, "omission"));
  }

  public StatementCategory category() {
    return category;
  }

  /** {@return the redacted statement text, or empty when it was omitted} */
  public Optional<String> text() {
    return Optional.ofNullable(text);
  }

  /**
   * Returns an identifier that is stable across runs and derived from redacted text only. Empty
   * when the statement could not be normalized.
   */
  public Optional<String> fingerprint() {
    return Optional.ofNullable(fingerprint);
  }

  /** {@return the reason the text is missing, or empty when it is present} */
  public Optional<Omission> omission() {
    return Optional.ofNullable(omission);
  }

  /**
   * Tells whether equal shapes really stand for the same statement structure. Shapes without a
   * fingerprint group unrelated statements, so they must not be used as evidence of a repeated
   * query.
   */
  public boolean isIdentifiable() {
    return fingerprint != null;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof SqlShape that
        && category == that.category
        && omission == that.omission
        && Objects.equals(fingerprint, that.fingerprint)
        && Objects.equals(text, that.text);
  }

  @Override
  public int hashCode() {
    return Objects.hash(category, omission, fingerprint);
  }

  @Override
  public String toString() {
    return text != null ? text : "<" + category + " text omitted: " + omission + ">";
  }

  private static String fingerprintOf(String text) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, FINGERPRINT_BYTES);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform must provide SHA-256", e);
    }
  }
}

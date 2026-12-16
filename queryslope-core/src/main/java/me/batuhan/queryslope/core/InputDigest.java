package me.batuhan.queryslope.core;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.temporal.Temporal;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Identifies a statement together with its parameters, so that repeated calls can be told apart
 * without keeping any value. The random salt never leaves this class, which prevents guessing
 * values from a digest.
 */
record InputDigest(long high, long low) {

  private static final byte[] SALT = new byte[32];

  static {
    new SecureRandom().nextBytes(SALT);
  }

  /**
   * Digests a statement and its parameters.
   *
   * @return the digest, or empty if a parameter has no reliable value, such as a stream
   */
  static Optional<InputDigest> of(String sql, List<Object> parameters) {
    MessageDigest digest = sha256();
    digest.update(SALT);
    update(digest, sql);
    for (Object parameter : parameters) {
      String value = describe(parameter);
      if (value == null) {
        return Optional.empty();
      }
      update(digest, parameter == null ? "null" : parameter.getClass().getName());
      update(digest, value);
    }
    ByteBuffer bytes = ByteBuffer.wrap(digest.digest());
    return Optional.of(new InputDigest(bytes.getLong(), bytes.getLong()));
  }

  private static String describe(Object parameter) {
    if (parameter == null) {
      return "";
    }
    if (parameter instanceof Date date) {
      // Date.toString omits milliseconds, while Timestamp.toString adds nanoseconds.
      return date.getTime() + " " + date;
    }
    if (parameter instanceof Enum<?> constant) {
      return constant.name();
    }
    if (parameter instanceof byte[] bytes) {
      return HexFormat.of().formatHex(bytes);
    }
    boolean hasValueSemantics =
        parameter instanceof String
            || parameter instanceof Boolean
            || parameter instanceof Character
            || parameter instanceof Integer
            || parameter instanceof Long
            || parameter instanceof Short
            || parameter instanceof Byte
            || parameter instanceof Double
            || parameter instanceof Float
            || parameter instanceof BigDecimal
            || parameter instanceof BigInteger
            || parameter instanceof UUID
            || parameter instanceof Temporal;
    return hasValueSemantics ? parameter.toString() : null;
  }

  private static void update(MessageDigest digest, String text) {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    // The length keeps ("ab", "c") and ("a", "bc") apart.
    digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).flip());
    digest.update(bytes);
  }

  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform must provide SHA-256", e);
    }
  }
}

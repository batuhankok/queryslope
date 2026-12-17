package me.batuhan.queryslope.analysis;

import java.util.List;

/**
 * Reports violated query limits. The type tells them apart from other failed assertions.
 *
 * @since 1.0.0
 */
public final class QueryLimitError extends AssertionError {

  private static final long serialVersionUID = 1L;

  private final transient List<String> violations;

  QueryLimitError(String message, List<String> violations) {
    super(message);
    this.violations = List.copyOf(violations);
  }

  /** {@return the violated limits, or an empty list after deserialization} */
  public List<String> violations() {
    return violations == null ? List.of() : violations;
  }
}

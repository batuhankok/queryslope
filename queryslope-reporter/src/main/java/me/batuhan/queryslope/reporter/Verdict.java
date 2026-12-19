package me.batuhan.queryslope.reporter;

/**
 * The result of an operation, with the exit code that command line tools return for it.
 *
 * @since 1.0.0
 */
public enum Verdict {

  /** Nothing got worse. */
  PASS(0, "No limit is violated and no query count increased."),

  /** The number of queries increased or a limit was violated. */
  REGRESSION(1, "A limit is violated or a query count increased."),

  /** The operation could not run, for example because a file is missing or invalid. */
  ERROR(2, "The operation could not run."),

  /** Some results could not be compared, and the others did not get worse. */
  INCONCLUSIVE(3, "Some tests could not be compared.");

  private final int exitCode;
  private final String description;

  Verdict(int exitCode, String description) {
    this.exitCode = exitCode;
    this.description = description;
  }

  public int exitCode() {
    return exitCode;
  }

  /** {@return one sentence for error messages of build tools} */
  public String description() {
    return description;
  }
}

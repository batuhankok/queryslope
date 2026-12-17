package me.batuhan.queryslope.reporter;

/**
 * The result of an operation, with the exit code that command line tools return for it.
 *
 * @since 1.0.0
 */
public enum Verdict {

  /** Nothing got worse. */
  PASS(0),

  /** The number of queries increased or a limit was violated. */
  REGRESSION(1),

  /** The operation could not run, for example because a file is missing or invalid. */
  ERROR(2),

  /** Some results could not be compared, and the others did not get worse. */
  INCONCLUSIVE(3);

  private final int exitCode;

  Verdict(int exitCode) {
    this.exitCode = exitCode;
  }

  public int exitCode() {
    return exitCode;
  }
}

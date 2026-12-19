package me.batuhan.queryslope.cli;

/** Arguments that do not match the syntax of a command. */
final class UsageException extends Exception {

  private static final long serialVersionUID = 1L;

  UsageException(String message) {
    super(message);
  }
}

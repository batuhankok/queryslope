package me.batuhan.queryslope.reporter;

import java.io.IOException;

/**
 * A file is not a valid report or uses an unsupported format version. Messages name the position of
 * the problem but never quote the content.
 *
 * @since 1.0.0
 */
public final class InvalidReportException extends IOException {

  private static final long serialVersionUID = 1L;

  InvalidReportException(String message) {
    super(message);
  }
}

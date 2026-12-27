package me.batuhan.queryslope.core;

import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;

/**
 * Totals for one statement shape. Counts and times stay exact when execution details are truncated.
 *
 * @param shape the statement shape
 * @param executions the JDBC executions that contained the shape
 * @param statements the statements submitted with the shape, counting every batch entry
 * @param failedExecutions the executions that contained the shape and failed
 * @param distinctInputs the number of different combinations of SQL text and parameters. Empty if
 *     it could not be determined, for example for batches and stream parameters
 * @param executionTime the time of all executions that contained the shape. Executions that batch
 *     several shapes count in full for each of them
 * @param longestExecution the longest single execution
 * @param callSites the first few distinct call sites. Empty unless {@linkplain
 *     CaptureOptions#withCallSitesIn recording was requested}. Executions that are missing here
 *     have an unknown call site
 * @param rows the rows that were {@linkplain Measurement#rowCount() read} from the results
 * @param values the {@linkplain Measurement#valueCount() column values} in these rows
 * @since 1.0.0
 */
public record ShapeStatistics(
    SqlShape shape,
    long executions,
    long statements,
    long failedExecutions,
    OptionalLong distinctInputs,
    Duration executionTime,
    Duration longestExecution,
    List<CallSite> callSites,
    long rows,
    long values) {

  public ShapeStatistics {
    callSites = List.copyOf(callSites);
  }

  /** Creates statistics without rows and values. */
  public ShapeStatistics(
      SqlShape shape,
      long executions,
      long statements,
      long failedExecutions,
      OptionalLong distinctInputs,
      Duration executionTime,
      Duration longestExecution,
      List<CallSite> callSites) {
    this(
        shape,
        executions,
        statements,
        failedExecutions,
        distinctInputs,
        executionTime,
        longestExecution,
        callSites,
        0,
        0);
  }
}

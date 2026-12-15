package me.batuhan.queryslope.core;

import java.time.Duration;

/**
 * Totals for one statement shape. They stay exact when execution details are truncated.
 *
 * @param shape the statement shape
 * @param executions the JDBC executions that contained the shape
 * @param statements the statements submitted with the shape, counting every batch entry
 * @param failedExecutions the executions that contained the shape and failed
 * @param executionTime the time of all executions that contained the shape. Executions that batch
 *     several shapes count in full for each of them
 * @since 1.0.0
 */
public record ShapeStatistics(
    SqlShape shape,
    long executions,
    long statements,
    long failedExecutions,
    Duration executionTime) {}

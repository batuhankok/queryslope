package me.batuhan.queryslope.analysis;

import me.batuhan.queryslope.core.ShapeStatistics;

/**
 * An observation about one statement shape.
 *
 * @param type the kind of observation
 * @param statistics the totals that led to it
 * @param explanation one sentence that names the evidence
 * @since 1.0.0
 */
public record QueryFinding(Type type, ShapeStatistics statistics, String explanation) {

  /** The kind of observation. */
  public enum Type {

    /** A query ran repeatedly with different parameters, which is how an N+1 problem looks. */
    SUSPECTED_N_PLUS_ONE,

    /** A query ran repeatedly with the same parameters, so its result could have been reused. */
    REPEATED_IDENTICAL_QUERY,

    /**
     * A query that loads several keys at once ran repeatedly. This is expected for batch fetching.
     */
    REPEATED_BATCH_LOOKUP,

    /** A query ran repeatedly, mostly with the same parameters. */
    REPEATED_QUERY,

    /** An execution exceeded the configured duration. Timings depend on the machine. */
    SLOW_QUERY
  }
}

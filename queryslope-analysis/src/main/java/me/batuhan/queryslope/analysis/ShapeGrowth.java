package me.batuhan.queryslope.analysis;

import java.util.List;
import java.util.SortedMap;
import me.batuhan.queryslope.core.CallSite;
import me.batuhan.queryslope.core.SqlShape;

/**
 * The growth of one statement shape.
 *
 * @param shape the statement shape
 * @param executionsBySize the number of executions for each measured size
 * @param estimate the classification
 * @param nPlusOne whether the shape is an N+1 query according to {@link ScalingAnalysis}
 * @param callSites the call sites recorded for the largest size
 * @since 1.0.0
 */
public record ShapeGrowth(
    SqlShape shape,
    SortedMap<Integer, Long> executionsBySize,
    GrowthEstimate estimate,
    boolean nPlusOne,
    List<CallSite> callSites) {}

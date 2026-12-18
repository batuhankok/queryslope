package me.batuhan.queryslope.server;

import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import me.batuhan.queryslope.analysis.QueryFinding;
import me.batuhan.queryslope.analysis.QueryFinding.Type;
import me.batuhan.queryslope.analysis.QueryFindings;
import me.batuhan.queryslope.core.Measurement;

/** The repeated and slow queries of one request. */
record RequestFindings(List<QueryFinding> all) {

  static RequestFindings of(
      Measurement measurement, int minRepetitions, Duration slowQueryThreshold) {
    return new RequestFindings(
        Stream.concat(
                QueryFindings.repeated(measurement, minRepetitions).stream(),
                QueryFindings.slow(measurement, slowQueryThreshold).stream())
            .toList());
  }

  long count(Type type) {
    return all.stream().filter(finding -> finding.type() == type).count();
  }
}

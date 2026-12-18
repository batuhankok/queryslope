package me.batuhan.queryslope.server;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import me.batuhan.queryslope.core.ShapeStatistics;

/**
 * Keeps the latest requests in memory.
 *
 * <p>The oldest requests are dropped when the maximum number is reached, or earlier if their SQL
 * texts and execution details take too much memory. Instances are safe for use by several threads.
 *
 * @since 1.0.0
 */
public final class RequestHistory {

  /** An upper bound for the estimated size of all requests, in bytes. */
  static final long MAX_WEIGHT = 32L * 1024 * 1024;

  private static final int WEIGHT_PER_REQUEST = 1_000;
  private static final int WEIGHT_PER_SHAPE = 500;
  private static final int WEIGHT_PER_EXECUTION = 200;

  record Entry(long id, RecordedRequest request, RequestFindings findings, long weight) {}

  private final int maxRequests;
  private final int minRepetitions;
  private final Duration slowQueryThreshold;

  /** Tells clients that IDs restarted, for example after the application was restarted. */
  private final String instance = UUID.randomUUID().toString();

  private final Deque<Entry> entries = new ArrayDeque<>();
  private long lastId;
  private long weight;
  private long version;

  /**
   * Creates an empty history.
   *
   * @param maxRequests the most requests to keep
   * @param minRepetitions the number of executions from which a query counts as repeated, at least
   *     2
   * @param slowQueryThreshold the duration from which a query counts as slow
   */
  public RequestHistory(int maxRequests, int minRepetitions, Duration slowQueryThreshold) {
    if (maxRequests < 1 || minRepetitions < 2 || slowQueryThreshold.isNegative()) {
      throw new IllegalArgumentException(
          "The history needs a positive size, at least 2 repetitions and no negative threshold");
    }
    this.maxRequests = maxRequests;
    this.minRepetitions = minRepetitions;
    this.slowQueryThreshold = slowQueryThreshold;
  }

  /** Adds a request, dropping the oldest ones if necessary. */
  public void add(RecordedRequest request) {
    RequestFindings findings =
        RequestFindings.of(request.measurement(), minRepetitions, slowQueryThreshold);
    long requestWeight = weigh(request);
    synchronized (this) {
      entries.addLast(new Entry(++lastId, request, findings, requestWeight));
      weight += requestWeight;
      while (entries.size() > maxRequests || (weight > MAX_WEIGHT && entries.size() > 1)) {
        weight -= entries.removeFirst().weight();
      }
      changed();
    }
  }

  /** Removes all requests. */
  public synchronized void clear() {
    entries.clear();
    weight = 0;
    changed();
  }

  /** {@return the number of requests that are currently kept} */
  public synchronized int size() {
    return entries.size();
  }

  String instance() {
    return instance;
  }

  Duration slowQueryThreshold() {
    return slowQueryThreshold;
  }

  /** {@return the entries, latest first} */
  synchronized List<Entry> entries() {
    List<Entry> result = new ArrayList<>(entries);
    Collections.reverse(result);
    return result;
  }

  synchronized Optional<Entry> find(long id) {
    return entries.stream().filter(entry -> entry.id() == id).findFirst();
  }

  synchronized long version() {
    return version;
  }

  /** Waits until the version differs from a known one or the timeout elapses. */
  synchronized long awaitChange(long knownVersion, Duration timeout) throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (version == knownVersion) {
      long remainingMillis = (deadline - System.nanoTime()) / 1_000_000;
      if (remainingMillis <= 0) {
        break;
      }
      wait(remainingMillis);
    }
    return version;
  }

  private void changed() {
    version++;
    notifyAll();
  }

  private static long weigh(RecordedRequest request) {
    long result =
        WEIGHT_PER_REQUEST
            + (long) WEIGHT_PER_EXECUTION * request.measurement().executions().size();
    for (ShapeStatistics statistics : request.measurement().shapes()) {
      result += WEIGHT_PER_SHAPE + 2L * statistics.shape().text().map(String::length).orElse(0);
    }
    return result;
  }
}

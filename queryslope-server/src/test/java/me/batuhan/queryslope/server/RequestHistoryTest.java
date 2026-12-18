package me.batuhan.queryslope.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RequestHistoryTest {

  @Test
  void shouldDropTheOldestRequestsBeyondTheMaximum() throws Exception {
    RequestHistory history = new RequestHistory(3, 5, Duration.ofMillis(100));
    for (int i = 0; i < 10; i++) {
      history.add(Requests.withQueries("/orders", 1));
    }

    assertThat(history.entries()).extracting(RequestHistory.Entry::id).containsExactly(10L, 9L, 8L);
    assertThat(history.find(7)).isEmpty();
    assertThat(history.find(8)).isPresent();
  }

  @Test
  void shouldBoundTheMemoryOfRequestsWithLargeStatements() throws Exception {
    RequestHistory history = new RequestHistory(1_000_000, 5, Duration.ofMillis(100));
    RecordedRequest large = Requests.withDistinctStatements("/export", 90, 9_000);
    for (int i = 0; i < 100; i++) {
      history.add(large);
    }

    long retainedCharacters =
        history.entries().stream()
            .flatMap(entry -> entry.request().measurement().shapes().stream())
            .mapToLong(shape -> shape.shape().text().map(String::length).orElse(0))
            .sum();
    assertThat(history.size()).isBetween(1, 99);
    assertThat(2 * retainedCharacters).isLessThanOrEqualTo(RequestHistory.MAX_WEIGHT);
  }

  @Test
  void shouldContinueNumberingAfterTheHistoryWasCleared() throws Exception {
    RequestHistory history = new RequestHistory(10, 5, Duration.ofMillis(100));
    history.add(Requests.withQueries("/orders", 1));
    history.clear();
    history.add(Requests.withQueries("/orders", 1));

    assertThat(history.entries()).extracting(RequestHistory.Entry::id).containsExactly(2L);
  }

  @Test
  void shouldReturnAfterTheTimeoutWithoutChanges() throws Exception {
    RequestHistory history = new RequestHistory(10, 5, Duration.ofMillis(100));

    assertThat(history.awaitChange(history.version(), Duration.ofMillis(20)))
        .isEqualTo(history.version());
  }

  @Test
  void shouldRejectInvalidLimits() {
    assertThatIllegalArgumentException().isThrownBy(() -> new RequestHistory(0, 5, Duration.ZERO));
    assertThatIllegalArgumentException().isThrownBy(() -> new RequestHistory(10, 1, Duration.ZERO));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new RequestHistory(10, 5, Duration.ofMillis(-1)));
  }
}

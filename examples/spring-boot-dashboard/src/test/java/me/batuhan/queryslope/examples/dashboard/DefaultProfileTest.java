package me.batuhan.queryslope.examples.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import me.batuhan.queryslope.server.RequestHistory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class DefaultProfileTest {

  @Test
  void shouldNotRecordRequestsWithoutTheLocalProfile(
      @Autowired ObjectProvider<RequestHistory> history) {
    assertThat(history.getIfAvailable()).isNull();
  }
}

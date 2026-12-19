package me.batuhan.queryslope.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class StandalonePageTest {

  private static final String HOSTILE =
      "{\"text\": \"</script><script>alert(1)</script><!-- {{script}} $1 \\\\ &amp;\"}";

  @Test
  void shouldKeepDataInsideItsElement() {
    String page = StandalonePage.render(HOSTILE);

    assertThat(page)
        .contains("{\"text\": \"\\u003c/script\\u003e\\u003cscript\\u003ealert(1)")
        .contains("{{script}} $1 \\\\ \\u0026amp;")
        .doesNotContain("<!--")
        .containsOnlyOnce("<script>")
        .contains("<script type=\"application/json\" id=\"queryslope-data\">");
  }

  @Test
  void shouldAllowOnlyTheEmbeddedScript() throws Exception {
    String page = StandalonePage.render("{}");
    int start = page.lastIndexOf("<script>") + "<script>".length();
    String script = page.substring(start, page.indexOf("</script>", start));
    byte[] digest =
        MessageDigest.getInstance("SHA-256").digest(script.getBytes(StandardCharsets.UTF_8));

    assertThat(page)
        .contains("default-src 'none'; img-src data:; connect-src 'none';")
        .contains("script-src 'sha256-" + Base64.getEncoder().encodeToString(digest) + "'")
        .doesNotContain("unsafe-inline");
  }

  @Test
  void shouldNotReferenceOtherFiles() {
    assertThat(StandalonePage.render("{}"))
        .doesNotContainPattern("(src|href)=\"(?!#|data:)")
        .doesNotContain("@import", "url(", "fetch(", "EventSource", "innerHTML", "import ");
  }

  @Test
  void shouldConnectTheServedPageToItsServerOnly() {
    assertThat(ServedPage.render())
        .contains("default-src 'none'; img-src data:; connect-src 'self';")
        .doesNotContain("unsafe-inline", "id=\"queryslope-data\"", "innerHTML", "{{");
  }
}

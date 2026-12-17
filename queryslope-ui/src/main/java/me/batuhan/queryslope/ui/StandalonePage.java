package me.batuhan.queryslope.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds a single HTML file that opens without a server.
 *
 * <p>Browsers block requests and modules for local files, so styles, script and data are embedded.
 * The content security policy allows exactly the embedded script and forbids every request.
 *
 * @since 1.0.0
 */
public final class StandalonePage {

  private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

  private StandalonePage() {}

  /**
   * Renders the page.
   *
   * @param json a JSON document, which may contain arbitrary text in its strings
   */
  public static String render(String json) {
    String style = resource("queryslope.css");
    String script = resource("data.js") + resource("app.js");
    String policy =
        "default-src 'none'; style-src '"
            + hash(style)
            + "'; script-src '"
            + hash(script)
            + "'; base-uri 'none'; form-action 'none'";
    Map<String, String> values =
        Map.of("policy", policy, "style", style, "script", script, "data", embed(json));
    // One pass, so that placeholders in the data are not replaced.
    return PLACEHOLDER
        .matcher(resource("standalone.html"))
        .replaceAll(match -> Matcher.quoteReplacement(values.get(match.group(1))));
  }

  /** JSON contains these characters only in strings, where the escape has the same meaning. */
  private static String embed(String json) {
    return json.replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026");
  }

  private static String resource(String name) {
    try (InputStream stream = StandalonePage.class.getResourceAsStream(name)) {
      if (stream == null) {
        throw new IllegalStateException("The resource " + name + " is missing");
      }
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String hash(String content) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
      return "sha256-" + Base64.getEncoder().encodeToString(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform must provide SHA-256", e);
    }
  }
}

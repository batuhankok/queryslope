package me.batuhan.queryslope.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Assembles the files of the interface to one page. */
final class PageTemplate {

  private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

  private PageTemplate() {}

  /**
   * Renders the page.
   *
   * @param source the script that provides the data
   * @param connections the origins that the page may send requests to
   * @param data an element with embedded data, or an empty string
   */
  static String render(String source, String connections, String data) {
    String style = resource("queryslope.css");
    StringBuilder script = new StringBuilder("(() => {\n\"use strict\";\n");
    for (String file :
        List.of(source, "dom.js", "charts.js", "requests.js", "tests.js", "app.js")) {
      script.append(resource(file));
    }
    script.append("})();\n");
    String policy =
        "default-src 'none'; img-src data:; connect-src "
            + connections
            + "; style-src '"
            + hash(style)
            + "'; script-src '"
            + hash(script.toString())
            + "'; base-uri 'none'; form-action 'none'";
    Map<String, String> values =
        Map.of(
            "policy", policy,
            "icon", base64(resource("icon.svg").getBytes(StandardCharsets.UTF_8)),
            "style", style,
            "script", script.toString(),
            "data", data);
    // One pass, so that placeholders in the data are not replaced.
    return PLACEHOLDER
        .matcher(resource("page.html"))
        .replaceAll(match -> Matcher.quoteReplacement(values.get(match.group(1))));
  }

  private static String resource(String name) {
    try (InputStream stream = PageTemplate.class.getResourceAsStream(name)) {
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
      return "sha256-" + base64(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform must provide SHA-256", e);
    }
  }

  private static String base64(byte[] content) {
    return Base64.getEncoder().encodeToString(content);
  }
}

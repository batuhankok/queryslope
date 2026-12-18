package me.batuhan.queryslope.ui;

/**
 * Builds a single HTML file that opens without a server.
 *
 * <p>Browsers block requests and modules for local files, so styles, script and data are embedded.
 * The content security policy allows exactly the embedded script and forbids every request.
 *
 * @since 1.0.0
 */
public final class StandalonePage {

  private StandalonePage() {}

  /**
   * Renders the page.
   *
   * @param json a JSON document, which may contain arbitrary text in its strings
   */
  public static String render(String json) {
    String data =
        "<script type=\"application/json\" id=\"queryslope-data\">" + embed(json) + "</script>\n";
    return PageTemplate.render("embedded-source.js", "'none'", data);
  }

  /** JSON contains these characters only in strings, where the escape has the same meaning. */
  private static String embed(String json) {
    return json.replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026");
  }
}

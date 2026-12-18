package me.batuhan.queryslope.ui;

/**
 * The page of a local server. It loads its data from paths below {@code api/}, relative to its own
 * address.
 *
 * @since 1.0.0
 */
public final class ServedPage {

  private static final String PAGE = PageTemplate.render("served-source.js", "'self'", "");

  private ServedPage() {}

  /** {@return the page, which is the same for every request} */
  public static String render() {
    return PAGE;
  }
}

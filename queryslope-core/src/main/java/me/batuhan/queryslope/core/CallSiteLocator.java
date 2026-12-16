package me.batuhan.queryslope.core;

import java.util.List;
import java.util.Optional;

/** Finds the innermost application frame on the current stack. */
final class CallSiteLocator {

  record Location(String className, String methodName, int lineNumber) {}

  /** Keeps the cost bounded for recursive or deeply nested callers. */
  private static final int MAX_FRAMES = 512;

  private static final StackWalker WALKER = StackWalker.getInstance();

  private CallSiteLocator() {}

  static Optional<Location> locate(List<String> packages) {
    return WALKER.walk(frames ->
        frames
            .limit(MAX_FRAMES)
            .filter(frame -> isApplicationClass(frame.getClassName(), packages))
            .findFirst()
            .map(frame ->
                new Location(frame.getClassName(), frame.getMethodName(), frame.getLineNumber())));
  }

  private static boolean isApplicationClass(String className, List<String> packages) {
    // Proxies are generated into the package of the application class they extend.
    if (className.contains("$$")
        || className.contains("$Proxy")
        || className.contains("$HibernateProxy")) {
      return false;
    }
    for (String name : packages) {
      if (className.length() > name.length()
          && className.startsWith(name)
          && className.charAt(name.length()) == '.') {
        return true;
      }
    }
    return false;
  }
}

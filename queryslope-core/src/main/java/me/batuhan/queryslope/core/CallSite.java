package me.batuhan.queryslope.core;

/**
 * The innermost application method on the stack when a statement was executed.
 *
 * <p>With lazy loading this is the code that touched the relation, not the code that ran the first
 * query.
 *
 * @param className the binary class name
 * @param methodName the method name, which may be synthetic for lambda expressions
 * @param lineNumber the line number, or a negative number if the class has no line information
 * @param executions the number of executions attributed to this location
 * @since 1.0.0
 */
public record CallSite(String className, String methodName, int lineNumber, long executions) {

  /** Formats the location like a stack trace element. */
  @Override
  public String toString() {
    String simpleName = className.substring(className.lastIndexOf('.') + 1);
    int nested = simpleName.indexOf('$');
    String file = (nested > 0 ? simpleName.substring(0, nested) : simpleName) + ".java";
    return className
        + "."
        + methodName
        + "("
        + file
        + (lineNumber >= 0 ? ":" + lineNumber : "")
        + ")";
  }
}

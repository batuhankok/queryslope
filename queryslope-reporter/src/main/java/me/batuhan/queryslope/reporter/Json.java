package me.batuhan.queryslope.reporter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads and writes JSON without adding a library to the classpath of applications, where Jackson
 * versions often conflict. Values are maps, lists, strings, {@code Integer}, {@code Long}, {@code
 * Double}, {@code Boolean} and null.
 *
 * <p>This class is shared by the modules of QuerySlope and is not intended for applications.
 *
 * @since 1.0.0
 */
public final class Json {

  /** Reports nest less than ten levels. The limit protects the stack. */
  private static final int MAX_DEPTH = 50;

  private final String text;
  private int position;
  private int depth;

  private Json(String text) {
    this.text = text;
  }

  /** Parses a document and rejects duplicate names, which parsers interpret differently. */
  static Object parse(String text) throws InvalidReportException {
    Json json = new Json(text);
    Object value = json.value();
    json.skipWhitespace();
    if (json.position < text.length()) {
      throw json.error("Unexpected content after the document");
    }
    return value;
  }

  /** Renders a value with indentation. The order of maps is kept. */
  public static String write(Object value) {
    StringBuilder out = new StringBuilder();
    write(value, out, 0);
    return out.append('\n').toString();
  }

  private static void write(Object value, StringBuilder out, int indent) {
    if (value instanceof Map<?, ?> map) {
      writeAll(map.entrySet(), '{', '}', out, indent, isLeaf(map.values()));
    } else if (value instanceof List<?> list) {
      writeAll(list, '[', ']', out, indent, isLeaf(list));
    } else if (value instanceof Map.Entry<?, ?> entry) {
      quote((String) entry.getKey(), out);
      out.append(": ");
      write(entry.getValue(), out, indent);
    } else if (value instanceof String string) {
      quote(string, out);
    } else if (value == null
        || value instanceof Long
        || value instanceof Integer
        || value instanceof Boolean
        || (value instanceof Double number && Double.isFinite(number))) {
      out.append(value);
    } else {
      throw new IllegalArgumentException("Cannot write " + value.getClass().getName() + " as JSON");
    }
  }

  private static void writeAll(
      Iterable<?> items, char open, char close, StringBuilder out, int indent, boolean singleLine) {
    out.append(open);
    String separator = "";
    for (Object item : items) {
      out.append(separator);
      if (!singleLine) {
        out.append('\n').append("  ".repeat(indent + 1));
      }
      write(item, out, indent + 1);
      separator = singleLine ? ", " : ",";
    }
    if (!singleLine) {
      out.append('\n').append("  ".repeat(indent));
    }
    out.append(close);
  }

  /**
   * Keeps short collections of numbers on one line, which makes differences between baselines
   * readable.
   */
  private static boolean isLeaf(Iterable<?> values) {
    for (Object value : values) {
      if (!(value instanceof Number)) {
        return false;
      }
    }
    return true;
  }

  private static void quote(String value, StringBuilder out) {
    out.append('"');
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        default -> {
          // Line separators end a line in old JavaScript engines, and lone surrogates cannot be
          // encoded.
          if (c < ' ' || c == 0x7f || c == 0x2028 || c == 0x2029 || isLoneSurrogate(value, i)) {
            out.append(String.format("\\u%04x", (int) c));
          } else {
            out.append(c);
          }
        }
      }
    }
    out.append('"');
  }

  private static boolean isLoneSurrogate(String value, int index) {
    char c = value.charAt(index);
    if (Character.isHighSurrogate(c)) {
      return index + 1 == value.length() || !Character.isLowSurrogate(value.charAt(index + 1));
    }
    return Character.isLowSurrogate(c)
        && (index == 0 || !Character.isHighSurrogate(value.charAt(index - 1)));
  }

  private Object value() throws InvalidReportException {
    skipWhitespace();
    char c = peek();
    return switch (c) {
      case '{' -> object();
      case '[' -> array();
      case '"' -> string();
      case 't' -> literal("true", Boolean.TRUE);
      case 'f' -> literal("false", Boolean.FALSE);
      case 'n' -> literal("null", null);
      default -> number();
    };
  }

  private Map<String, Object> object() throws InvalidReportException {
    Map<String, Object> result = new LinkedHashMap<>();
    enter();
    if (!closes('}')) {
      do {
        skipWhitespace();
        if (peek() != '"') {
          throw error("Expected a name");
        }
        String name = string();
        skipWhitespace();
        expect(':');
        if (result.containsKey(name)) {
          throw error("Duplicate name");
        }
        result.put(name, value());
      } while (continues('}'));
    }
    depth--;
    return result;
  }

  private List<Object> array() throws InvalidReportException {
    List<Object> result = new ArrayList<>();
    enter();
    if (!closes(']')) {
      do {
        result.add(value());
      } while (continues(']'));
    }
    depth--;
    return result;
  }

  private void enter() throws InvalidReportException {
    position++;
    if (++depth > MAX_DEPTH) {
      throw error("Too many nested levels");
    }
  }

  private boolean closes(char end) throws InvalidReportException {
    skipWhitespace();
    if (peek() != end) {
      return false;
    }
    position++;
    return true;
  }

  private boolean continues(char end) throws InvalidReportException {
    if (closes(end)) {
      return false;
    }
    expect(',');
    return true;
  }

  private String string() throws InvalidReportException {
    StringBuilder result = new StringBuilder();
    position++;
    while (true) {
      char c = peek();
      position++;
      if (c == '"') {
        return result.toString();
      }
      if (c < ' ') {
        throw error("Unescaped control character");
      }
      result.append(c == '\\' ? escape() : c);
    }
  }

  private char escape() throws InvalidReportException {
    char c = peek();
    position++;
    return switch (c) {
      case '"', '\\', '/' -> c;
      case 'b' -> '\b';
      case 'f' -> '\f';
      case 'n' -> '\n';
      case 'r' -> '\r';
      case 't' -> '\t';
      case 'u' -> unicode();
      default -> throw error("Invalid escape sequence");
    };
  }

  private char unicode() throws InvalidReportException {
    int code = 0;
    for (int i = 0; i < 4; i++) {
      int digit = Character.digit(peek(), 16);
      if (digit < 0) {
        throw error("Invalid escape sequence");
      }
      code = code * 16 + digit;
      position++;
    }
    return (char) code;
  }

  private Object literal(String word, Object value) throws InvalidReportException {
    if (!text.startsWith(word, position)) {
      throw error("Unexpected character");
    }
    position += word.length();
    return value;
  }

  private Object number() throws InvalidReportException {
    int start = position;
    while (position < text.length() && "+-.0123456789eE".indexOf(text.charAt(position)) >= 0) {
      position++;
    }
    String number = text.substring(start, position);
    if (!number.matches("-?(0|[1-9]\\d{0,18})(\\.\\d{1,30})?([eE][+-]?\\d{1,3})?")) {
      position = start;
      throw error("Unexpected character or number");
    }
    try {
      if (number.matches("-?\\d+")) {
        return Long.valueOf(number);
      }
      double value = Double.parseDouble(number);
      if (Double.isFinite(value)) {
        return value;
      }
    } catch (NumberFormatException e) {
      // Reported below together with infinite values.
    }
    throw error("Number out of range");
  }

  private void expect(char expected) throws InvalidReportException {
    if (peek() != expected) {
      throw error("Expected '" + expected + "'");
    }
    position++;
  }

  private char peek() throws InvalidReportException {
    if (position >= text.length()) {
      throw error("Unexpected end");
    }
    return text.charAt(position);
  }

  private void skipWhitespace() {
    while (position < text.length() && " \t\r\n".indexOf(text.charAt(position)) >= 0) {
      position++;
    }
  }

  private InvalidReportException error(String message) {
    int line =
        1
            + (int)
                text.substring(0, Math.min(position, text.length()))
                    .chars()
                    .filter(c -> c == '\n')
                    .count();
    return new InvalidReportException(message + " in line " + line);
  }
}

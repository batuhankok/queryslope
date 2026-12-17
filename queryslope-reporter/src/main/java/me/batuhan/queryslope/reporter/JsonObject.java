package me.batuhan.queryslope.reporter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeMap;

/** Typed access to the members of a parsed object. Unknown members are ignored. */
final class JsonObject {

  interface Reader<T> {
    T read(JsonObject object) throws InvalidReportException;
  }

  private final Map<?, ?> members;
  private final String path;

  private JsonObject(Map<?, ?> members, String path) {
    this.members = members;
    this.path = path;
  }

  static JsonObject of(Object value, String path) throws InvalidReportException {
    if (value instanceof Map<?, ?> map) {
      return new JsonObject(map, path);
    }
    throw new InvalidReportException("Expected an object at " + path);
  }

  String string(String name) throws InvalidReportException {
    return require(name, optionalString(name));
  }

  Optional<String> optionalString(String name) throws InvalidReportException {
    return optional(name, String.class);
  }

  boolean bool(String name) throws InvalidReportException {
    return require(name, optional(name, Boolean.class));
  }

  /** Reads a count or duration, which is never negative. */
  long number(String name) throws InvalidReportException {
    return nonNegative(name, require(name, optional(name, Long.class)));
  }

  OptionalLong optionalNumber(String name) throws InvalidReportException {
    Optional<Long> value = optional(name, Long.class);
    return value.isPresent()
        ? OptionalLong.of(nonNegative(name, value.get()))
        : OptionalLong.empty();
  }

  int integer(String name) throws InvalidReportException {
    return toInt(name, number(name));
  }

  double decimal(String name) throws InvalidReportException {
    return require(name, optional(name, Number.class)).doubleValue();
  }

  boolean has(String name) {
    return members.get(name) != null;
  }

  <T extends Enum<T>> T constant(String name, Class<T> type) throws InvalidReportException {
    return toConstant(name, string(name), type);
  }

  <T> Optional<T> optionalObject(String name, Reader<T> reader) throws InvalidReportException {
    Object value = members.get(name);
    return value == null ? Optional.empty() : Optional.of(reader.read(of(value, at(name))));
  }

  <T> List<T> objects(String name, Reader<T> reader) throws InvalidReportException {
    List<T> result = new ArrayList<>();
    List<?> values = list(name);
    for (int i = 0; i < values.size(); i++) {
      result.add(reader.read(of(values.get(i), at(name) + "[" + i + "]")));
    }
    return result;
  }

  /** Reads a list of strings, which is empty if the member is absent. */
  List<String> strings(String name) throws InvalidReportException {
    return has(name) ? elements(name, String.class) : List.of();
  }

  List<Long> numbers(String name) throws InvalidReportException {
    List<Long> values = elements(name, Long.class);
    for (Long value : values) {
      nonNegative(name, value);
    }
    return values;
  }

  TreeMap<String, Integer> integersByName(String name) throws InvalidReportException {
    TreeMap<String, Integer> result = new TreeMap<>();
    if (has(name)) {
      JsonObject object = of(members.get(name), at(name));
      for (Object key : object.members.keySet()) {
        result.put((String) key, object.integer((String) key));
      }
    }
    return result;
  }

  TreeMap<String, List<String>> stringsByName(String name) throws InvalidReportException {
    TreeMap<String, List<String>> result = new TreeMap<>();
    if (has(name)) {
      JsonObject object = of(members.get(name), at(name));
      for (Object key : object.members.keySet()) {
        result.put((String) key, object.strings((String) key));
      }
    }
    return result;
  }

  <T extends Enum<T>> TreeMap<T, Long> numbersByConstant(String name, Class<T> type)
      throws InvalidReportException {
    TreeMap<T, Long> result = new TreeMap<>();
    JsonObject object = of(members.get(name), at(name));
    for (Object key : object.members.keySet()) {
      result.put(toConstant(name, (String) key, type), object.number((String) key));
    }
    return result;
  }

  InvalidReportException invalid(String problem) {
    return new InvalidReportException(problem + " at " + path);
  }

  private <T> List<T> elements(String name, Class<T> type) throws InvalidReportException {
    List<T> result = new ArrayList<>();
    for (Object value : list(name)) {
      if (!type.isInstance(value)) {
        throw unexpected(name);
      }
      result.add(type.cast(value));
    }
    return result;
  }

  private List<?> list(String name) throws InvalidReportException {
    if (members.get(name) instanceof List<?> list) {
      return list;
    }
    throw unexpected(name);
  }

  private <T> Optional<T> optional(String name, Class<T> type) throws InvalidReportException {
    Object value = members.get(name);
    if (value != null && !type.isInstance(value)) {
      throw unexpected(name);
    }
    return Optional.ofNullable(type.cast(value));
  }

  private <T> T require(String name, Optional<T> value) throws InvalidReportException {
    return value.orElseThrow(() -> unexpected(name));
  }

  private long nonNegative(String name, long value) throws InvalidReportException {
    if (value < 0) {
      throw unexpected(name);
    }
    return value;
  }

  private int toInt(String name, long value) throws InvalidReportException {
    if (value > Integer.MAX_VALUE) {
      throw unexpected(name);
    }
    return (int) value;
  }

  private <T extends Enum<T>> T toConstant(String name, String value, Class<T> type)
      throws InvalidReportException {
    try {
      return Enum.valueOf(type, value);
    } catch (IllegalArgumentException e) {
      throw unexpected(name);
    }
  }

  private InvalidReportException unexpected(String name) {
    return new InvalidReportException("Missing or invalid value at " + at(name));
  }

  private String at(String name) {
    return path + "." + name;
  }
}

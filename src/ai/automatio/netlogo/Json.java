package ai.automatio.netlogo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads and writes JSON as Map, List, String, Double, Boolean and null, so that the extension needs no other jar. */
final class Json {
  private final String text;
  private int at;

  private Json(String text) {
    this.text = text;
  }

  static Object read(String text) {
    Json json = new Json(text);
    Object value = json.value(0);
    if (json.next() != 0) throw json.wrong();
    return value;
  }

  private IllegalArgumentException wrong() {
    return new IllegalArgumentException("not JSON at character " + at);
  }

  /** The next character that is no space, 0 at the end. */
  private char next() {
    while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
    return at < text.length() ? text.charAt(at) : 0;
  }

  private void expect(char c) {
    if (next() != c) throw wrong();
    at++;
  }

  private Object value(int depth) {
    if (depth > 100) throw wrong();
    char c = next();
    if (c == '{') {
      Map<String, Object> map = new LinkedHashMap<>();
      at++;
      if (next() != '}') {
        do {
          if (next() != '"') throw wrong();
          String name = string();
          expect(':');
          map.put(name, value(depth + 1));
        } while (more('}'));
      }
      at++;
      return map;
    }
    if (c == '[') {
      List<Object> list = new ArrayList<>();
      at++;
      if (next() != ']') {
        do list.add(value(depth + 1)); while (more(']'));
      }
      at++;
      return list;
    }
    if (c == '"') return string();
    for (Object[] word : new Object[][] {{"true", true}, {"false", false}, {"null", null}}) {
      if (text.startsWith((String) word[0], at)) {
        at += ((String) word[0]).length();
        return word[1];
      }
    }
    int from = at;
    while (at < text.length() && "+-.eE0123456789".indexOf(text.charAt(at)) >= 0) at++;
    try {
      return Double.valueOf(text.substring(from, at));
    } catch (NumberFormatException problem) {
      throw wrong();
    }
  }

  private boolean more(char end) {
    char c = next();
    if (c == ',') at++;
    else if (c != end) throw wrong();
    return c == ',';
  }

  private String string() {
    StringBuilder out = new StringBuilder();
    for (at++; at < text.length(); at++) {
      char c = text.charAt(at);
      if (c == '"') {
        at++;
        return out.toString();
      }
      if (c == '\\') {
        if (++at >= text.length()) break;
        c = text.charAt(at);
        int known = "bfnrt".indexOf(c);
        if (known >= 0) {
          c = "\b\f\n\r\t".charAt(known);
        } else if (c == 'u') {
          if (at + 4 >= text.length()) break;
          try {
            c = (char) Integer.parseInt(text.substring(at + 1, at + 5), 16);
          } catch (NumberFormatException problem) {
            throw wrong();
          }
          at += 4;
        }
      }
      out.append(c);
    }
    throw wrong();
  }

  static String write(Object value) {
    StringBuilder out = new StringBuilder();
    write(value, out, "");
    return out.toString();
  }

  private static void write(Object value, StringBuilder out, String indent) {
    if (value instanceof Map) {
      String inner = indent + "  ";
      String before = "{\n";
      for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
        out.append(before).append(inner);
        write(entry.getKey(), out, inner);
        out.append(": ");
        write(entry.getValue(), out, inner);
        before = ",\n";
      }
      out.append('\n').append(indent).append('}');
    } else if (value instanceof List) {
      // A list that holds other lists or maps gets a line for each, a row of values stays on one.
      boolean rows = ((List<?>) value).stream().anyMatch(item -> item instanceof Map || item instanceof List);
      String inner = indent + "  ";
      String before = rows ? "[\n" + inner : "[";
      for (Object item : (List<?>) value) {
        out.append(before);
        write(item, out, inner);
        before = rows ? ",\n" + inner : ", ";
      }
      if (((List<?>) value).isEmpty()) out.append('[');
      out.append(rows ? "\n" + indent + "]" : "]");
    } else if (value instanceof String) {
      out.append('"');
      for (char c : ((String) value).toCharArray()) {
        if (c == '"' || c == '\\') out.append('\\').append(c);
        else if (c == '\n') out.append("\\n");
        else if (c < ' ') out.append(String.format("\\u%04x", (int) c));
        else out.append(c);
      }
      out.append('"');
    } else if (value instanceof Double && (Double) value == Math.rint((Double) value) && Math.abs((Double) value) < 1e15) {
      out.append(((Double) value).longValue());
    } else {
      out.append(value);
    }
  }
}

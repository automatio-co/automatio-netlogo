package ai.automatio.netlogo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.nlogo.api.Argument;
import org.nlogo.api.Command;
import org.nlogo.api.Context;
import org.nlogo.api.DefaultClassManager;
import org.nlogo.api.ExtensionException;
import org.nlogo.api.LogoListBuilder;
import org.nlogo.api.PrimitiveManager;
import org.nlogo.api.Reporter;
import org.nlogo.core.LogoList;
import org.nlogo.core.Syntax;
import org.nlogo.core.SyntaxJ;

/**
 * Questions on the web from a model. An answer is kept in the file automatio-answers.json beside the model, and the
 * same question gets the same answer from there: a model that is run a thousand times asks once and stays repeatable.
 */
public final class AutomatioExtension extends DefaultClassManager {
  static final String VERSION = "1.0.0";
  private static final String FILE = "automatio-answers.json";

  /** Answers that cannot be written down, because the model is not saved yet or its folder is read-only. */
  private final List<Object> unsaved = new ArrayList<>();

  /** The questions asked since automatio:forget, null when it was never used: only these may be answered from the file. */
  private Set<Object> since;

  private String key;
  private int asked, most = 20;
  private double credits;

  @Override
  public void load(PrimitiveManager primitives) {
    int string = Syntax.StringType(), list = Syntax.ListType(), number = Syntax.NumberType();
    primitives.addPrimitive("ask", reporter(SyntaxJ.reporterSyntax(new int[] {string}, string),
        (args, context) -> ask(args[0].getString(), null, context)));
    primitives.addPrimitive("ask-table", reporter(SyntaxJ.reporterSyntax(new int[] {string, list}, list),
        (args, context) -> ask(args[0].getString(), columns(args[1].getList()), context)));
    primitives.addPrimitive("credits", reporter(SyntaxJ.reporterSyntax(number), (args, context) -> credits));
    primitives.addPrimitive("set-key", command(SyntaxJ.commandSyntax(new int[] {string}),
        (args, context) -> key = args[0].getString().trim()));
    primitives.addPrimitive("set-max-questions", command(SyntaxJ.commandSyntax(new int[] {number}),
        (args, context) -> most = args[0].getIntValue()));
    primitives.addPrimitive("forget", command(SyntaxJ.commandSyntax(), (args, context) -> since = new HashSet<>()));
  }

  private interface Work {
    Object run(Argument[] args, Context context) throws ExtensionException, org.nlogo.api.LogoException;
  }

  private static Reporter reporter(Syntax syntax, Work work) {
    return new Reporter() {
      @Override
      public Syntax getSyntax() {
        return syntax;
      }

      @Override
      public Object report(Argument[] args, Context context) throws ExtensionException {
        return work.run(args, context);
      }
    };
  }

  private static Command command(Syntax syntax, Work work) {
    return new Command() {
      @Override
      public Syntax getSyntax() {
        return syntax;
      }

      @Override
      public void perform(Argument[] args, Context context) throws ExtensionException {
        work.run(args, context);
      }
    };
  }

  private static List<Object> columns(LogoList list) throws ExtensionException {
    List<Object> names = new ArrayList<>();
    for (Object name : list.javaIterable()) {
      if (!(name instanceof String)) throw new ExtensionException("the columns have to be a list of strings");
      names.add(name);
    }
    if (names.isEmpty()) throw new ExtensionException("ask-table needs at least one column");
    return names;
  }

  private Object ask(String question, List<Object> columns, Context context) throws ExtensionException {
    if (question.isBlank()) throw new ExtensionException("the question is empty");
    Path file = file(context);
    // BehaviorSpace runs copies of the model side by side, each with its own copy of this class. An interned string is
    // the one object they share, so the first asks and the others read its answer.
    synchronized (("automatio " + file).intern()) {
      // Put down before the question is sent: when it fails, the old answer is used again the next time.
      if (since == null || !since.add(List.of(question, columns == null ? "" : columns))) {
        for (List<Object> answers : List.of(unsaved, read(file))) {
          for (Object entry : answers) {
            if (same((Map<?, ?>) entry, question, columns)) {
              credits = 0;
              return logo(((Map<?, ?>) entry).get("answer"), columns);
            }
          }
        }
      }
      if (asked >= most) {
        throw new ExtensionException("no more than " + most + " new questions until the model is opened again, see automatio:set-max-questions");
      }
      String key = key();
      asked++;
      Object answer;
      double cost;
      try {
        Web.Answer reply = Web.ask(goal(question, columns), key);
        cost = reply.credits;
        credits = cost;
        answer = columns == null ? reply.text : table(reply.text, columns.size());
      } catch (InterruptedException halt) {
        Thread.currentThread().interrupt(); // NetLogo stops the procedure right after this
        return columns == null ? "" : new LogoListBuilder().toLogoList();
      } catch (IOException problem) {
        throw new ExtensionException(problem.getMessage());
      }
      Map<String, Object> entry = new LinkedHashMap<>();
      entry.put("question", question);
      if (columns != null) entry.put("columns", columns);
      entry.put("answer", answer);
      entry.put("asked", LocalDate.now().toString());
      entry.put("credits", cost);
      keep(file, entry);
      return logo(answer, columns);
    }
  }

  private static boolean same(Map<?, ?> entry, Object question, Object columns) {
    return question.equals(entry.get("question")) && (columns == null ? !entry.containsKey("columns") : columns.equals(entry.get("columns")));
  }

  private static String goal(String question, List<Object> columns) {
    if (columns == null) {
      return question + "\n\nAnswer in the language of the question, in plain text without Markdown, in at most 600 characters.";
    }
    return question + "\n\nAnswer with one JSON array and nothing else: no Markdown, no text around it. Each row is an array of "
        + columns.size() + " values in the order of these columns: " + Json.write(columns)
        + ". Write numbers as JSON numbers without units or separators for thousands. Write null for a value you did not find,"
        + " never a guess. At most 100 rows.";
  }

  private static List<?> table(String text, int width) throws IOException {
    List<?> rows;
    try {
      rows = (List<?>) Json.read(text.substring(text.indexOf('['), text.lastIndexOf(']') + 1));
      for (Object row : rows) {
        if (((List<?>) row).size() != width) throw new IllegalArgumentException();
        for (Object cell : (List<?>) row) if (cell instanceof List || cell instanceof Map) throw new IllegalArgumentException();
      }
    } catch (IllegalArgumentException | ClassCastException | IndexOutOfBoundsException problem) {
      throw new IOException("the answer is not a table: " + text.substring(0, Math.min(text.length(), 200)));
    }
    return rows;
  }

  /** NetLogo knows no null: a value that was not found is an empty string. */
  private static Object logo(Object value, List<Object> columns) {
    if (columns == null) return value;
    LogoListBuilder rows = new LogoListBuilder();
    for (Object row : (List<?>) value) {
      LogoListBuilder cells = new LogoListBuilder();
      for (Object cell : (List<?>) row) cells.add(cell == null ? "" : cell);
      rows.add(cells.toLogoList());
    }
    return rows.toLogoList();
  }

  private String key() throws ExtensionException {
    if (key != null && !key.isEmpty()) return key;
    String value = System.getenv("AUTOMATIO_API_KEY");
    Path file = Paths.get(System.getProperty("user.home"), "automatio-key.txt");
    try {
      if ((value == null || value.isBlank()) && Files.isRegularFile(file)) value = Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException problem) {
      throw new ExtensionException("the file " + file + " cannot be read");
    }
    if (value == null || value.isBlank()) {
      throw new ExtensionException("no API key. Make one at automatio.ai and put it in the file " + file);
    }
    return value.replace("\uFEFF", "").trim();
  }

  /** Beside the model, null for a model that has not been saved. */
  private static Path file(Context context) {
    String folder = context.workspace().getModelDir();
    return folder == null ? null : Paths.get(folder, FILE);
  }

  private static List<Object> read(Path file) throws ExtensionException {
    if (file == null || !Files.isRegularFile(file)) return new ArrayList<>();
    try {
      List<Object> answers = new ArrayList<>((List<?>) Json.read(Files.readString(file, StandardCharsets.UTF_8)));
      for (Object entry : answers) ((Map<?, ?>) entry).size();
      return answers;
    } catch (IOException | IllegalArgumentException | ClassCastException problem) {
      // To go on here would write over a file somebody may have edited.
      throw new ExtensionException("the file " + file + " cannot be read. Repair it, or delete it to ask again");
    }
  }

  private void keep(Path file, Map<String, Object> entry) throws ExtensionException {
    unsaved.removeIf(old -> same((Map<?, ?>) old, entry.get("question"), entry.get("columns")));
    if (file != null) {
      List<Object> answers = read(file);
      answers.removeIf(old -> same((Map<?, ?>) old, entry.get("question"), entry.get("columns")));
      answers.add(entry);
      try {
        Files.writeString(file, Json.write(answers) + "\n", StandardCharsets.UTF_8);
        return;
      } catch (IOException problem) {
        // Kept until the model is closed.
      }
    }
    unsaved.add(entry);
  }
}

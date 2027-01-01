import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.nlogo.headless.HeadlessWorkspace;

/** Works the extension in NetLogo itself, without a window. Arguments: the demo model, the picture to write. Without: the real server. */
public class Test {
  static int failed;
  static HeadlessWorkspace w;

  static void check(String name, String seen, String wanted) {
    boolean good = seen.equals(wanted) || wanted.endsWith("*") && seen.startsWith(wanted.substring(0, wanted.length() - 1));
    if (!good) failed++;
    System.out.println((good ? "ok    " : "FAIL  ") + name + (good ? "" : "   saw: " + seen));
  }

  /** What a reporter says, as it would be printed, or the message of its error. */
  static String say(String reporter) {
    try {
      return String.valueOf(w.report("(word " + reporter + ")"));
    } catch (Throwable problem) {
      return "ERROR " + problem.getMessage();
    }
  }

  static void open(Path folder) throws Exception {
    if (w != null) w.dispose();
    w = HeadlessWorkspace.newInstance();
    w.silent_$eq(true);
    w.initForTesting(5, "extensions [ automatio ] globals [ done ]");
    if (folder != null) w.setModelPath(folder.resolve("model.nlogox").toString());
  }

  public static void main(String[] args) {
    try {
      if (args.length == 0) real();
      else all(args);
    } catch (Throwable problem) {
      problem.printStackTrace();
      failed++;
    }
    System.out.println(failed == 0 ? "DONE: all passed" : "DONE: " + failed + " failed");
    System.exit(failed == 0 ? 0 : 1);
  }

  /** Against automatio.ai itself. */
  static void real() throws Exception {
    open(null);
    w.command("automatio:set-key \"wrong\"");
    check("the real server refuses a wrong key", say("automatio:ask \"KEY\""), "ERROR Extension exception: the API key was refused*");
  }

  static void all(String[] args) throws Exception {
    Path folder = Files.createTempDirectory("model"), file = folder.resolve("automatio-answers.json");
    String cafe = "Caf\u00e9 \"Zur Br\u00fccke\"\nopens at 9 \u20ac.";
    open(folder);
    check("an answer", say("automatio:ask \"Where is \\\"coffee\\\" in K\u00f6ln?\""), cafe);
    check("its cost", say("automatio:credits"), "57");
    check("the same question again", say("automatio:ask \"Where is \\\"coffee\\\" in K\u00f6ln?\""), cafe);
    check("costs nothing", say("automatio:credits"), "0");
    String rivers = "automatio:ask-table \"Rivers\" [\"river\" \"length in km\"]", list = "[[Volga 3531] [Danube 2850] [Ural 2428] [Dnieper 2201] [Don 1870] [Caf\u00e9 ]]";
    check("a table", say(rivers), list);
    check("numbers are numbers", say("sum map last but-last " + rivers), "12880");
    check("a value that was not found", say("((last last " + rivers + ") = \"\")"), "true");
    check("other columns are another question", say("automatio:ask-table \"Rivers\" [\"river\" \"length in miles\"]"), list);
    check("and text is another one", say("automatio:ask \"Rivers\""), cafe);
    check("no table", say("automatio:ask-table \"NOTABLE\" [\"a\"]"), "ERROR Extension exception: the answer is not a table: I found nothing.*");
    check("a run that fails", say("automatio:ask \"ENDS\""), "ERROR Extension exception: no answer, the run ended as failed*");
    check("no credits", say("automatio:ask \"EMPTY\""), "ERROR Extension exception: the Automatio account has no credits left*");
    check("one lost look is no problem", say("automatio:ask \"SHAKY\""), cafe);
    check("a server that breaks", say("automatio:ask \"LOST\""), "ERROR Extension exception: automatio.ai answered with 502*");
    check("an empty question", say("automatio:ask \" \""), "ERROR Extension exception: the question is empty*");
    check("no columns", say("automatio:ask-table \"Rivers\" []"), "ERROR Extension exception: ask-table needs at least one column*");
    check("columns that are no words", say("automatio:ask-table \"Rivers\" [1]"), "ERROR Extension exception: the columns have to be a list of strings*");
    w.command("automatio:set-max-questions 9");
    check("the limit", say("automatio:ask \"OVER\""), "ERROR Extension exception: no more than 9 new questions*");
    check("known answers still come", say(rivers), list);

    open(folder);
    check("the answers are there when the model is opened again", say(rivers) + say("automatio:credits"), list + "0");
    w.command("automatio:set-key \"wrong\"");
    check("a wrong key", say("automatio:ask \"KEY\""), "ERROR Extension exception: the API key was refused*");
    w.command("automatio:set-key \"wr\u00f6ng\\n\u20ac\"");
    check("a key that cannot be one", say("automatio:ask \"KEY\""), "ERROR Extension exception: the API key was refused*");

    Thread runner = new Thread(() -> {
      try {
        w.command("automatio:set-key \"test-key\" set done 1 let x automatio:ask \"HALT\" set done 2");
      } catch (Throwable halted) {
        System.out.println("      halted with " + halted.getClass().getSimpleName());
      }
    });
    runner.start();
    Thread.sleep(2000);
    long since = System.currentTimeMillis();
    w.halt();
    runner.interrupt();
    runner.join(10000);
    check("Halt stops the wait at once", String.valueOf(!runner.isAlive() && System.currentTimeMillis() - since < 1500), "true");
    check("and the procedure", say("done"), "1");
    check("and nothing is kept", String.valueOf(Files.readString(file).contains("HALT")), "false");

    w.command("automatio:set-key \"wrong\" automatio:forget");
    check("forget asks again", say(rivers), "ERROR Extension exception: the API key was refused*");
    check("and keeps the old answer when that fails", say(rivers) + say("automatio:credits"), list + "0");
    w.command("automatio:set-key \"test-key\" automatio:forget");
    check("or puts the new one in its place", say(rivers) + say("automatio:credits") + Files.readString(file).split("length in km", -1).length, list + "572");
    Files.writeString(file, "[{\"question\": \"Rivers\", oops");
    check("a broken file is not written over", say(rivers), "ERROR Extension exception: the file " + file + " cannot be read*");

    open(null);
    check("a model that is not saved yet", say(rivers) + say(rivers) + say("automatio:credits"), list + list + "0");

    w.dispose();
    w = HeadlessWorkspace.newInstance();
    w.silent_$eq(true);
    w.open(args[0], true);
    w.command("setup");
    check("the demo draws its 12 countries without a question", say("count countries") + " " + say("automatio:credits"), "12 0");
    w.exportView(args[1], "PNG");
    check("its picture", String.valueOf(new File(args[1]).length() > 5000), "true");
    w.dispose();
  }
}

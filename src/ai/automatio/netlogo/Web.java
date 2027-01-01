package ai.automatio.netlogo;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One question to automatio.ai: start a run, look every four seconds until it has ended. */
final class Web {
  private static final int POLL_MS = 4000;
  private static final int WAIT_MS = 300000;
  // Only the tests set this property.
  private static final String SERVER = System.getProperty("automatio.server", "https://automatio.ai");

  private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

  /** A fault that may be gone at the next try. */
  private static class Later extends IOException {
    private static final long serialVersionUID = 1;

    Later(String message) {
      super(message);
    }
  }

  static final class Answer {
    final String text;
    final double credits;

    Answer(String text, double credits) {
      this.text = text;
      this.credits = credits;
    }
  }

  private Web() {}

  static Answer ask(String goal, String key) throws IOException, InterruptedException {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("goal", goal);
    body.put("idempotencyKey", "netlogo-" + UUID.randomUUID());
    Object job = send("/agent", key, Json.write(body)).get("jobId");
    if (!(job instanceof String)) throw new IOException("automatio.ai did not start the question");
    long since = System.currentTimeMillis();
    for (int misses = 0; ; ) {
      Thread.sleep(POLL_MS);
      if (System.currentTimeMillis() - since > WAIT_MS) throw new IOException("no answer after five minutes");
      Map<?, ?> reply;
      try {
        reply = send("/agent/" + job, key, null);
        misses = 0;
      } catch (Later later) {
        if (++misses >= 5) throw later;
        continue;
      }
      if ("running".equals(reply.get("status"))) continue;
      Object result = reply.get("result"), credits = reply.get("creditsSpent");
      if (!"completed".equals(reply.get("status")) || !(result instanceof String) || ((String) result).isBlank()) {
        throw new IOException("no answer, the run ended as " + reply.get("status"));
      }
      return new Answer((String) result, credits instanceof Double ? (Double) credits : 0);
    }
  }

  private static Map<?, ?> send(String path, String key, String body) throws IOException, InterruptedException {
    HttpRequest.Builder request;
    try {
      request = HttpRequest.newBuilder(URI.create(SERVER + "/api/v1" + path)).timeout(Duration.ofSeconds(30))
          .header("Authorization", "Bearer " + key).header("User-Agent", "automatio-netlogo/" + AutomatioExtension.VERSION)
          .header("Accept", "application/json");
    } catch (IllegalArgumentException problem) {
      throw new IOException("the API key was refused"); // it holds characters that no key has
    }
    if (body != null) {
      request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
    }
    HttpResponse<String> reply;
    try {
      reply = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    } catch (IOException problem) {
      throw new Later("no connection to automatio.ai");
    }
    int status = reply.statusCode();
    if (status == 401 || status == 403) throw new IOException("the API key was refused");
    if (status == 402) throw new IOException("the Automatio account has no credits left");
    if (status == 429) throw new Later("too many requests, try again later");
    if (status >= 300) throw new Later("automatio.ai answered with " + status);
    try {
      return (Map<?, ?>) Json.read(reply.body());
    } catch (IllegalArgumentException | ClassCastException problem) {
      throw new Later("an answer of automatio.ai that cannot be read");
    }
  }
}

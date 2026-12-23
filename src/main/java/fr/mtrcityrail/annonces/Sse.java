package fr.mtrcityrail.annonces;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;

/** Écoute en continu une adresse Firebase et se reconnecte toute seule. */
public final class Sse implements AutoCloseable {
    public interface Handler { void put(String path, String json, boolean first); }

    static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.ALWAYS).connectTimeout(Duration.ofSeconds(10)).build();
    private static final ScheduledExecutorService WATCH = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "mtr-watch"));

    private final String url;
    private final Handler handler;
    private final Thread thread;
    private final ScheduledFuture<?> watchdog;
    private volatile boolean closed;
    private volatile InputStream stream;
    private volatile long lastData = System.currentTimeMillis();

    static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    public Sse(String path, Handler handler) {
        this.url = Ids.DB + "/" + path + ".json";
        this.handler = handler;
        this.thread = daemon(this::run, "mtr-sse " + path);
        this.watchdog = WATCH.scheduleAtFixedRate(() -> {   // Firebase envoie un signe de vie toutes les 30 s
            if (System.currentTimeMillis() - lastData > 70_000) closeStream();
        }, 20, 20, TimeUnit.SECONDS);
        this.thread.start();
    }

    private void run() {
        while (!closed) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("Accept", "text/event-stream").build();
                HttpResponse<InputStream> res = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
                lastData = System.currentTimeMillis();
                stream = res.body();
                try (BufferedReader in = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    if (res.statusCode() != 200) throw new IOException("Firebase a répondu " + res.statusCode());
                    String line, event = "";
                    boolean first = true;
                    while (!closed && (line = in.readLine()) != null) {
                        lastData = System.currentTimeMillis();
                        if (line.startsWith("event:")) event = line.substring(6).trim();
                        else if (line.startsWith("data:") && event.equals("put")) {
                            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(line.substring(5)).getAsJsonObject();
                            handler.put(o.get("path").getAsString(), o.get("data").toString(), first);
                            first = false;
                        }
                    }
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                if (!closed) org.slf4j.LoggerFactory.getLogger("mtrannonces").warn("Connexion perdue ({}) : {}", url, e.toString());
            }
            try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
        }
    }

    private void closeStream() {
        InputStream s = stream;
        if (s != null) try { s.close(); } catch (IOException ignored) {}
    }

    @Override public void close() {
        closed = true;
        watchdog.cancel(false);
        closeStream();
        thread.interrupt();
    }
}

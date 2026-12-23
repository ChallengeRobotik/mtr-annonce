package fr.mtrcityrail.annonces;

import com.google.gson.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;

/** Côté serveur : écoute le site pour chaque station équipée et prévient les joueurs. */
public final class StationHub {
    private static final class Station {
        Sse cmd, mic;
        String lastCmd = "";
        String session;
    }
    private static final class Live {
        Sse sse;
        final Set<String> stations = new HashSet<>();
    }

    private final MinecraftServer server;
    private final Map<String, Station> stations = new HashMap<>();
    private final Map<String, Live> lives = new HashMap<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> Sse.daemon(r, "mtr-presence"));

    public StationHub(MinecraftServer server) {
        this.server = server;
        // Signale au panneau du site que les stations sont connectées
        timer.scheduleAtFixedRate(() -> server.execute(this::beat), 2, 20, TimeUnit.SECONDS);
    }

    private void beat() {
        for (String id : stations.keySet()) {
            HttpRequest req = HttpRequest.newBuilder(URI.create(Ids.DB + "/presence/" + id + ".json"))
                    .PUT(HttpRequest.BodyPublishers.ofString("" + System.currentTimeMillis())).build();
            Sse.HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding());
        }
    }

    /** À appeler quand un haut-parleur est ajouté, modifié ou cassé. */
    public void refresh() {
        Set<String> wanted = new HashSet<>();
        SpeakerData.get(server).speakers.values().forEach(s -> wanted.add(s.station()));
        for (Iterator<Map.Entry<String, Station>> it = stations.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Station> e = it.next();
            if (wanted.contains(e.getKey())) continue;
            e.getValue().cmd.close();
            e.getValue().mic.close();
            leave(e.getKey(), e.getValue());
            it.remove();
        }
        for (String id : wanted) {
            if (stations.containsKey(id)) continue;
            Station st = new Station();
            stations.put(id, st);
            st.cmd = new Sse("cmd/" + id, (path, json, first) -> server.execute(() -> onCommand(id, st, json, first)));
            st.mic = new Sse("rtc/" + id + "/mc", (path, json, first) -> server.execute(() -> onMic(id, st, json, first)));
        }
    }

    private void onCommand(String id, Station st, String json, boolean first) {
        if (stations.get(id) != st) return;
        JsonElement el = JsonParser.parseString(json);
        if (!el.isJsonObject() || !el.getAsJsonObject().has("i") || !el.getAsJsonObject().has("f")) return;
        String cmdId = el.getAsJsonObject().get("i").getAsString();
        boolean old = first || cmdId.equals(st.lastCmd);   // on ne rejoue pas l'ancienne annonce au démarrage
        st.lastCmd = cmdId;
        if (old) return;
        JsonElement f = el.getAsJsonObject().get("f");
        List<String> files = new ArrayList<>();
        if (f.isJsonArray()) f.getAsJsonArray().forEach(x -> files.add(x.getAsString()));
        else f.getAsJsonObject().entrySet().forEach(x -> files.add(x.getValue().getAsString()));
        files.removeIf(n -> !(n.matches("db:[-\\w]+") || (n.endsWith(".mp3") && !n.contains("/") && !n.contains("\\"))));
        if (files.isEmpty()) return;
        Net.Announce msg = new Net.Announce(cmdId, id, files);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Net.send(p, msg);
    }

    private void onMic(String id, Station st, String json, boolean first) {
        if (stations.get(id) != st) return;
        JsonElement el = JsonParser.parseString(json);
        String session = el.isJsonPrimitive() ? el.getAsString() : null;
        if (session != null && !session.matches("[-\\w]+")) session = null;
        if (Objects.equals(session, st.session)) return;
        leave(id, st);
        st.session = session;
        if (session == null) return;
        Live live = lives.get(session);
        if (live == null) {
            live = new Live();
            lives.put(session, live);
            Live ref = live;
            String ses = session;
            live.sse = new Sse("rtc/_mc/" + ses, (path, data, initial) -> {
                if (initial && first) return;   // vieux son resté dans la base
                server.execute(() -> onChunks(ses, ref, path, data));
            });
        }
        live.stations.add(id);
    }

    private void leave(String id, Station st) {
        String ses = st.session;
        st.session = null;
        if (ses == null) return;
        // Délai pour laisser arriver les derniers morceaux de voix
        timer.schedule(() -> server.execute(() -> {
            Live live = lives.get(ses);
            Station now = stations.get(id);
            if (live == null || (now != null && ses.equals(now.session))) return;
            live.stations.remove(id);
            if (live.stations.isEmpty()) { live.sse.close(); lives.remove(ses); }
        }), 3, TimeUnit.SECONDS);
    }

    private void onChunks(String session, Live live, String path, String json) {
        if (lives.get(session) != live) return;
        JsonElement el = JsonParser.parseString(json);
        if (el.isJsonPrimitive()) sendChunk(session, live, el.getAsString());
        else if (el.isJsonObject() && path.equals("/")) {
            TreeMap<Integer, String> sorted = new TreeMap<>();
            el.getAsJsonObject().entrySet().forEach(e -> sorted.put(Integer.parseInt(e.getKey().substring(1)), e.getValue().getAsString()));
            sorted.values().forEach(v -> sendChunk(session, live, v));
        }
    }

    private void sendChunk(String session, Live live, String base64) {
        byte[] data = Base64.getDecoder().decode(base64);
        if (data.length > 30_000) return;
        Net.Voice msg = new Net.Voice(session, data);
        Collection<SpeakerData.Speaker> all = SpeakerData.get(server).speakers.values();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            String dim = p.level().dimension().location().toString();
            boolean inside = all.stream().anyMatch(s -> live.stations.contains(s.station()) && s.dim().equals(dim)
                    && p.distanceToSqr(s.pos().getCenter()) <= (double) s.range() * s.range());
            if (inside) Net.send(p, msg);
        }
    }

    public void close() {
        timer.shutdownNow();
        stations.values().forEach(s -> { s.cmd.close(); s.mic.close(); });
        lives.values().forEach(l -> l.sse.close());
        stations.clear();
        lives.clear();
    }
}

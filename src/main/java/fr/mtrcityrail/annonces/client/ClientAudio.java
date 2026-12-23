package fr.mtrcityrail.annonces.client;

import com.google.gson.JsonParser;
import fr.mtrcityrail.annonces.Ids;
import fr.mtrcityrail.annonces.MtrMod;
import fr.mtrcityrail.annonces.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.openal.AL10;
import org.slf4j.LoggerFactory;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** Côté joueur : télécharge et joue les annonces, au même volume dans toute la zone. */
@Mod.EventBusSubscriber(modid = MtrMod.ID, value = Dist.CLIENT)
public final class ClientAudio {
    private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS)
            .connectTimeout(Duration.ofSeconds(10)).build();
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mtr-audio");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, AudioDecoder.Pcm> CACHE = new ConcurrentHashMap<>();
    private static final List<String> STANDARD = List.of("Ile De France Mobilités Jingle 2026.mp3",
            "Annonce RATP Pickpocket.mp3", "Annonce sonore Fin ticket t+.mp3");

    private static List<Net.Zone> zones = List.of();
    private static final Map<String, Playing> ANNOUNCES = new HashMap<>();
    private static final Map<String, Playing> LIVES = new HashMap<>();

    /** Une source sonore en cours de lecture. */
    private static final class Playing {
        final Set<String> stations = new HashSet<>();
        final Deque<AudioDecoder.Pcm> pending = new ArrayDeque<>();
        final boolean live;
        boolean loading;
        int source = -1, waited = 0, idle = 0;

        Playing(boolean live) { this.live = live; }

        boolean tick(float gain) {
            if (source != -1 && !AL10.alIsSource(source)) source = -1;   // périphérique audio changé
            if (live && source == -1 && pending.size() < 2 && ++waited < 16) return true;   // petite réserve
            if (source == -1) {
                if (pending.isEmpty()) return loading || (live && ++idle < 100);
                source = AL10.alGenSources();
                AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                AL10.alSource3f(source, AL10.AL_POSITION, 0, 0, 0);
                AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0);
            }
            for (int n = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED); n > 0; n--)
                AL10.alDeleteBuffers(AL10.alSourceUnqueueBuffers(source));
            for (AudioDecoder.Pcm p; (p = pending.poll()) != null; idle = 0) {
                int b = AL10.alGenBuffers();
                AL10.alBufferData(b, p.channels() == 2 ? AL10.AL_FORMAT_STEREO16 : AL10.AL_FORMAT_MONO16, p.samples(), p.rate());
                AL10.alSourceQueueBuffers(source, b);
            }
            AL10.alSourcef(source, AL10.AL_GAIN, gain);
            boolean playing = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING;
            if (!playing && AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) > 0) {
                AL10.alSourcePlay(source);
                return true;
            }
            return playing || loading || (live && ++idle < 100);
        }

        void stop() {
            if (source == -1 || !AL10.alIsSource(source)) return;
            AL10.alSourceStop(source);
            for (int n = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED); n > 0; n--)
                AL10.alDeleteBuffers(AL10.alSourceUnqueueBuffers(source));
            AL10.alDeleteSources(source);
            source = -1;
        }
    }

    public static void zones(List<Net.Zone> list) {
        zones = list;
        if (!list.isEmpty()) STANDARD.forEach(f -> LOADER.execute(() -> load(f)));   // préchargement
    }

    public static void announce(Net.Announce m) {
        Playing p = ANNOUNCES.get(m.id());
        if (p != null) { p.stations.add(m.station()); return; }   // même annonce sur plusieurs stations : une seule fois
        Playing np = new Playing(false);
        np.stations.add(m.station());
        np.loading = true;
        ANNOUNCES.put(m.id(), np);
        LOADER.execute(() -> {
            List<AudioDecoder.Pcm> loaded = m.files().stream().map(ClientAudio::load).filter(Objects::nonNull).toList();
            Minecraft.getInstance().execute(() -> { np.pending.addAll(loaded); np.loading = false; });
        });
    }

    public static void voice(Net.Voice m) {
        LIVES.computeIfAbsent(m.session(), k -> new Playing(true))
                .pending.add(new AudioDecoder.Pcm(AudioDecoder.muLaw(m.data()), 1, 16000));
    }

    private static byte[] get(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build();
        HttpResponse<byte[]> res = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() != 200) throw new IllegalStateException("erreur " + res.statusCode());
        return res.body();
    }

    private static AudioDecoder.Pcm load(String file) {
        AudioDecoder.Pcm cached = CACHE.get(file);
        if (cached != null) return cached;
        try {
            byte[] data;
            if (file.startsWith("db:")) {   // annonce importée sur le site
                String json = new String(get(Ids.DB + "/sounddata/" + file.substring(3) + ".json"), StandardCharsets.UTF_8);
                String dataUrl = JsonParser.parseString(json).getAsString();
                data = Base64.getDecoder().decode(dataUrl.substring(dataUrl.indexOf(',') + 1));
            } else {
                data = get(Ids.SITE + URLEncoder.encode(file, StandardCharsets.UTF_8).replace("+", "%20"));
            }
            AudioDecoder.Pcm pcm = AudioDecoder.decode(data);
            if (CACHE.size() > 30) CACHE.clear();
            CACHE.put(file, pcm);
            return pcm;
        } catch (Exception e) {
            LoggerFactory.getLogger("mtrannonces").warn("Annonce illisible : {} ({})", file, e.toString());
            return null;
        }
    }

    private static boolean inside(Set<String> stations) {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        String dim = p.level().dimension().location().toString();
        return zones.stream().anyMatch(z -> stations.contains(z.station()) && z.dim().equals(dim)
                && p.distanceToSqr(z.pos().getCenter()) <= (double) z.range() * z.range());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        float volume = Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.RECORDS);
        ANNOUNCES.values().removeIf(p -> { boolean keep = p.tick(inside(p.stations) ? volume : 0); if (!keep) p.stop(); return !keep; });
        LIVES.values().removeIf(p -> { boolean keep = p.tick(volume); if (!keep) p.stop(); return !keep; });
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        ANNOUNCES.values().forEach(Playing::stop);
        LIVES.values().forEach(Playing::stop);
        ANNOUNCES.clear();
        LIVES.clear();
        zones = List.of();
    }
}

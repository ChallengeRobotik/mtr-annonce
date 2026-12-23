package fr.mtrcityrail.annonces;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Liste des haut-parleurs, sauvegardée avec le monde : ils écoutent même si la zone n'est pas chargée. */
public final class SpeakerData extends SavedData {
    public record Speaker(String dim, BlockPos pos, String url, Size size) {
        public String station() { return Ids.stationId(url); }
    }

    public final Map<String, Speaker> speakers = new HashMap<>();

    public static String key(String dim, BlockPos pos) { return dim + "@" + pos.asLong(); }

    public static SpeakerData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(SpeakerData::load, SpeakerData::new, "mtrannonces");
    }

    private static SpeakerData load(CompoundTag tag) {
        SpeakerData d = new SpeakerData();
        for (Tag t : tag.getList("list", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            int old = c.getInt("range");   // blocs posés avec la première version
            Size size = c.contains("rx") ? new Size(c.getInt("rx"), c.getInt("ry"), c.getInt("rz")) : new Size(old, old, old);
            Speaker s = new Speaker(c.getString("dim"), BlockPos.of(c.getLong("pos")), c.getString("url"), size);
            if (s.station() != null) d.speakers.put(key(s.dim(), s.pos()), s);
        }
        return d;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Speaker s : speakers.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("dim", s.dim());
            c.putLong("pos", s.pos().asLong());
            c.putString("url", s.url());
            c.putInt("rx", s.size().x());
            c.putInt("ry", s.size().y());
            c.putInt("rz", s.size().z());
            list.add(c);
        }
        tag.put("list", list);
        return tag;
    }
}

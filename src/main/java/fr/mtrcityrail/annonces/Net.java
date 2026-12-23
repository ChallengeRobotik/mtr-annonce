package fr.mtrcityrail.annonces;

import fr.mtrcityrail.annonces.client.ClientAudio;
import fr.mtrcityrail.annonces.client.ConfigScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.List;

/** Messages échangés entre le serveur et les joueurs. */
public final class Net {
    private static final SimpleChannel CH = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MtrMod.ID, "main"), () -> "1", "1"::equals, "1"::equals);

    public record Zone(String station, String dim, BlockPos pos, int range) {}
    public record Zones(List<Zone> zones) {}
    public record Announce(String id, String station, List<String> files) {}
    public record Voice(String session, byte[] data) {}
    public record Open(BlockPos pos, String url, int range) {}
    public record Save(BlockPos pos, String url, int range) {}

    public static void send(ServerPlayer p, Object msg) { CH.send(PacketDistributor.PLAYER.with(() -> p), msg); }
    public static void toServer(Object msg) { CH.sendToServer(msg); }

    private static void client(Runnable r) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> r.run());
    }

    public static void register() {
        CH.messageBuilder(Zones.class, 0, NetworkDirection.PLAY_TO_CLIENT)
          .encoder((m, b) -> b.writeCollection(m.zones(), (x, z) -> {
              x.writeUtf(z.station()); x.writeUtf(z.dim()); x.writeBlockPos(z.pos()); x.writeVarInt(z.range()); }))
          .decoder(b -> new Zones(b.readList(x -> new Zone(x.readUtf(), x.readUtf(), x.readBlockPos(), x.readVarInt()))))
          .consumerMainThread((m, c) -> client(() -> ClientAudio.zones(m.zones()))).add();

        CH.messageBuilder(Announce.class, 1, NetworkDirection.PLAY_TO_CLIENT)
          .encoder((m, b) -> { b.writeUtf(m.id()); b.writeUtf(m.station()); b.writeCollection(m.files(), FriendlyByteBuf::writeUtf); })
          .decoder(b -> new Announce(b.readUtf(), b.readUtf(), b.readList(FriendlyByteBuf::readUtf)))
          .consumerMainThread((m, c) -> client(() -> ClientAudio.announce(m))).add();

        CH.messageBuilder(Voice.class, 2, NetworkDirection.PLAY_TO_CLIENT)
          .encoder((m, b) -> { b.writeUtf(m.session()); b.writeByteArray(m.data()); })
          .decoder(b -> new Voice(b.readUtf(), b.readByteArray()))
          .consumerMainThread((m, c) -> client(() -> ClientAudio.voice(m))).add();

        CH.messageBuilder(Open.class, 3, NetworkDirection.PLAY_TO_CLIENT)
          .encoder((m, b) -> { b.writeBlockPos(m.pos()); b.writeUtf(m.url()); b.writeVarInt(m.range()); })
          .decoder(b -> new Open(b.readBlockPos(), b.readUtf(), b.readVarInt()))
          .consumerMainThread((m, c) -> client(() -> ConfigScreen.open(m))).add();

        CH.messageBuilder(Save.class, 4, NetworkDirection.PLAY_TO_SERVER)
          .encoder((m, b) -> { b.writeBlockPos(m.pos()); b.writeUtf(m.url()); b.writeVarInt(m.range()); })
          .decoder(b -> new Save(b.readBlockPos(), b.readUtf(), b.readVarInt()))
          .consumerMainThread((m, c) -> MtrMod.save(c.get().getSender(), m)).add();
    }
}

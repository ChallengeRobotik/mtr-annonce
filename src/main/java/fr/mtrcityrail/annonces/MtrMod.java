package fr.mtrcityrail.annonces;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import java.util.List;

@Mod(MtrMod.ID)
public final class MtrMod {
    public static final String ID = "mtrannonces";
    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Block> SPEAKER = BLOCKS.register("haut_parleur", HautParleurBlock::new);
    static final RegistryObject<Item> SPEAKER_ITEM = ITEMS.register("haut_parleur",
            () -> new BlockItem(SPEAKER.get(), new Item.Properties()));

    static StationHub hub;

    public MtrMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(SPEAKER_ITEM);
        });
        Net.register();

        MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent e) -> { hub = new StationHub(e.getServer()); hub.refresh(); });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> { if (hub != null) hub.close(); hub = null; });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Net.send(p, zones(p.server));
        });
        MinecraftForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {   // seuls les OP peuvent le casser
            if (e.getState().is(SPEAKER.get()) && !e.getPlayer().hasPermissions(2)) e.setCanceled(true);
        });
    }

    static Net.Zones zones(MinecraftServer server) {
        List<Net.Zone> list = SpeakerData.get(server).speakers.values().stream()
                .map(s -> new Net.Zone(s.station(), s.dim(), s.pos(), s.range())).toList();
        return new Net.Zones(list);
    }

    static void changed(MinecraftServer server) {
        SpeakerData.get(server).setDirty();
        if (hub != null) hub.refresh();
        Net.Zones z = zones(server);
        server.getPlayerList().getPlayers().forEach(p -> Net.send(p, z));
    }

    static void save(ServerPlayer p, Net.Save m) {
        if (p == null || !p.hasPermissions(2) || !p.level().isLoaded(m.pos())
                || p.distanceToSqr(m.pos().getCenter()) > 100
                || !p.level().getBlockState(m.pos()).is(SPEAKER.get())) return;
        if (Ids.stationId(m.url()) == null) {
            p.sendSystemMessage(Component.literal("§cAdresse refusée. Exemple : " + Ids.SITE + "Berault/1"));
            return;
        }
        String dim = p.level().dimension().location().toString();
        int range = Math.max(1, Math.min(500, m.range()));
        SpeakerData.get(p.server).speakers.put(SpeakerData.key(dim, m.pos()),
                new SpeakerData.Speaker(dim, m.pos().immutable(), m.url().trim(), range));
        changed(p.server);
        p.sendSystemMessage(Component.literal("§aHaut-parleur enregistré (rayon : " + range + " blocs)."));
    }
}

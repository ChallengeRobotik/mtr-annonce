package fr.mtrcityrail.annonces;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.AABB;

/** Zone d'écoute : nombre de blocs de chaque côté du haut-parleur, sur les axes X, Y et Z. */
public record Size(int x, int y, int z) {
    public static final int MAX = 500;
    public static final Size DEFAULT = new Size(30, 10, 30);

    public Size {
        x = Math.max(0, Math.min(MAX, x));
        y = Math.max(0, Math.min(MAX, y));
        z = Math.max(0, Math.min(MAX, z));
    }

    /** La boîte exacte : celle qui est dessinée est celle dans laquelle on entend. */
    public AABB box(BlockPos p) {
        return new AABB(p.getX() - x, p.getY() - y, p.getZ() - z, p.getX() + x + 1, p.getY() + y + 1, p.getZ() + z + 1);
    }

    public void write(FriendlyByteBuf b) { b.writeVarInt(x); b.writeVarInt(y); b.writeVarInt(z); }

    public static Size read(FriendlyByteBuf b) { return new Size(b.readVarInt(), b.readVarInt(), b.readVarInt()); }
}

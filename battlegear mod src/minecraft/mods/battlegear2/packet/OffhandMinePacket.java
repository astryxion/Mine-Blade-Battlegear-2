package mods.battlegear2.packet;

import cpw.mods.fml.common.FMLCommonHandler;
import io.netty.buffer.ByteBuf;
import mods.battlegear2.Battlegear;
import mods.battlegear2.api.core.BattlegearUtils;
import mods.battlegear2.api.core.InventoryPlayerBattle;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

/**
 * Break the looked-at block with the offhand tool.
 * The vanilla dig packet always uses the main hand, so a pickaxe in the offhand never mined.
 */
public final class OffhandMinePacket extends AbstractMBPacket {
    public static final String packetName = "MB2|Mine";
    private int x;
    private int y;
    private int z;

    public OffhandMinePacket() {}

    public OffhandMinePacket(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    public String getChannel() {
        return packetName;
    }

    @Override
    public void write(ByteBuf out) {
        out.writeInt(x);
        out.writeInt(y);
        out.writeInt(z);
    }

    @Override
    public void process(ByteBuf in, EntityPlayer player) {
        try {
            x = in.readInt();
            y = in.readInt();
            z = in.readInt();
        } catch (Exception ignored) {
            return;
        }
        if (!(player instanceof EntityPlayerMP) || !BattlegearUtils.isPlayerInBattlemode(player)) {
            return;
        }
        EntityPlayerMP playerMP = (EntityPlayerMP) player;
        ItemStack offhand = ((InventoryPlayerBattle) playerMP.inventory).getCurrentOffhandWeapon();
        World world = playerMP.worldObj;
        Block block = world.getBlock(x, y, z);
        if (offhand == null || block.isAir(world, x, y, z) || BattlegearUtils.usagePriorAttack(offhand, playerMP, true)) {
            return;
        }
        if (offhand.func_150997_a(block) <= 1.0F) {
            return;
        }
        double reach = playerMP.theItemInWorldManager.getBlockReachDistance() + 1;
        if (playerMP.getDistanceSq(x + 0.5D, y + 0.5D, z + 0.5D) > reach * reach) {
            return;
        }
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server.isBlockProtected(world, x, y, z, playerMP)) {
            return;
        }
        BattlegearUtils.refreshAttributes(playerMP, false);
        boolean broke = playerMP.theItemInWorldManager.tryHarvestBlock(x, y, z);
        BattlegearUtils.refreshAttributes(playerMP, true);
        if (!broke) {
            playerMP.playerNetServerHandler.sendPacket(new S23PacketBlockChange(x, y, z, world));
        } else {
            Battlegear.packetHandler.sendPacketToPlayer(new BattlegearSyncItemPacket(playerMP).generatePacket(), playerMP);
        }
    }
}

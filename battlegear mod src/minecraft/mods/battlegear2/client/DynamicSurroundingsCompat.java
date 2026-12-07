package mods.battlegear2.client;

import cpw.mods.fml.common.Loader;
import mods.battlegear2.api.core.IBattlePlayer;
import mods.battlegear2.api.core.InventoryPlayerBattle;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Dynamic Surroundings only watches the vanilla held item and the main-hand swing.
 * The offhand slot and offhand swing never reach it, so equip and attack sounds stay silent.
 * This asks Dynamic Surroundings for the same sounds it would play for that item in the main hand.
 */
public final class DynamicSurroundingsCompat {
    private static final String MOD_ID = "dsurround";

    private static boolean unavailable;
    private static boolean ready;
    private static Method getEquipSound;
    private static Method getSwingSound;
    private static Method playSoundAtPlayer;
    private static Field enableEquipSound;
    private static Field enableSwingSound;
    private static Field offhandSwinging;
    private static Field offhandSwingInt;

    private Item lastOffhandItem;
    private int lastOffhandSlot = Integer.MIN_VALUE;
    private boolean wasInBattle;
    private int swingProgress;
    private boolean isSwinging;

    public void tick(EntityPlayer player) {
        if (unavailable || player == null || !((IBattlePlayer) player).isBattlemode()) {
            wasInBattle = false;
            lastOffhandSlot = Integer.MIN_VALUE;
            lastOffhandItem = null;
            isSwinging = false;
            swingProgress = 0;
            return;
        }
        if (!ensure()) {
            return;
        }
        try {
            if (enableEquipSound.getBoolean(null)) {
                updateEquip(player);
            }
            if (enableSwingSound.getBoolean(null)) {
                updateSwing(player);
            }
            wasInBattle = true;
        } catch (Throwable ignored) {
            unavailable = true;
        }
    }

    private void updateEquip(EntityPlayer player) throws Exception {
        ItemStack offhand = ((InventoryPlayerBattle) player.inventory).getCurrentOffhandWeapon();
        Item item = offhand != null ? offhand.getItem() : null;
        int slot = player.inventory.currentItem + InventoryPlayerBattle.WEAPON_SETS;
        boolean changed = !wasInBattle || lastOffhandSlot != slot || lastOffhandItem != item;
        if (changed) {
            Object sound = getEquipSound.invoke(null, offhand);
            if (sound != null) {
                playSoundAtPlayer.invoke(null, sound);
            }
            lastOffhandSlot = slot;
            lastOffhandItem = item;
        }
    }

    private void updateSwing(EntityPlayer player) throws Exception {
        boolean swinging = offhandSwinging.getBoolean(player);
        int progress = offhandSwingInt.getInt(player);
        if (swinging && progress > swingProgress) {
            if (!isSwinging && !isHittingBlock()) {
                ItemStack offhand = ((InventoryPlayerBattle) player.inventory).getCurrentOffhandWeapon();
                Object sound = getSwingSound.invoke(null, offhand);
                if (sound != null) {
                    playSoundAtPlayer.invoke(null, sound);
                }
            }
            isSwinging = true;
        } else {
            isSwinging = false;
        }
        swingProgress = progress;
    }

    private static boolean isHittingBlock() {
        MovingObjectPosition target = Minecraft.getMinecraft().objectMouseOver;
        return target != null && target.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK;
    }

    private static boolean ensure() {
        if (ready) {
            return true;
        }
        if (unavailable || !Loader.isModLoaded(MOD_ID)) {
            unavailable = true;
            return false;
        }
        try {
            Class<?> util = Class.forName("org.blockartistry.mod.DynSurround.client.sound.ItemSoundUtil");
            Class<?> effect = Class.forName("org.blockartistry.mod.DynSurround.client.sound.SoundEffect");
            Class<?> manager = Class.forName("org.blockartistry.mod.DynSurround.client.sound.SoundManager");
            Class<?> options = Class.forName("org.blockartistry.mod.DynSurround.ModOptions");
            getEquipSound = util.getMethod("getEquipSound", ItemStack.class);
            getSwingSound = util.getMethod("getSwingSound", ItemStack.class);
            playSoundAtPlayer = manager.getMethod("playSoundAtPlayer", effect);
            enableEquipSound = options.getField("enableEquipSound");
            enableSwingSound = options.getField("enableSwingSound");
            offhandSwinging = EntityPlayer.class.getField("isOffHandSwingInProgress");
            offhandSwingInt = EntityPlayer.class.getField("offHandSwingProgressInt");
            ready = true;
            return true;
        } catch (Throwable ignored) {
            unavailable = true;
            return false;
        }
    }
}

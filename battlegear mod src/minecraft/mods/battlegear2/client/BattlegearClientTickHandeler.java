package mods.battlegear2.client;

import cpw.mods.fml.client.FMLClientHandler;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import cpw.mods.fml.relauncher.Side;
import mods.battlegear2.Battlegear;
import mods.battlegear2.BattlemodeHookContainerClass;
import mods.battlegear2.api.EnchantmentHelper;
import mods.battlegear2.api.PlayerEventChild;
import mods.battlegear2.api.core.BattlegearTranslator;
import mods.battlegear2.api.core.BattlegearUtils;
import mods.battlegear2.api.core.IBattlePlayer;
import mods.battlegear2.api.core.IOffhandRender;
import mods.battlegear2.api.core.InventoryPlayerBattle;
import mods.battlegear2.api.quiver.QuiverArrowRegistry;
import mods.battlegear2.api.shield.IShield;
import mods.battlegear2.api.weapons.IExtendedReachWeapon;
import mods.battlegear2.enchantments.BaseEnchantment;
import mods.battlegear2.packet.BattlegearAnimationPacket;
import mods.battlegear2.packet.BattlegearShieldBlockPacket;
import mods.battlegear2.packet.OffhandMinePacket;
import mods.battlegear2.packet.OffhandPlaceBlockPacket;
import mods.battlegear2.utils.EnumBGAnimations;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import org.lwjgl.input.Keyboard;

import java.lang.reflect.Field;

public final class BattlegearClientTickHandeler {
    private static final int FLASH_MAX = 30;
    private final KeyBinding drawWeapons, special;
    private final Minecraft mc;

    private float blockBar = 1;
    private float partialTick;
    private boolean wasBlocking = false;
    private int previousBattlemode = InventoryPlayerBattle.OFFSET;
    private int previousNormal = 0;
    private int flashTimer;
    private boolean specialDone = false, drawDone = false, inBattle = false;
    private final DynamicSurroundingsCompat surroundings = new DynamicSurroundingsCompat();
    private int mineX = Integer.MIN_VALUE;
    private int mineY;
    private int mineZ;
    private float mineDamage;
    private int mineDelay;
    private int mineSoundTick;
    private static Field equippedProgressField;
    private static Field prevEquippedProgressField;
    public static final BattlegearClientTickHandeler INSTANCE = new BattlegearClientTickHandeler();

    private BattlegearClientTickHandeler(){
        drawWeapons = new KeyBinding("Draw Weapons", Keyboard.KEY_R, "key.categories.gameplay");
        special = new KeyBinding("Special", Keyboard.KEY_Z, "key.categories.gameplay");
        ClientRegistry.registerKeyBinding(drawWeapons);
        ClientRegistry.registerKeyBinding(special);
        mc = FMLClientHandler.instance().getClient();
    }

    @SubscribeEvent
    public void keyDown(TickEvent.ClientTickEvent event) {
        if(Battlegear.battlegearEnabled){
            //null checks to prevent any crash outside the world (and to make sure we have no screen open)
            if (mc.thePlayer != null && mc.theWorld != null && mc.currentScreen == null) {
                EntityClientPlayerMP player = mc.thePlayer;
                if(event.phase == TickEvent.Phase.START) {
                    if (!specialDone && special.getIsKeyPressed() && ((IBattlePlayer) player).getSpecialActionTimer() == 0) {
                        ItemStack quiver = QuiverArrowRegistry.getArrowContainer(player);

                        if (quiver != null) {
                            FMLProxyPacket p = new BattlegearAnimationPacket(EnumBGAnimations.SpecialAction, player).generatePacket();
                            Battlegear.packetHandler.sendPacketToServer(p);
                            ((IBattlePlayer) player).setSpecialActionTimer(2);
                        } else if (((IBattlePlayer) player).isBattlemode()) {
                            ItemStack offhand = ((InventoryPlayerBattle) player.inventory).getCurrentOffhandWeapon();

                            if (offhand != null && offhand.getItem() instanceof IShield) {
                                float shieldBashPenalty = 0.33F - 0.06F * EnchantmentHelper.getEnchantmentLevel(BaseEnchantment.bashWeight, offhand);

                                if (blockBar >= shieldBashPenalty) {
                                    FMLProxyPacket p = new BattlegearAnimationPacket(EnumBGAnimations.SpecialAction, player).generatePacket();
                                    Battlegear.packetHandler.sendPacketToServer(p);
                                    ((IBattlePlayer) player).setSpecialActionTimer(((IShield) offhand.getItem()).getBashTimer(offhand));

                                    blockBar -= shieldBashPenalty;
                                }
                            }
                        }
                        specialDone = true;
                    } else if (specialDone && !special.getIsKeyPressed()) {
                        specialDone = false;
                    }
                    if (!drawDone && drawWeapons.getIsKeyPressed()) {
                        if (((IBattlePlayer) player).isBattlemode()) {
                            previousBattlemode = player.inventory.currentItem;
                            player.inventory.currentItem = previousNormal;
                        } else {
                            previousNormal = player.inventory.currentItem;
                            player.inventory.currentItem = previousBattlemode;
                        }
                        mc.playerController.syncCurrentPlayItem();
                        drawDone = true;
                    } else if (drawDone && !drawWeapons.getIsKeyPressed()) {
                        drawDone = false;
                    }
                    inBattle = ((IBattlePlayer) player).isBattlemode();
                }else {
                    if(inBattle && !((IBattlePlayer) player).isBattlemode()){
                        for (int i = 0; i < InventoryPlayerBattle.WEAPON_SETS; ++i){
                            if (mc.gameSettings.keyBindsHotbar[i].getIsKeyPressed()){
                                previousBattlemode = InventoryPlayerBattle.OFFSET + i;
                            }
                        }
                        player.inventory.currentItem = previousBattlemode;
                        mc.playerController.syncCurrentPlayItem();
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event){
        if(event.player == mc.thePlayer) {
            if (event.phase == TickEvent.Phase.START) {
                tickStart(mc.thePlayer);
            } else {
                tickEnd(mc.thePlayer);
            }
        }
    }

    public void tickStart(EntityPlayer player) {
        BattlegearUtils.releaseWeaponBlock(player);
        keepMainHandStill();
        if(((IBattlePlayer)player).isBattlemode()){
            ItemStack offhand = ((InventoryPlayerBattle) player.inventory).getCurrentOffhandWeapon();
            if(offhand != null){
                if(offhand.getItem() instanceof IShield){
                    if(flashTimer == FLASH_MAX){
                        player.motionY = player.motionY/2;
                    }
                    if(flashTimer > 0){
                        flashTimer --;
                    }
                    if(mc.gameSettings.keyBindUseItem.getIsKeyPressed() && !player.isSwingInProgress){
                        blockBar -= ((IShield) offhand.getItem()).getDecayRate(offhand);
                        if(blockBar > 0){
                            if(!wasBlocking){
                                Battlegear.packetHandler.sendPacketToServer(new BattlegearShieldBlockPacket(true, player).generatePacket());
                            }
                            wasBlocking = true;
                        }else{
                            if(wasBlocking){
                                //Send packet
                                Battlegear.packetHandler.sendPacketToServer(new BattlegearShieldBlockPacket(false, player).generatePacket());
                            }
                            wasBlocking = false;
                            blockBar = 0;
                        }
                    }else{
                        if(wasBlocking){
                            //send packet
                            Battlegear.packetHandler.sendPacketToServer(new BattlegearShieldBlockPacket(false, player).generatePacket());
                        }
                        wasBlocking = false;
                        blockBar += ((IShield) offhand.getItem()).getRecoveryRate(offhand);
                        if(blockBar > 1){
                            blockBar = 1;
                        }
                    }
                }else if(mc.gameSettings.keyBindUseItem.getIsKeyPressed() && mc.rightClickDelayTimer == 4 && !player.isUsingItem()
                        && (BattlegearUtils.usagePriorAttack(offhand, player, true) || offhand.getItem() instanceof ItemHoe)){
                    tryCheckUseItem(offhand, player);
                }
            }
        }
    }

    public void tryCheckUseItem(ItemStack offhand, EntityPlayer player){
        MovingObjectPosition mouseOver = mc.objectMouseOver;
        boolean flag = true;
        if (mouseOver != null && mouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK){
            int j = mouseOver.blockX;
            int k = mouseOver.blockY;
            int l = mouseOver.blockZ;
            if (!player.worldObj.getBlock(j, k, l).isAir(player.worldObj, j, k, l)) {
                final int size = offhand.stackSize;
                int i1 = mouseOver.sideHit;
                PlayerEventChild.UseOffhandItemEvent useItemEvent = new PlayerEventChild.UseOffhandItemEvent(new PlayerInteractEvent(player, PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK, j, k, l, i1, player.worldObj), offhand);
                if (!MinecraftForge.EVENT_BUS.post(useItemEvent)){
                    BattlegearUtils.refreshAttributes(player, false);
                    boolean result = onPlayerPlaceBlock(mc.playerController, player, useItemEvent.offhand, j, k, l, i1, mouseOver.hitVec);
                    BattlegearUtils.refreshAttributes(player, true);
                    if(result) {
                        if (useItemEvent.swingOffhand)
                            BattlegearUtils.sendOffSwingEvent(useItemEvent.event, useItemEvent.offhand);
                        flag = false;
                    }
                }
                if (useItemEvent.offhand.stackSize == 0){
                    BattlegearUtils.setPlayerOffhandItem(player, null);
                }else if (useItemEvent.offhand.stackSize != size || mc.playerController.isInCreativeMode()){
                    ((IOffhandRender)mc.entityRenderer.itemRenderer).battlegear2$setEquippedOffHandProgress(0.0F);
                }
            }
        }
        if (flag){
            offhand = ((InventoryPlayerBattle) player.inventory).getCurrentOffhandWeapon();
            PlayerEventChild.UseOffhandItemEvent useItemEvent = new PlayerEventChild.UseOffhandItemEvent(new PlayerInteractEvent(player, PlayerInteractEvent.Action.RIGHT_CLICK_AIR, 0, 0, 0, -1, player.worldObj), offhand);
            if (offhand != null && !MinecraftForge.EVENT_BUS.post(useItemEvent)){                
				Battlegear.packetHandler.sendPacketToServer(new OffhandPlaceBlockPacket(-1, -1, -1, 255, useItemEvent.offhand, 0.0F, 0.0F, 0.0F).generatePacket());
				if(useItemEvent.event.useItem != Event.Result.DENY){
					BattlegearUtils.refreshAttributes(player, false);
					flag = BattlemodeHookContainerClass.tryUseItem(player, useItemEvent.offhand, Side.CLIENT);
					BattlegearUtils.refreshAttributes(player, true);
				}
                if(flag){
                    if (useItemEvent.swingOffhand)
                        BattlegearUtils.sendOffSwingEvent(useItemEvent.event, useItemEvent.offhand);
                    ((IOffhandRender) mc.entityRenderer.itemRenderer).battlegear2$setEquippedOffHandProgress(0.0F);
                }
            }
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event){
        if(event.phase == TickEvent.Phase.START){
            partialTick = event.renderTickTime;
            if(mc.currentScreen instanceof GuiMainMenu){
                Battlegear.battlegearEnabled = false;
            }
        }
    }

    private boolean onPlayerPlaceBlock(PlayerControllerMP controller, EntityPlayer player, ItemStack offhand, int i, int j, int k, int l, Vec3 hitVec) {
        float f = (float)hitVec.xCoord - (float)i;
        float f1 = (float)hitVec.yCoord - (float)j;
        float f2 = (float)hitVec.zCoord - (float)k;
        boolean flag = false;
        int i1;
        final World worldObj = player.worldObj;
        if (offhand.getItem().onItemUseFirst(offhand, player, worldObj, i, j, k, l, f, f1, f2)){
            return true;
        }
        if (!player.isSneaking() || player.getCurrentEquippedItem() == null || player.getCurrentEquippedItem().getItem().doesSneakBypassUse(worldObj, i, j, k, player)){
            Block b = worldObj.getBlock(i, j, k);
            if (!b.isAir(worldObj, i, j, k) && b.onBlockActivated(worldObj, i, j, k, player, l, f, f1, f2)){
                flag = true;
            }
        }
        if (!flag && offhand.getItem() instanceof ItemBlock){
            ItemBlock itemblock = (ItemBlock)offhand.getItem();
            if (!itemblock.func_150936_a(worldObj, i, j, k, l, player, offhand)){
                return false;
            }
        }
        Battlegear.packetHandler.sendPacketToServer(new OffhandPlaceBlockPacket(i, j, k, l, offhand, f, f1, f2).generatePacket());
        if (flag){
            return true;
        }
        else if (offhand == null){
            return false;
        }
        else{
            if (controller.isInCreativeMode()){
                i1 = offhand.getItemDamage();
                int j1 = offhand.stackSize;
                boolean flag1 = offhand.tryPlaceItemIntoWorld(player, worldObj, i, j, k, l, f, f1, f2);
                offhand.setItemDamage(i1);
                offhand.stackSize = j1;
                return flag1;
            }
            else{
                if (!offhand.tryPlaceItemIntoWorld(player, worldObj, i, j, k, l, f, f1, f2)){
                    return false;
                }
                if (offhand.stackSize <= 0){
                    ForgeEventFactory.onPlayerDestroyItem(player, offhand);
                }
                return true;
            }
        }
    }

    public void tickEnd(EntityPlayer player) {
        mineWithOffhand(player);
        surroundings.tick(player);
        ItemStack offhand = ((InventoryPlayerBattle) player.inventory).getCurrentOffhandWeapon();
        Battlegear.proxy.tryUseDynamicLight(player, offhand);
        //If we use a shield
        if(offhand != null && offhand.getItem() instanceof IShield){
            if(mc.gameSettings.keyBindUseItem.getIsKeyPressed() && !player.isSwingInProgress && blockBar > 0){
                player.motionX = player.motionX/5;
                player.motionZ = player.motionZ/5;
            }
        }

        //If we JUST swung an Item
        if (player.swingProgressInt == 1) {
            ItemStack mainhand = player.getCurrentEquippedItem();
            if (mainhand != null && mainhand.getItem() instanceof IExtendedReachWeapon) {
                float extendedReach = ((IExtendedReachWeapon) mainhand.getItem()).getReachModifierInBlocks(mainhand);
                if(extendedReach > 0){
                    MovingObjectPosition mouseOver = Battlegear.proxy.getMouseOver(partialTick, extendedReach + mc.playerController.getBlockReachDistance());
                    if (mouseOver != null && mouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
                        Entity target = mouseOver.entityHit;
                        if (target instanceof EntityLivingBase && target != player && player.getDistanceToEntity(target) > mc.playerController.getBlockReachDistance()) {
                            if (target.hurtResistantTime != ((EntityLivingBase) target).maxHurtResistantTime) {
                                mc.playerController.attackEntity(player, target);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Right-clicking a block resets the main-hand equip animation, even when that click belongs to the offhand.
     * Put the progress back before the frame is drawn.
     */
    private void keepMainHandStill() {
        if(mc.thePlayer == null || mc.rightClickDelayTimer != 4 || !((IBattlePlayer) mc.thePlayer).isBattlemode() || mc.entityRenderer == null) {
            return;
        }
        ItemStack offhand = ((InventoryPlayerBattle) mc.thePlayer.inventory).getCurrentOffhandWeapon();
        ItemStack mainhand = mc.thePlayer.getCurrentEquippedItem();
        boolean offhandOwnsClick = offhand == null
                || !(BattlegearUtils.usagePriorAttack(offhand, mc.thePlayer, true) || offhand.getItem() instanceof ItemHoe)
                || mainhand == null
                || !BattlegearUtils.usagePriorAttack(mainhand, mc.thePlayer, false);
        if(!offhandOwnsClick) {
            return;
        }
        ItemRenderer renderer = mc.entityRenderer.itemRenderer;
        if(renderer == null || !bindEquipFields(renderer.getClass())) {
            return;
        }
        try {
            float progress = equippedProgressField.getFloat(renderer);
            float previous = prevEquippedProgressField.getFloat(renderer);
            if(progress == 0.0F && previous > 0.0F) {
                equippedProgressField.setFloat(renderer, previous);
            }
        } catch (IllegalAccessException ignored) {
        }
    }

    private static boolean bindEquipFields(Class<?> rendererClass) {
        if(equippedProgressField != null) {
            return true;
        }
        try {
            equippedProgressField = findField(rendererClass, "equippedProgress", "field_78454_c");
            prevEquippedProgressField = findField(rendererClass, "prevEquippedProgress", "field_78451_d");
            equippedProgressField.setAccessible(true);
            prevEquippedProgressField.setAccessible(true);
            return true;
        } catch (NoSuchFieldException ignored) {
            return false;
        }
    }

    private static Field findField(Class<?> type, String devName, String srgName) throws NoSuchFieldException {
        String mapped = BattlegearTranslator.getMapedFieldName(srgName, devName);
        try {
            return type.getDeclaredField(mapped);
        } catch (NoSuchFieldException first) {
            return type.getDeclaredField(mapped.equals(devName) ? srgName : devName);
        }
    }

    /**
     * Tools in the offhand break the block under the crosshair.
     * Swords and empty hands keep swinging. Torches, food, and hoes keep their use.
     */
    private void mineWithOffhand(EntityPlayer player) {
        if(mineDelay > 0) {
            mineDelay--;
        }
        if(!((IBattlePlayer) player).isBattlemode() || player.isSneaking() || !mc.gameSettings.keyBindUseItem.getIsKeyPressed() || player.isUsingItem()) {
            stopMining(player);
            return;
        }
        ItemStack offhand = ((InventoryPlayerBattle) player.inventory).getCurrentOffhandWeapon();
        MovingObjectPosition looked = mc.objectMouseOver;
        if(offhand == null || looked == null || looked.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
                || BattlegearUtils.usagePriorAttack(offhand, player, true) || offhand.getItem() instanceof ItemHoe
                || offhand.getItem() instanceof IShield) {
            stopMining(player);
            return;
        }
        int x = looked.blockX;
        int y = looked.blockY;
        int z = looked.blockZ;
        Block block = player.worldObj.getBlock(x, y, z);
        if(block.isAir(player.worldObj, x, y, z) || offhand.func_150997_a(block) <= 1.0F) {
            stopMining(player);
            return;
        }
        if(mineX != x || mineY != y || mineZ != z) {
            mineX = x;
            mineY = y;
            mineZ = z;
            mineDamage = 0.0F;
            mineSoundTick = 0;
        }
        if(mineDelay > 0) {
            return;
        }
        BattlegearUtils.refreshAttributes(player, false);
        float hardness = block.getPlayerRelativeBlockHardness(player, player.worldObj, x, y, z);
        BattlegearUtils.refreshAttributes(player, true);
        mineDamage += hardness;
        player.worldObj.destroyBlockInWorldPartially(player.getEntityId(), x, y, z, (int) (mineDamage * 10.0F) - 1);
        if(mineSoundTick++ % 4 == 0) {
            player.worldObj.playSound(x + 0.5D, y + 0.5D, z + 0.5D, block.stepSound.getStepResourcePath(),
                    (block.stepSound.getVolume() + 1.0F) / 8.0F, block.stepSound.getPitch() * 0.5F, false);
        }
        mc.effectRenderer.addBlockHitEffects(x, y, z, looked.sideHit);
        if(((IBattlePlayer) player).getOffSwingProgress(1.0F) == 0.0F) {
            ((IBattlePlayer) player).swingOffItem();
        }
        if(mineDamage >= 1.0F) {
            Battlegear.packetHandler.sendPacketToServer(new OffhandMinePacket(x, y, z).generatePacket());
            player.worldObj.destroyBlockInWorldPartially(player.getEntityId(), x, y, z, -1);
            mineDamage = 0.0F;
            mineDelay = 5;
        }
    }

    private void stopMining(EntityPlayer player) {
        if(mineX != Integer.MIN_VALUE) {
            player.worldObj.destroyBlockInWorldPartially(player.getEntityId(), mineX, mineY, mineZ, -1);
        }
        mineX = Integer.MIN_VALUE;
        mineDamage = 0.0F;
        mineSoundTick = 0;
    }

    public static void resetFlash(){
        INSTANCE.flashTimer = FLASH_MAX;
    }

    public static int getFlashTimer(){
        return INSTANCE.flashTimer;
    }

    public static float getBlockTime(){
        return INSTANCE.blockBar;
    }

    public static void reduceBlockTime(float value){
        INSTANCE.blockBar -= value;
    }

    public static float getPartialTick(){
        return INSTANCE.partialTick;
    }

    public static ItemStack getPreviousMainhand(EntityPlayer player){
        return player.inventory.getStackInSlot(INSTANCE.previousBattlemode);
    }

    public static ItemStack getPreviousOffhand(EntityPlayer player){
        return player.inventory.getStackInSlot(INSTANCE.previousBattlemode+InventoryPlayerBattle.WEAPON_SETS);
    }
}

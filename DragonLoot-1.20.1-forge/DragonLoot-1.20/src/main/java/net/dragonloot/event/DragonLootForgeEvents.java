package net.dragonloot.event;

import java.util.List;
import net.dragonloot.DragonLootMain;
import net.dragonloot.init.ConfigInit;
import net.dragonloot.init.ItemInit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonLootMain.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DragonLootForgeEvents {

    // Same range within which a dying dragon flies back to the exit portal (see DragonDeathPhase).
    private static final double EXIT_PORTAL_RANGE = 150.0D;

    private DragonLootForgeEvents() {
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof EnderDragon dragon)) {
            return;
        }

        Level level = dragon.level();
        if (level.isClientSide) {
            return;
        }

        AABB box = new AABB(dragon.blockPosition()).inflate(128.0D);
        List<Player> players = level.getEntitiesOfClass(Player.class, box, player -> player.isAlive() && !player.isSpectator());
        int bonusRolls = players.size() * ConfigInit.CONFIG.additional_scales_per_player;
        Vec3 dropPos = findDropPosition(level, dragon);

        for (int i = 0; i < ConfigInit.CONFIG.scale_minimum_drop_amount; i++) {
            spawnDragonScale(level, dropPos);
        }

        for (int i = 0; i < bonusRolls; i++) {
            if (level.random.nextFloat() <= ConfigInit.CONFIG.additional_scale_drop_chance) {
                spawnDragonScale(level, dropPos);
            }
        }
    }

    // The death event fires on the killing blow, before the exit portal opens. Scales left at the dragon's
    // position can fall into the void, or land in the empty portal bowl where the opened portal covers them
    // and teleports anyone who reaches for them. Drop them on solid ground beside the portal instead.
    private static Vec3 findDropPosition(Level level, EnderDragon dragon) {
        BlockPos podium = EndPodiumFeature.getLocation(dragon.getFightOrigin());
        double dx = dragon.getX() - podium.getX();
        double dz = dragon.getZ() - podium.getZ();
        if (level.dimension() == Level.END && dx * dx + dz * dz <= EXIT_PORTAL_RANGE * EXIT_PORTAL_RANGE) {
            for (int distance = 6; distance <= 12; distance += 2) {
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, podium.relative(direction, distance));
                    if (pos.getY() > level.getMinBuildHeight() && !level.getBlockState(pos).is(Blocks.END_PORTAL)) {
                        return Vec3.atBottomCenterOf(pos);
                    }
                }
            }
        }
        return dragon.position();
    }

    private static void spawnDragonScale(Level level, Vec3 pos) {
        ItemEntity drop = new ItemEntity(level, pos.x, pos.y, pos.z, new ItemStack(ItemInit.DRAGON_SCALE_ITEM.get()));
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
    }
}

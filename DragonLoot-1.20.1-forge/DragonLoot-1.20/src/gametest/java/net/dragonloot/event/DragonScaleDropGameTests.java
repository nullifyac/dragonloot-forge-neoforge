package net.dragonloot.event;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.dragonloot.DragonLootMain;
import net.dragonloot.init.ConfigInit;
import net.dragonloot.init.ItemInit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** Kills real dragons in the real End fight and checks where the scales are once the exit portal has opened. */
@GameTestHolder(DragonLootMain.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DragonScaleDropGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    // The exit portal opens 200 ticks after the dragon starts dying; leave time for items to fall into it.
    private static final int PORTAL_OPEN_DELAY = 300;

    private DragonScaleDropGameTests() {}

    @GameTest(template = "empty", batch = "dragonScalesPerched", timeoutTicks = 2000)
    public static void scalesStayReachableOnEveryPerchedKill(GameTestHelper helper) {
        killPerchedDragon(helper, 1, 3);
    }

    @GameTest(template = "empty", batch = "dragonScalesVoid", timeoutTicks = 2000)
    public static void scalesStayReachableAfterKillOverVoid(GameTestHelper helper) {
        ServerLevel end = prepareEnd(helper);
        EnderDragon dragon = respawnDragon(end);
        int x = 90;
        while (x < 145 && surface(end, x, 0).getY() > end.getMinBuildHeight()) x++;
        check(helper, x < 145, "no void column found near the main island");
        dragon.moveTo(x + 0.5, 90, 0.5, 0, 0);
        kill(helper, end, dragon);
        helper.runAfterDelay(PORTAL_OPEN_DELAY, () -> {
            assertScalesReachable(helper, end, "kill over the void");
            cleanUp(end);
            helper.succeed();
        });
    }

    private static void killPerchedDragon(GameTestHelper helper, int kill, int kills) {
        ServerLevel end = prepareEnd(helper);
        EnderDragon dragon = respawnDragon(end);
        BlockPos top = surface(end, 0, 0);
        dragon.moveTo(top.getX() + 1.1, top.getY(), top.getZ() + 0.9, 0, 0);
        dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
        check(helper, portalBlock(end) == null, "exit portal must be closed during the fight");
        kill(helper, end, dragon);
        helper.runAfterDelay(PORTAL_OPEN_DELAY, () -> {
            check(helper, portalBlock(end) != null, "exit portal did not open after kill " + kill);
            assertScalesReachable(helper, end, "perched kill " + kill);
            cleanUp(end);
            if (kill < kills) {
                killPerchedDragon(helper, kill + 1, kills);
            } else {
                helper.succeed();
            }
        });
    }

    private static void kill(GameTestHelper helper, ServerLevel end, EnderDragon dragon) {
        dragon.hurt(end.damageSources().playerAttack(FakePlayerFactory.getMinecraft(end)), 1_000_000);
        check(helper, scales(end).size() > 0, "killing blow spawned no scales");
    }

    /** Reachable means resting on the ground near the exit portal, but clear of its bowl. */
    private static void assertScalesReachable(GameTestHelper helper, ServerLevel end, String scenario) {
        List<ItemEntity> all = scales(end);
        int reachable = count(all.stream().filter(scale -> {
            double distance = Math.hypot(scale.getX() - 0.5, scale.getZ() - 0.5);
            return scale.onGround() && distance > 4.5 && distance < 16;
        }).toList());
        int expected = ConfigInit.CONFIG.scale_minimum_drop_amount;
        String where = all.stream().map(scale -> scale.blockPosition().toShortString() + " in " + end.getBlockState(scale.blockPosition()).getBlock()).toList().toString();
        String result = scenario + ": " + reachable + " of " + expected + " scales reachable, " + count(all) + " left in the End " + where;
        LOGGER.info("[scale drop test] {}", result);
        check(helper, reachable == expected && count(all) == expected, result);
    }

    private static ServerLevel prepareEnd(GameTestHelper helper) {
        ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
        for (int x = -2; x <= 9; x++) {
            for (int z = -2; z <= 2; z++) end.setChunkForced(x, z, true);
        }
        cleanUp(end);
        return end;
    }

    /** The same steps a crystal respawn ends with: close the exit portal, then create the fight's next dragon. */
    private static EnderDragon respawnDragon(ServerLevel end) {
        try {
            EndDragonFight fight = end.getDragonFight();
            Method exitPortal = EndDragonFight.class.getDeclaredMethod("spawnExitPortal", boolean.class);
            exitPortal.setAccessible(true);
            exitPortal.invoke(fight, false);
            Method create = EndDragonFight.class.getDeclaredMethod("createNewDragon");
            create.setAccessible(true);
            return (EnderDragon) create.invoke(fight);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot start a dragon fight", exception);
        }
    }

    private static BlockPos surface(ServerLevel end, int x, int z) {
        return end.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
    }

    private static BlockPos portalBlock(ServerLevel end) {
        for (BlockPos pos : BlockPos.betweenClosed(-3, end.getMinBuildHeight(), -3, 3, 100, 3)) {
            if (end.getBlockState(pos).is(Blocks.END_PORTAL)) return pos.immutable();
        }
        return null;
    }

    private static List<ItemEntity> scales(ServerLevel level) {
        List<ItemEntity> found = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity item && item.isAlive() && item.getItem().is(ItemInit.DRAGON_SCALE_ITEM.get())) found.add(item);
        }
        return found;
    }

    private static int count(List<ItemEntity> scales) {
        return scales.stream().mapToInt(scale -> scale.getItem().getCount()).sum();
    }

    private static void cleanUp(ServerLevel end) {
        scales(end).forEach(Entity::discard);
        List<Entity> dragons = new ArrayList<>();
        for (Entity entity : end.getAllEntities()) if (entity instanceof EnderDragon) dragons.add(entity);
        dragons.forEach(Entity::discard);
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) helper.fail(message);
    }
}

package com.tranquoc.swifttimber.test;

import com.tranquoc.swifttimber.TreeFeller;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

public class SwiftTimberGameTest {
    private static final BlockState LEAVES = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false);

    // Thân Gỗ sồi 5 khối ở (2, 1..5, 2), tán lá 3x3 quanh hai khối trên cùng.
    private static void oak(GameTestHelper helper, int x, int z) {
        for (int y = 1; y <= 5; y++) {
            helper.setBlock(x, y, z, Blocks.OAK_LOG);
        }
        for (int y = 4; y <= 6; y++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != 0 || dz != 0 || y == 6) {
                        helper.setBlock(x + dx, y, z + dz, LEAVES);
                    }
                }
            }
        }
    }

    @GameTest
    public void naturalTreeIsFoundFromTheCut(GameTestHelper helper) {
        oak(helper, 2, 2);
        helper.setBlock(2, 6, 3, Blocks.BIRCH_LOG); // gỗ khác chạm vào: không lấy
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2)); // chặt khúc thứ hai: khúc dưới cùng ở lại
        List<BlockPos> tree = TreeFeller.findTree(helper.getLevel(), origin, Blocks.OAK_LOG.defaultBlockState(), 255, 4);
        helper.assertTrue(tree.size() == 3, "Logs above the cut, got " + tree.size());
        helper.assertTrue(!tree.contains(helper.absolutePos(new BlockPos(2, 1, 2))), "Stump stays");
        helper.succeed();
    }

    @GameTest
    public void logBuildingIsNotATree(GameTestHelper helper) {
        for (int y = 1; y <= 4; y++) {
            helper.setBlock(1, y, 1, Blocks.OAK_LOG);
        }
        helper.setBlock(2, 4, 1, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true)); // lá người đặt
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.assertTrue(TreeFeller.findTree(helper.getLevel(), origin, Blocks.OAK_LOG.defaultBlockState(), 255, 4).isEmpty(),
                "Log pillar with placed leaves stays");
        helper.succeed();
    }

    @GameTest
    public void woodTypes(GameTestHelper helper) {
        helper.assertTrue(TreeFeller.sameTree(Blocks.OAK_LOG.defaultBlockState(), Blocks.STRIPPED_OAK_WOOD.defaultBlockState()), "Oak family");
        helper.assertTrue(!TreeFeller.sameTree(Blocks.OAK_LOG.defaultBlockState(), Blocks.BIRCH_LOG.defaultBlockState()), "Birch is another tree");
        helper.assertTrue(TreeFeller.sameTree(Blocks.CRIMSON_STEM.defaultBlockState(), Blocks.CRIMSON_HYPHAE.defaultBlockState()), "Crimson stems");
        helper.assertTrue(!TreeFeller.isLog(Blocks.OAK_PLANKS.defaultBlockState()), "Planks are not logs");
        helper.assertTrue(TreeFeller.canFell(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_AXE)), "Axe fells");
        helper.assertTrue(TreeFeller.canFell(net.minecraft.world.item.ItemStack.EMPTY), "Bare hands fell too (early game)");
        helper.assertTrue(!TreeFeller.canFell(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE)), "Pickaxe chops one log");
        helper.succeed();
    }

    @GameTest
    public void orphanLeavesFallButNeighbourKeepsItsOwn(GameTestHelper helper) {
        oak(helper, 2, 2);
        oak(helper, 6, 2); // cây bên cạnh, tán ở x = 5..7, cách tán cây kia một khối
        List<BlockPos> felled = new ArrayList<>();
        for (int y = 1; y <= 5; y++) {
            helper.setBlock(2, y, 2, Blocks.AIR);
            felled.add(helper.absolutePos(new BlockPos(2, y, 2)));
        }
        TreeFeller.clearLeaves(helper.getLevel(), felled, null);
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(1, 5, 2));   // lá chỉ thuộc cây đã đổ
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(2, 6, 2));
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 4, 3));
        helper.assertBlockPresent(Blocks.OAK_LEAVES, new BlockPos(5, 5, 2)); // lá sát thân cây còn lại
        helper.assertBlockPresent(Blocks.OAK_LOG, new BlockPos(6, 3, 2));
        helper.succeed();
    }

    @GameTest(maxTicks = 100)
    public void fallAnimationLandsAndDropsItems(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 1, 2));
        java.util.Map<BlockPos, BlockState> blocks = new java.util.LinkedHashMap<>();
        for (int y = 2; y <= 4; y++) {
            blocks.put(helper.absolutePos(new BlockPos(2, y, 2)), Blocks.OAK_LOG.defaultBlockState());
        }
        blocks.put(helper.absolutePos(new BlockPos(2, 5, 2)), LEAVES);
        var stick = new net.minecraft.world.entity.item.ItemEntity(level, origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 4));
        level.addFreshEntity(stick); // đồ vừa rơi trong tick này: phải được cất tới lúc chạm đất
        var area = new net.minecraft.world.phys.AABB(origin).inflate(3.0);
        var from = net.minecraft.world.phys.Vec3.atCenterOf(origin).add(-3.0, 0.0, 0.0);
        helper.assertTrue(com.tranquoc.swifttimber.TreeFall.animate(level, origin, blocks, from, null, area), "Animation starts");
        var displays = level.getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, area.inflate(8.0),
                com.tranquoc.swifttimber.TreeFall::isFallDisplay);
        helper.assertTrue(displays.size() == 4, "One display per block, got " + displays.size());
        helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area, e -> !e.isRemoved()).isEmpty(),
                "Drops wait for the landing");
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, area.inflate(8.0),
                    com.tranquoc.swifttimber.TreeFall::isFallDisplay).isEmpty(), "Displays gone after landing");
            int logs = 0;
            for (var item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area.inflate(8.0))) {
                logs += item.getItem().getCount();
            }
            helper.assertTrue(logs == 4, "Drops appear on landing, got " + logs);
            helper.succeed();
        });
    }
}

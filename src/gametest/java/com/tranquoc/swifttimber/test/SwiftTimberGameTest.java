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
    public void creakingHeartFallsWithItsTree(GameTestHelper helper) {
        var heart = Blocks.CREAKING_HEART.defaultBlockState();
        var natural = heart.setValue(net.minecraft.world.level.block.CreakingHeartBlock.NATURAL, true);
        for (int y = 1; y <= 5; y++) {
            helper.setBlock(2, y, 2, Blocks.PALE_OAK_LOG);
            helper.setBlock(1, y, 2, Blocks.PALE_OAK_LEAVES.defaultBlockState());
        }
        helper.setBlock(2, 3, 2, natural);
        BlockPos origin = helper.absolutePos(new BlockPos(2, 1, 2));
        List<BlockPos> tree = TreeFeller.findTree(helper.getLevel(), origin, Blocks.PALE_OAK_LOG.defaultBlockState(), 255, 4);
        helper.assertTrue(tree.size() == 4 && tree.contains(helper.absolutePos(new BlockPos(2, 3, 2))), "Logs and heart, got " + tree);
        helper.assertTrue(!TreeFeller.sameTree(Blocks.PALE_OAK_LOG.defaultBlockState(), heart.setValue(net.minecraft.world.level.block.CreakingHeartBlock.NATURAL, false)), "Placed heart stays");
        helper.assertTrue(!TreeFeller.sameTree(Blocks.OAK_LOG.defaultBlockState(), natural), "Another tree's heart stays");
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
        helper.runAfterDelay(75, () -> {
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

	// Cây to (thân 12 khúc, tán 9x9x7): đổ xong chỉ thêm ít thực thể, đủ gỗ, không còn lá.
	@GameTest(maxTicks = 120)
	public void bigTreeFallsLightly(GameTestHelper helper) {
		var level = helper.getLevel();
		BlockPos base = helper.absolutePos(new BlockPos(4, 40, 4)); // trên cao, khỏi chạm cây của bài thử bên cạnh
		for (BlockPos pos : BlockPos.betweenClosed(base.offset(-4, 6, -4), base.offset(4, 12, 4))) {
			level.setBlock(pos, LEAVES, 2);
		}
		for (BlockPos pos : BlockPos.betweenClosed(base.offset(-3, -1, -3), base.offset(3, -1, 3))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
		}
		for (int y = 0; y < 12; y++) {
			level.setBlock(base.above(y), Blocks.OAK_LOG.defaultBlockState(), 2);
		}
		var player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		player.setPos(base.getX() - 1.5, base.getY(), base.getZ() + 0.5);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE));
		com.tranquoc.swifttimber.SwiftTimberConfig.get().inCreative = true; // người chơi giả của game luôn báo là Sáng tạo
		var area = new net.minecraft.world.phys.AABB(base).inflate(20.0);
		// chỉ đếm Block Display của cây này (đặt ở gốc cây), không đếm của bài thử bên cạnh
		var root = new net.minecraft.world.phys.AABB(base).inflate(1.5);
		player.gameMode.destroyBlock(base);
		int displays = level.getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, root, com.tranquoc.swifttimber.TreeFall::isFallDisplay).size();
		System.out.println("[timber-bench] displays " + displays);
		helper.assertTrue(displays > 100 && displays <= 180, "Animated blocks stay under the limit: " + displays);
		helper.assertTrue(BlockPos.betweenClosedStream(base.offset(-4, 0, -4), base.offset(4, 12, 4))
				.filter(p -> Math.abs(p.getX() - base.getX()) + Math.abs(p.getZ() - base.getZ()) <= 6) // góc tán xa thân quá 6 khối: để game tự rụng
				.allMatch(p -> level.getBlockState(p).isAir()), "Whole tree gone");
		helper.runAfterDelay(85, () -> {
			var items = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area);
			int logs = items.stream().filter(e -> e.getItem().is(net.minecraft.world.item.Items.OAK_LOG)).mapToInt(e -> e.getItem().getCount()).sum();
			System.out.println("[timber-bench] item entities " + items.size() + " logs " + logs);
			helper.assertTrue(logs == 12, "All 12 logs, got " + logs);
			helper.assertTrue(items.size() <= 6, "Few item entities: " + items.size());
			helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, root, com.tranquoc.swifttimber.TreeFall::isFallDisplay).isEmpty(), "Displays cleaned up");
			helper.succeed();
		});
	}

	// Gói tin cây đổ đi và về y nguyên; chuyển động liền mạch, không nhảy góc giữa hai khung hình.
	@GameTest
	public void fallIsSmooth(GameTestHelper helper) {
		var parts = java.util.List.of(new com.tranquoc.swifttimber.TreeFallPayload.Part(new BlockPos(3, 70, -5), LEAVES),
				new com.tranquoc.swifttimber.TreeFallPayload.Part(new BlockPos(3, 71, -5), Blocks.OAK_LOG.defaultBlockState()));
		var sent = new com.tranquoc.swifttimber.TreeFallPayload(new BlockPos(3, 69, -5), 0.6F, -0.8F, 28, 1.2F, parts);
		var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
		com.tranquoc.swifttimber.TreeFallPayload.CODEC.encode(buf, sent);
		helper.assertTrue(sent.equals(com.tranquoc.swifttimber.TreeFallPayload.CODEC.decode(buf)), "Payload survives the trip");
		float last = 0.0F;
		for (float t = 0.0F; t <= com.tranquoc.swifttimber.FallMotion.total(28); t += 0.1F) {
			float a = com.tranquoc.swifttimber.FallMotion.angle(t, 28);
			helper.assertTrue(Math.abs(a - last) < 0.02F, "Angle jumps at " + t + ": " + last + " -> " + a);
			last = a;
		}
		helper.assertTrue(com.tranquoc.swifttimber.FallMotion.size(com.tranquoc.swifttimber.FallMotion.total(28), 28) == 0.0F && com.tranquoc.swifttimber.FallMotion.size(28.0F, 28) == 1.0F, "Shrinks at the end");
		helper.succeed();
	}

	// Lá trong tán được xóa thẳng (không báo khối bên cạnh), nhưng Dây leo bám ngoài tán vẫn phải rụng theo.
	@GameTest
	public void vinesFallWithTheCanopy(GameTestHelper helper) {
		var level = helper.getLevel();
		BlockPos base = helper.absolutePos(new BlockPos(4, 70, 4));
		for (BlockPos pos : BlockPos.betweenClosed(base.offset(-1, 0, -1), base.offset(1, 2, 1))) {
			level.setBlock(pos, LEAVES, 2);
		}
		BlockPos vine = base.offset(2, 1, 0);
		level.setBlock(vine, Blocks.VINE.defaultBlockState().setValue(net.minecraft.world.level.block.VineBlock.WEST, true), 2);
		com.tranquoc.swifttimber.TreeFeller.clearLeaves(level, java.util.List.of(base.below()), null);
		helper.assertTrue(BlockPos.betweenClosedStream(base.offset(-1, 0, -1), base.offset(1, 2, 1)).allMatch(p -> level.getBlockState(p).isAir()), "Leaves gone");
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(level.getBlockState(vine).isAir(), "Vine lost its support, got " + level.getBlockState(vine));
			helper.succeed();
		});
	}
}

package com.tranquoc.swifttimber;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Đồ rơi của lá chưa tính. Cây to có hơn nghìn chiếc lá: tính hết trong tick khúc gỗ vỡ thì máy chủ khựng,
// nên để tính dần trong lúc cây ngã (đằng nào đồ cũng chỉ hiện ra lúc chạm đất).
final class LeafDrops {
	private record Leaf(BlockPos pos, BlockState state) {}

	private final ServerLevel level;
	private final @Nullable Entity breaker;
	private final Queue<Leaf> leaves = new ArrayDeque<>();

	LeafDrops(ServerLevel level, @Nullable Entity breaker) {
		this.level = level;
		this.breaker = breaker;
	}

	void add(BlockPos pos, BlockState state) {
		leaves.add(new Leaf(pos, state));
	}

	int size() {
		return leaves.size();
	}

	// Tính đồ rơi của tối đa `count` chiếc lá, gộp vào `into`.
	void roll(int count, List<ItemStack> into) {
		for (int i = 0; i < count && !leaves.isEmpty(); i++) {
			Leaf leaf = leaves.remove();
			for (ItemStack stack : Block.getDrops(leaf.state, level, leaf.pos, null, breaker, ItemStack.EMPTY)) {
				FellBatch.merge(into, stack);
			}
		}
	}
}

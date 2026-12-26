package com.tranquoc.swifttimber;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Lá của cây đang đổ. Cây to có hơn nghìn chiếc lá: vừa phá vừa tính đồ rơi hết trong tick khúc gỗ vỡ thì máy chủ khựng.
// Nên chia hai việc ra làm dần:
//   1. remove: xóa khối lá, trong vài tick đầu (cây mới nghiêng chừng 1°, hình cây ngã đè đúng lên lá thật nên không thấy);
//   2. roll: tính đồ rơi, rải suốt lúc cây ngã (đằng nào đồ cũng chỉ hiện ra lúc chạm đất).
final class LeafDrops {
	private record Leaf(BlockPos pos, BlockState state) {}

	private final ServerLevel level;
	private final @Nullable Entity breaker;
	private final LongOpenHashSet falling = new LongOpenHashSet();
	private final Queue<Leaf> standing = new ArrayDeque<>();
	private final Queue<Leaf> unrolled = new ArrayDeque<>();

	LeafDrops(ServerLevel level, @Nullable Entity breaker) {
		this.level = level;
		this.breaker = breaker;
	}

	void add(BlockPos pos, BlockState state) {
		falling.add(pos.asLong());
		standing.add(new Leaf(pos, state));
	}

	int standing() {
		return standing.size();
	}

	int size() {
		return standing.size() + unrolled.size();
	}

	void remove(int count) {
		for (int i = 0; i < count && !standing.isEmpty(); i++) {
			Leaf leaf = standing.remove();
			// So loại khối, không so cả trạng thái: gỗ mất rồi thì lá tự đổi số đếm khoảng cách.
			if (!level.getBlockState(leaf.pos).is(leaf.state.getBlock())) {
				continue; // người khác vừa phá: đồ thuộc về họ
			}
			if (leaf.state.hasBlockEntity() || touchesOther(leaf.pos)) {
				// Lá mép tán, có khối khác dựa vào (Dây leo, Tuyết, quả treo...): phá như thường để khối đó biết mà rụng.
				level.destroyBlock(leaf.pos, false, breaker);
			} else {
				// Lá chỉ kề lá cũng đang rụng hoặc không khí: xóa thẳng, khỏi báo cho hàng nghìn khối quanh nó.
				level.levelEvent(null, LevelEvent.PARTICLES_DESTROY_BLOCK, leaf.pos, Block.getId(leaf.state));
				level.setBlock(leaf.pos, leaf.state.getFluidState().createLegacyBlock(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
			unrolled.add(leaf);
		}
	}

	// Xóa dần khi máy chơi đang tự vẽ cây ngã: không tiếng, không hạt vỡ.
	void removeQuietly(int count) {
		if (!standing.isEmpty()) {
			FellBatch.runQuiet(level, Vec3.atCenterOf(standing.peek().pos), () -> remove(count));
		}
	}

	private boolean touchesOther(BlockPos pos) {
		BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
		for (Direction dir : Direction.values()) {
			next.setWithOffset(pos, dir);
			if (!falling.contains(next.asLong()) && !level.getBlockState(next).isAir()) {
				return true;
			}
		}
		return false;
	}

	// Tính đồ rơi của tối đa `count` chiếc lá đã xóa, gộp vào `into`.
	void roll(int count, List<ItemStack> into) {
		for (int i = 0; i < count && !unrolled.isEmpty(); i++) {
			Leaf leaf = unrolled.remove();
			for (ItemStack stack : Block.getDrops(leaf.state, level, leaf.pos, null, breaker, ItemStack.EMPTY)) {
				FellBatch.merge(into, stack);
			}
		}
	}

	// Tính hết rồi thả ra ngay.
	void drop(BlockPos at) {
		List<ItemStack> stacks = new ArrayList<>();
		roll(unrolled.size(), stacks);
		for (ItemStack stack : stacks) {
			Block.popResource(level, at, stack);
		}
	}

	static void rehearse(ServerLevel level) {
		LeafDrops drops = new LeafDrops(level, null);
		for (int i = 0; i < 40; i++) {
			for (Holder<Block> leaf : BuiltInRegistries.BLOCK.getTagOrEmpty(BlockTags.LEAVES)) {
				if (drops.unrolled.size() < 1500) {
					drops.unrolled.add(new Leaf(BlockPos.ZERO, leaf.value().defaultBlockState()));
				}
			}
		}
		drops.roll(drops.unrolled.size(), new ArrayList<>());
	}
}

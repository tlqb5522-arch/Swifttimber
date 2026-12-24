package com.tranquoc.swifttimber;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Đổ cả cây trong một tick:
//   1. tìm các khúc gỗ nối liền (26 hướng, cả chéo) cùng loại gỗ với khúc vừa chặt, từ độ cao khúc đó trở lên
//      (chặt giữa thân thì gốc ở lại); cây phải có Lá tự nhiên quanh thân, nên nhà gỗ, cột gỗ không bị phá;
//   2. chặt từng khúc bằng chính cách game phá khối cho người chơi (ServerPlayerGameMode.destroyBlock):
//      rìu mòn từng khúc, Gia tài / Mềm mại, đói, thống kê, vùng bảo vệ, mod khác chặn được — y như chặt tay;
//   3. lá tự nhiên không còn khúc gỗ nào trong tầm 6 khối (luật lá tự rụng của game) rụng ngay;
//   4. đồ rơi và kinh nghiệm vừa sinh ra dồn về chân người chơi.
public final class TreeFeller {
	private static final int LEAF_RANGE = 6;     // lá cách khúc gỗ quá 6 khối (theo đường lá) thì rụng, như game
	private static final int MAX_LEAVES = 4096;

	private static boolean busy; // khúc do cây phá cũng gọi lại sự kiện: bỏ qua

	private TreeFeller() {}

	public static void onBlockBroken(ServerLevel level, ServerPlayer player, BlockPos origin, BlockState state) {
		SwiftTimberConfig config = SwiftTimberConfig.get();
		if (config.debug && !busy) {
			SwiftTimber.LOGGER.info("[debug] break {} spectator={} creative={} isLog={}",
					BuiltInRegistries.BLOCK.getKey(state.getBlock()), player.isSpectator(), player.isCreative(), isLog(state));
		}
		if (busy || player.isSpectator() || (player.isCreative() && !config.inCreative) || !isLog(state)) {
			return;
		}
		boolean fell = !(config.sneakToChopOne && player.isShiftKeyDown()) && canFell(player.getMainHandItem());
		List<BlockPos> tree = fell ? findTree(level, origin, state, config.maxLogs - 1, config.minLeaves) : List.of();
		if (config.debug) {
			SwiftTimber.LOGGER.info("[debug] {} at {}: sneak={} held={} canFell={} logs={} leaves={}",
					BuiltInRegistries.BLOCK.getKey(state.getBlock()), origin.toShortString(), player.isShiftKeyDown(),
					BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()), canFell(player.getMainHandItem()),
					tree.size(), countLeaves(level, origin, state));
		}
		if (tree.isEmpty()) {
			// Chỉ chặt một khúc: nếu đó là khúc cuối giữ lá thì lá rụng ngay.
			if (config.fastLeafDecay) {
				busy = true;
				try {
					AABB area = clearLeaves(level, List.of(origin), player);
					if (config.gatherDrops) {
						gather(level, player.position(), area.inflate(1.0));
					}
				} finally {
					busy = false;
				}
			}
			return;
		}
		List<BlockPos> felled = new ArrayList<>();
		felled.add(origin);
		Map<BlockPos, BlockState> removed = new LinkedHashMap<>(); // cho hoạt ảnh: khối trước khi vỡ
		busy = true;
		AABB area = new AABB(origin);
		try {
			for (BlockPos pos : tree) {
				ItemStack held = player.getMainHandItem();
				if (held.isDamageableItem() && held.getMaxDamage() - held.getDamageValue() <= config.keepDurability) {
					break; // không làm gãy rìu
				}
				if (!canFell(held)) {
					break; // rìu vừa gãy / đổi tay
				}
				BlockState current = level.getBlockState(pos);
				if (!sameTree(state, current)) {
					continue;
				}
				if (player.gameMode.destroyBlock(pos)) {
					felled.add(pos);
					removed.put(pos, current);
					area = area.minmax(new AABB(pos));
				}
			}
			if (config.breakLeaves) {
				area = area.minmax(clearLeaves(level, felled, player, removed));
			}
		} finally {
			busy = false;
		}
		if (TreeFall.animate(level, origin, removed, player.position(), config.gatherDrops ? player : null, area.inflate(1.0))) {
			return; // đồ rơi hiện ra lúc cây chạm đất
		}
		if (config.gatherDrops) {
			gather(level, player.position(), area.inflate(1.0));
		}
	}

	// Chỉ để ghi log khi dò lỗi: số Lá tự nhiên quanh thân (bỏ qua minLeaves).
	static int countLeaves(ServerLevel level, BlockPos origin, BlockState state) {
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(origin.offset(-3, 0, -3), origin.offset(3, 12, 3))) {
			if (isNaturalLeaves(level.getBlockState(p))) {
				n++;
			}
		}
		return n;
	}

	// Cầm thứ này thì đổ cả cây: rìu, tay không (bareHands), hoặc gì cũng được nếu tắt requireAxe.
	public static boolean canFell(ItemStack held) {
		SwiftTimberConfig config = SwiftTimberConfig.get();
		return !config.requireAxe || held.is(ItemTags.AXES) || (config.bareHands && held.isEmpty());
	}

	// Khúc gỗ: thẻ minecraft:logs (gồm Thân nấm Nether).
	public static boolean isLog(BlockState state) {
		return state.is(BlockTags.LOGS);
	}

	// Cùng loại gỗ: cùng khối, hoặc cùng tên gỗ (Gỗ sồi, Khúc gỗ sồi, bản đã tước vỏ... đều là "oak").
	public static boolean sameTree(BlockState origin, BlockState other) {
		if (!isLog(other)) {
			return false;
		}
		if (other.getBlock() == origin.getBlock()) {
			return true;
		}
		return woodType(origin).equals(woodType(other));
	}

	static String woodType(BlockState state) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		String path = id.getPath().replace("stripped_", "").replaceAll("_(log|wood|stem|hyphae)$", "");
		return id.getNamespace() + ":" + path;
	}

	// Tìm theo chiều rộng từ khúc gốc (đã vỡ nên dò quanh nó), gần trước xa sau, không xuống thấp hơn khúc gốc.
	// Rỗng nếu không thấy đủ Lá tự nhiên (minLeaves) quanh các khúc gỗ: không phải cây.
	public static List<BlockPos> findTree(ServerLevel level, BlockPos origin, BlockState originState, int limit, int minLeaves) {
		List<BlockPos> found = new ArrayList<>();
		LongOpenHashSet seen = new LongOpenHashSet();
		LongOpenHashSet leaves = new LongOpenHashSet();
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		seen.add(origin.asLong());
		queue.enqueue(origin.asLong());
		BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
		while (!queue.isEmpty() && found.size() < limit) {
			BlockPos at = BlockPos.of(queue.dequeueLong());
			for (int dx = -1; dx <= 1 && found.size() < limit; dx++) {
				for (int dy = -1; dy <= 1 && found.size() < limit; dy++) {
					for (int dz = -1; dz <= 1 && found.size() < limit; dz++) {
						next.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
						long key = next.asLong();
						if (next.getY() < origin.getY() || !seen.add(key) || !level.isLoaded(next)) {
							continue;
						}
						BlockState nextState = level.getBlockState(next);
						if (sameTree(originState, nextState)) {
							found.add(next.immutable());
							queue.enqueue(key);
						} else if (isNaturalLeaves(nextState)) {
							leaves.add(key);
						}
					}
				}
			}
		}
		return leaves.size() >= minLeaves ? found : List.of();
	}

	// Lá do game sinh (chưa qua tay người chơi). Lá Nether (Khối mụn Nether) cũng tính để đổ được Nấm khổng lồ Nether.
	public static boolean isNaturalLeaves(BlockState state) {
		if (state.is(BlockTags.LEAVES)) {
			return state.hasProperty(LeavesBlock.PERSISTENT) && !state.getValue(LeavesBlock.PERSISTENT);
		}
		return state.is(BlockTags.WART_BLOCKS);
	}

	// Lá tự nhiên quanh các khúc vừa chặt mà không còn khúc gỗ nào trong tầm 6 khối (đi theo lá, 6 hướng)
	// thì rụng ngay, rơi đồ như lá tự rụng. Lá của cây bên cạnh vẫn còn gỗ giữ nên ở lại.
	// Trả về vùng có lá vừa rụng (để gom đồ).
	public static AABB clearLeaves(ServerLevel level, Collection<BlockPos> felled, Entity breaker) {
		return clearLeaves(level, felled, breaker, null);
	}

	// Như trên, ghi thêm lá đã rụng vào `removed` (vị trí → khối trước khi vỡ) để hoạt ảnh vẽ lại.
	public static AABB clearLeaves(ServerLevel level, Collection<BlockPos> felled, Entity breaker, Map<BlockPos, BlockState> removed) {
		// 1. Lá nối với các khúc vừa chặt, trong tầm 7 khối.
		Long2IntOpenHashMap candidates = new Long2IntOpenHashMap();
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		LongOpenHashSet seen = new LongOpenHashSet();
		for (BlockPos pos : felled) {
			seen.add(pos.asLong());
			queue.enqueue(pos.asLong());
			candidates.put(pos.asLong(), 0);
		}
		BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
		List<BlockPos> leaves = new ArrayList<>();
		while (!queue.isEmpty() && leaves.size() < MAX_LEAVES) {
			long at = queue.dequeueLong();
			int depth = candidates.get(at);
			if (depth > LEAF_RANGE) {
				continue;
			}
			BlockPos atPos = BlockPos.of(at);
			for (Direction dir : Direction.values()) {
				next.setWithOffset(atPos, dir);
				long key = next.asLong();
				if (!seen.add(key) || !level.isLoaded(next)) {
					continue;
				}
				BlockState state = level.getBlockState(next);
				if (state.is(BlockTags.LEAVES) && isNaturalLeaves(state)) {
					leaves.add(next.immutable());
					candidates.put(key, depth + 1);
					queue.enqueue(key);
				}
			}
		}
		if (leaves.isEmpty()) {
			return new AABB(felled.iterator().next());
		}
		// 2. Lá nào còn khúc gỗ khác giữ (trong 6 khối theo đường lá) thì ở lại.
		LongOpenHashSet leafSet = new LongOpenHashSet();
		for (BlockPos pos : leaves) {
			leafSet.add(pos.asLong());
		}
		LongOpenHashSet held = new LongOpenHashSet();
		Long2IntOpenHashMap dist = new Long2IntOpenHashMap();
		LongArrayFIFOQueue support = new LongArrayFIFOQueue();
		for (BlockPos pos : leaves) {
			for (Direction dir : Direction.values()) {
				next.setWithOffset(pos, dir);
				if (level.isLoaded(next) && level.getBlockState(next).is(BlockTags.LOGS) && held.add(pos.asLong())) {
					dist.put(pos.asLong(), 1);
					support.enqueue(pos.asLong());
					break;
				}
			}
		}
		while (!support.isEmpty()) {
			long at = support.dequeueLong();
			int d = dist.get(at);
			if (d >= LEAF_RANGE) {
				continue;
			}
			BlockPos atPos = BlockPos.of(at);
			for (Direction dir : Direction.values()) {
				long key = atPos.relative(dir).asLong();
				if (leafSet.contains(key) && held.add(key)) {
					dist.put(key, d + 1);
					support.enqueue(key);
				}
			}
		}
		// 3. Phần còn lại rụng.
		AABB area = new AABB(leaves.get(0));
		for (BlockPos pos : leaves) {
			if (!held.contains(pos.asLong())) {
				if (removed != null) {
					removed.put(pos, level.getBlockState(pos));
				}
				level.destroyBlock(pos, true, breaker);
				area = area.minmax(new AABB(pos));
			}
		}
		return area;
	}

	// Đồ và kinh nghiệm vừa rơi trong tick này (chưa tick lần nào) quanh cây: dồn về một chỗ, nhặt được ngay.
	public static void gather(ServerLevel level, Vec3 to, AABB area) {
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area, e -> e.tickCount == 0)) {
			item.setPos(to.x, to.y, to.z);
			item.setDeltaMovement(Vec3.ZERO);
			item.setNoPickUpDelay();
		}
		for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, area, e -> e.tickCount == 0)) {
			orb.setPos(to.x, to.y, to.z);
			orb.setDeltaMovement(Vec3.ZERO);
		}
	}
}

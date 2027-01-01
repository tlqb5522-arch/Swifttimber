package com.tranquoc.swifttimber;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Hạ cả cây (hàng trăm khúc gỗ, lá) trong một tick mà không giật: đồ rơi gộp TRƯỚC khi sinh ra nên chỉ thêm vài thực thể,
// hạt và tiếng vỡ chỉ gửi vài khối đầu (trước đây mỗi chiếc lá bắn một chùm hạt riêng, tụt khung hình).
public final class FellBatch {
	private static @Nullable FellBatch active;

	private final ServerLevel level;
	private final List<ItemStack> drops = new ArrayList<>();
	private int experience;
	private int effects;

	private FellBatch(ServerLevel level) {
		this.level = level;
	}

	public static void run(ServerLevel level, Vec3 at, Runnable work) {
		run(level, at, work, 0);
	}

	// Như trên, nhưng không gửi hạt và tiếng vỡ nào.
	static void runQuiet(ServerLevel level, Vec3 at, Runnable work) {
		run(level, at, work, 1 << 20);
	}

	private static void run(ServerLevel level, Vec3 at, Runnable work, int effects) {
		if (active != null || !level.getServer().isSameThread()) {
			work.run(); // lồng nhau: lượt ngoài lo
			return;
		}
		FellBatch batch = new FellBatch(level);
		batch.effects = effects;
		active = batch;
		try {
			work.run();
		} finally {
			active = null; // kể cả khi có lỗi: phần đã phá vẫn trả đủ đồ
			batch.release(at);
		}
	}

	private void release(Vec3 at) {
		for (ItemStack stack : drops) {
			ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack, 0.0, 0.0, 0.0);
			item.setNoPickUpDelay();
			level.addFreshEntity(item);
		}
		if (experience > 0) {
			ExperienceOrb.award(level, at, experience);
		}
	}

	// Mixin gọi: thực thể sắp được thêm vào thế giới. Trả về true nếu đã gộp (không thêm nữa).
	public static boolean absorb(ServerLevel level, Entity entity) {
		FellBatch batch = active;
		if (batch == null || batch.level != level) {
			return false;
		}
		if (entity.getClass() == ItemEntity.class) {
			merge(batch.drops, ((ItemEntity) entity).getItem().copy());
			return true;
		}
		if (entity.getClass() == ExperienceOrb.class) {
			batch.experience += ((ExperienceOrb) entity).getValue();
			return true;
		}
		return false;
	}

	static void merge(List<ItemStack> drops, ItemStack stack) {
		if (stack.isStackable()) {
			for (ItemStack have : drops) {
				int room = have.getMaxStackSize() - have.getCount();
				if (room > 0 && ItemStack.isSameItemSameComponents(have, stack)) {
					int moved = Math.min(room, stack.getCount());
					have.grow(moved);
					stack.shrink(moved);
					if (stack.isEmpty()) {
						return;
					}
				}
			}
		}
		if (!stack.isEmpty()) {
			drops.add(stack);
		}
	}

	// Mixin gọi: hạt + tiếng vỡ khối (mã 2001, hoặc 2014 nếu chỉ có hạt). Trả về true nếu đã đủ, khỏi gửi.
	public static boolean muteBreakEffect(ServerLevel level) {
		FellBatch batch = active;
		return batch != null && batch.level == level && batch.effects++ >= SwiftTimberConfig.get().breakEffects;
	}
}

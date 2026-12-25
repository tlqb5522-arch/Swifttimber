package com.tranquoc.swifttimber;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// Hoạt ảnh cây đổ, chỉ dùng thực thể có sẵn của game (Block Display) nên máy chơi không cần cài mod:
//   - các khối thật đã chặt xong ngay (đồ rơi tạm cất lại), mỗi khúc gỗ / lá thay bằng một Block Display ở gốc cây;
//   - cả cây xoay quanh mép gốc, ngã ra xa người chặt, chậm rồi nhanh dần như bị trọng lực kéo;
//   - vài tick server gửi góc mới một lần, máy chơi tự làm mượt ở giữa (interpolation của Display);
//   - chạm đất: bụi gỗ, tiếng gỗ đổ, đồ rơi và kinh nghiệm hiện ra; cây nảy nhẹ, thu nhỏ rồi mất.
// Block Display của hoạt ảnh được đánh dấu bằng màu phát sáng riêng (MARK, không bật phát sáng nên không thấy):
// server tắt giữa chừng thì lần sau nạp lại sẽ tự xóa.
public final class TreeFall {
	public static final int MARK = 0x5A1F7E; // dấu nhận Block Display của hoạt ảnh
	private static final int STEP = 2;          // gửi góc mới mỗi 2 tick
	// Máy chơi xoay tới góc mới trong 3 tick, dài hơn nhịp gửi 1 tick: góc sau luôn tới trước khi xoay xong góc trước,
	// nên không bị khựng giữa hai nhịp.
	private static final int GLIDE = STEP + 1;
	private static final int BOUNCE = 8;        // chạm đất nảy nhẹ
	private static final int SHRINK = 5;        // rồi thu nhỏ dần, không biến mất đột ngột
	private static final int MAX_DUST = 14;     // số chỗ tung bụi khi chạm đất

	private static final List<Fall> FALLS = new ArrayList<>();

	private TreeFall() {}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		// Tắt server giữa lúc cây đang đổ: cho chạm đất ngay để không mất đồ.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Fall fall : List.copyOf(FALLS)) {
				fall.finish();
			}
			FALLS.clear();
		});
		// Block Display sót lại từ lần chơi trước (server tắt đột ngột): xóa.
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (isFallDisplay(entity) && !owned(entity)) {
				entity.discard();
			}
		});
	}

	public static boolean isFallDisplay(Entity entity) {
		return entity instanceof Display.BlockDisplay display && display.getGlowColorOverride() == MARK;
	}

	private static boolean owned(Entity entity) {
		for (Fall fall : FALLS) {
			if (fall.ids.contains(entity)) {
				return true;
			}
		}
		return false;
	}

	private static void tick() {
		Iterator<Fall> it = FALLS.iterator();
		while (it.hasNext()) {
			Fall fall = it.next();
			if (fall.tick()) {
				it.remove();
			}
		}
	}

	// Cho cây đổ có hoạt ảnh. blocks: các khối vừa chặt (vị trí → khối trước khi vỡ), không gồm khúc người chơi tự chặt.
	// awayFrom: người chặt đứng đâu (cây ngã ra xa). dropTo: chạm đất thì đồ rơi về chân ai (null: tại chỗ cây nằm).
	// dropArea: vùng có đồ vừa rơi trong tick này, cất lại tới lúc chạm đất.
	// Trả về false nếu không làm hoạt ảnh (tắt, cây quá to...) — khi đó bên gọi tự gom đồ như thường.
	public static boolean animate(ServerLevel level, BlockPos origin, Map<BlockPos, BlockState> blocks, Vec3 awayFrom,
			Entity dropTo, AABB dropArea) {
		SwiftTimberConfig config = SwiftTimberConfig.get();
		if (!config.animation || blocks.isEmpty()) {
			return false;
		}
		List<Map.Entry<BlockPos, BlockState>> shown = new ArrayList<>();
		for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
			if (config.animateLeaves || !e.getValue().is(BlockTags.LEAVES)) {
				shown.add(e);
			}
		}
		// Lá nằm kín bên trong tán (đủ 6 mặt là khối khác của cây) không nhìn thấy: khỏi vẽ.
		shown.removeIf(e -> e.getValue().is(BlockTags.LEAVES) && hidden(e.getKey(), blocks));
		float leafScale = 1.0F;
		if (shown.size() > config.maxAnimatedBlocks) {
			List<Map.Entry<BlockPos, BlockState>> leaves = shown.stream().filter(e -> e.getValue().is(BlockTags.LEAVES)).toList();
			int room = config.maxAnimatedBlocks - (shown.size() - leaves.size());
			shown.removeIf(e -> e.getValue().is(BlockTags.LEAVES));
			if (room < 0 || (shown.isEmpty() && room == 0)) {
				return false;
			}
			// Cây to: vẽ bớt lá, rải đều; lá còn lại to lên một chút để tán vẫn dày.
			for (int i = 0; i < Math.min(room, leaves.size()); i++) {
				shown.add(leaves.get((int) ((long) i * leaves.size() / room)));
			}
			if (room > 0) {
				leafScale = Math.min(1.6F, (float) Math.sqrt((double) leaves.size() / room));
			}
		}

		// Hướng ngã: từ người chặt ra phía cây (chỉ tính mặt phẳng ngang).
		Vec3 center = Vec3.atBottomCenterOf(origin);
		Vec3 dir = new Vec3(center.x - awayFrom.x, 0.0, center.z - awayFrom.z);
		if (dir.lengthSqr() < 1.0E-4) {
			dir = new Vec3(1.0, 0.0, 0.0);
		}
		dir = dir.normalize();
		// Trục xoay nằm ngang, vuông góc hướng ngã; xoay dương thì ngọn đổ về phía dir.
		Vector3f axis = new Vector3f(0.0F, 1.0F, 0.0F).cross(new Vector3f((float) dir.x, 0.0F, (float) dir.z)).normalize();
		Vec3 pivot = center.add(dir.scale(0.5));

		Fall fall = new Fall(level, pivot, axis, Math.max(10, config.animationTicks), dropTo);
		float reach = 1.0F;
		for (Map.Entry<BlockPos, BlockState> e : shown) {
			Display.BlockDisplay display = EntityTypes.BLOCK_DISPLAY.create(level, EntitySpawnReason.COMMAND);
			if (display == null) {
				continue;
			}
			Vector3f offset = new Vector3f((float) (e.getKey().getX() - pivot.x), (float) (e.getKey().getY() - pivot.y),
					(float) (e.getKey().getZ() - pivot.z));
			reach = Math.max(reach, offset.length() + 1.0F);
			display.setPos(pivot.x, pivot.y, pivot.z);
			display.setBlockState(e.getValue());
			float scale = e.getValue().is(BlockTags.LEAVES) ? leafScale : 1.0F;
			display.setTransformation(transform(offset, new Quaternionf(), scale));
			display.setTransformationInterpolationDuration(GLIDE);
			display.setGlowColorOverride(MARK);
			fall.displays.add(display);
			fall.offsets.add(offset);
			fall.states.add(e.getValue());
			fall.scales.add(scale);
			fall.ids.add(display);
		}
		if (fall.displays.isEmpty()) {
			return false;
		}
		// Ghi cây vào danh sách trước khi thả Block Display: sự kiện nạp thực thể chạy ngay lúc thả,
		// chưa có trong danh sách thì bị coi là đồ sót lại và xóa mất.
		FALLS.add(fall);
		// Khung cắt hình của máy chơi tính theo vị trí thực thể (ở gốc): nới ra bằng cả cây để không bị biến mất.
		for (Display.BlockDisplay display : fall.displays) {
			display.setWidth(reach * 2.0F);
			display.setHeight(reach);
			display.setViewRange(Math.max(1.0F, reach / 8.0F));
			level.addFreshEntity(display);
		}
		// Đồ vừa rơi (khúc người chặt, lá...) cất lại, chạm đất mới hiện.
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, dropArea, i -> i.tickCount == 0)) {
			fall.items.add(item.getItem().copy());
			item.discard();
		}
		for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, dropArea, o -> o.tickCount == 0)) {
			fall.xp += orb.getValue();
			orb.discard();
		}
		// Tiếng thân cây nứt: phát tiếng vỡ của chính khúc gỗ (sự kiện vỡ khối 2001), không gọi thẳng SoundEvents
		// vì cách lấy âm thanh khối đổi giữa 26.3 và 26.4.
		level.levelEvent(BREAK_EVENT, origin, Block.getId(trunkState(fall.states)));
		return true;
	}

	private static boolean hidden(BlockPos pos, Map<BlockPos, BlockState> blocks) {
		for (Direction dir : Direction.values()) {
			if (!blocks.containsKey(pos.relative(dir))) {
				return false;
			}
		}
		return true;
	}

	// Khối ở `offset` so với trục, cả cây xoay `rotation`, khối phóng to / thu nhỏ quanh tâm của nó.
	private static Transformation transform(Vector3f offset, Quaternionf rotation, float scale) {
		float shift = (1.0F - scale) / 2.0F;
		Vector3f translation = rotation.transform(new Vector3f(offset).add(shift, shift, shift));
		return new Transformation(translation, new Quaternionf(rotation), new Vector3f(scale, scale, scale), null);
	}

	// Sự kiện vỡ khối của vanilla (tiếng vỡ + mảnh vụn), giống như khi người chơi đào xong một khối.
	private static final int BREAK_EVENT = 2001;

	// Khối thân cây đầu tiên (không phải lá) để lấy tiếng gỗ đúng loại; không có thì dùng Gỗ sồi.
	private static BlockState trunkState(java.util.List<BlockState> states) {
		for (BlockState state : states) {
			if (!state.is(BlockTags.LEAVES)) {
				return state;
			}
		}
		return Blocks.OAK_LOG.defaultBlockState();
	}

	private static final class Fall {
		final ServerLevel level;
		final Vec3 pivot;
		final Vector3f axis;
		final int duration;
		final Entity dropTo;
		final List<Display.BlockDisplay> displays = new ArrayList<>();
		final List<Vector3f> offsets = new ArrayList<>();
		final List<BlockState> states = new ArrayList<>();
		final List<Float> scales = new ArrayList<>();
		final Set<Entity> ids = new HashSet<>();
		final List<ItemStack> items = new ArrayList<>();
		int xp;
		int age;

		Fall(ServerLevel level, Vec3 pivot, Vector3f axis, int duration, Entity dropTo) {
			this.level = level;
			this.pivot = pivot;
			this.axis = axis;
			this.duration = duration;
			this.dropTo = dropTo;
		}

		// Trả về true khi xong.
		boolean tick() {
			age++;
			if (age == duration) {
				land(); // chạm đất: tiếng, bụi, đồ rơi hiện ra ngay
			}
			if (age >= duration + BOUNCE + SHRINK) {
				finish();
				return true;
			}
			if (age == duration + BOUNCE) {
				pose(HALF_TURN, 0.0F, SHRINK);
			} else if (age % STEP == 0 && age < duration + BOUNCE) {
				pose(angle(age + GLIDE), 1.0F, GLIDE); // gửi trước góc sắp tới, máy chơi xoay dần tới đó
			}
			return false;
		}

		private static final float HALF_TURN = (float) (Math.PI / 2.0);

		// Góc nghiêng theo thời gian: gãy chậm rồi đổ nhanh dần, chạm đất ở 90° thì nảy lên chừng 4° rồi nằm yên.
		float angle(int ticks) {
			if (ticks >= duration) {
				float b = Math.min(1.0F, (ticks - duration) / (float) BOUNCE);
				return HALF_TURN - 0.07F * (float) Math.sin(Math.PI * b) * (1.0F - b);
			}
			float t = ticks / (float) duration;
			return HALF_TURN * t * t * (0.4F + 0.6F * t);
		}

		void pose(float angle, float size, int interpolation) {
			Quaternionf rotation = new Quaternionf().rotateAxis(angle, axis);
			for (int i = 0; i < displays.size(); i++) {
				Display.BlockDisplay display = displays.get(i);
				if (display.isRemoved()) {
					continue;
				}
				// Điểm của khối: gốc + R·(offset + v) = vị trí thực thể + T + L·v, với T = R·offset, L = R.
				display.setTransformation(transform(offsets.get(i), rotation, scales.get(i) * size));
				display.setTransformationInterpolationDelay(0);
				display.setTransformationInterpolationDuration(interpolation);
			}
		}

		// Xong hẳn (hoặc server tắt giữa chừng): trả đồ nếu chưa trả, xóa các Block Display.
		void finish() {
			if (!landed) {
				land();
			}
			displays.forEach(Entity::discard);
		}

		private boolean landed;

		void land() {
			landed = true;
			Quaternionf rotation = new Quaternionf().rotateAxis((float) (Math.PI / 2.0), axis);
			Vec3 sum = Vec3.ZERO;
			int dust = 0;
			int stride = Math.max(1, displays.size() / MAX_DUST);
			for (int i = 0; i < displays.size(); i++) {
				Vector3f p = rotation.transform(new Vector3f(offsets.get(i)).add(0.5F, 0.5F, 0.5F));
				Vec3 at = pivot.add(p.x, p.y, p.z);
				sum = sum.add(at);
				if (i % stride == 0 && dust < MAX_DUST) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, states.get(i)), at.x, at.y, at.z,
							5, 0.3, 0.3, 0.3, 0.05);
					dust++;
				}
			}
			Vec3 middle = displays.isEmpty() ? pivot : sum.scale(1.0 / displays.size());
			// Tiếng cây đổ: tiếng vỡ gỗ ở giữa thân (chạy được cả 26.3 lẫn 26.4).
			int trunk = Block.getId(trunkState(states));
			BlockPos mid = BlockPos.containing(middle);
			level.levelEvent(BREAK_EVENT, mid, trunk);

			Vec3 drop = dropTo != null && dropTo.isAlive() && dropTo.level() == level ? dropTo.position() : middle;
			for (ItemStack stack : items) {
				ItemEntity item = new ItemEntity(level, drop.x, drop.y, drop.z, stack);
				item.setDeltaMovement(Vec3.ZERO);
				item.setNoPickUpDelay();
				level.addFreshEntity(item);
			}
			if (xp > 0) {
				ExperienceOrb.award(level, drop, xp);
			}
			items.clear();
			xp = 0;
		}
	}
}

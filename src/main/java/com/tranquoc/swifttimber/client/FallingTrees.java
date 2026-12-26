package com.tranquoc.swifttimber.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tranquoc.swifttimber.FallMotion;
import com.tranquoc.swifttimber.TreeFall;
import com.tranquoc.swifttimber.TreeFallPayload;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// Vẽ cây đang ngã ngay trên máy chơi: không có thực thể nào, góc tính lại cho TỪNG KHUNG HÌNH theo đồng hồ của máy chơi,
// nên không phụ thuộc nhịp máy chủ và không khựng. Lá giữ đúng màu quần xã.
public final class FallingTrees implements ClientModInitializer {
	private static final List<Tree> TREES = new ArrayList<>();
	private static int rehearseIn;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(TreeFallPayload.TYPE, (payload, context) -> start(payload));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> rehearseIn = 60);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (rehearseIn > 0 && --rehearseIn == 0) {
				rehearse(client);
			}
			if (!client.isPaused()) {
				TREES.removeIf(tree -> tree.tick(client.level));
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			if (!TREES.isEmpty()) {
				float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
				Vec3 camera = context.levelState().cameraRenderState.pos;
				for (Tree tree : TREES) {
					tree.submit(context.poseStack(), context.submitNodeCollector(), camera, partial);
				}
			}
		});
	}

	private static void start(TreeFallPayload payload) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != null) {
			Tree tree = new Tree(level, payload, false);
			TREES.add(tree);
			tree.crack();
		}
	}

	// Lần đổ đầu tiên hay giật vì game mới nạp mã, mô hình. Vào thế giới xong thì chạy nháp một cây bé tí (không nhìn thấy,
	// không tiếng, không hạt) để cây thật đầu tiên cũng mượt.
	private static void rehearse(Minecraft client) {
		if (client.level == null || client.player == null) {
			return;
		}
		BlockPos at = client.player.blockPosition();
		List<TreeFallPayload.Part> parts = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, 4, -3), at.offset(3, 8, 3))) {
			boolean trunk = pos.getX() == at.getX() && pos.getZ() == at.getZ();
			parts.add(new TreeFallPayload.Part(pos.immutable(), (trunk ? Blocks.OAK_LOG : Blocks.OAK_LEAVES).defaultBlockState()));
		}
		TREES.add(new Tree(client.level, new TreeFallPayload(at, 1.0F, 0.0F, 20, 1.0F, parts), true));
	}

	private static final class Block {
		final Vector3f offset;
		final float scale;
		final BlockState state;
		final boolean leaf;
		final BlockModelRenderState model = new BlockModelRenderState();
		int light;

		Block(Vector3f offset, float scale, BlockState state) {
			this.offset = offset;
			this.scale = scale;
			this.state = state;
			this.leaf = state.is(BlockTags.LEAVES);
		}
	}

	// Các khối cùng độ cao: nghiêng cùng góc.
	private static final class Layer {
		final List<Block> blocks = new ArrayList<>();
		float lag;
	}

	private static final class Tree {
		private static final float WHIP = 2.4F; // ngọn chậm hơn gốc chừng này tick: thân hơi cong lại khi ngã, chạm đất thì quất xuống

		final ClientLevel level;
		final Vec3 pivot;
		final Vector3f axis;
		final Vec3 forward;
		final int duration;
		final boolean rehearsal;
		final Map<Float, Layer> layers = new TreeMap<>();
		final List<Block> logs = new ArrayList<>();
		final List<Block> leaves = new ArrayList<>();
		final RandomSource random = RandomSource.create();
		float height = 1.0F;
		ParticleOptions leafParticle;
		ParticleOptions chipParticle;
		int age;

		Tree(ClientLevel level, TreeFallPayload p, boolean rehearsal) {
			this.level = level;
			this.rehearsal = rehearsal;
			this.pivot = TreeFall.pivot(p.origin(), p.dirX(), p.dirZ());
			this.axis = TreeFall.axis(p.dirX(), p.dirZ());
			this.forward = new Vec3(p.dirX(), 0.0, p.dirZ());
			this.duration = p.duration();
			Minecraft mc = Minecraft.getInstance();
			BlockModelResolver resolver = new BlockModelResolver(mc.getModelManager());
			for (TreeFallPayload.Part part : p.parts()) {
				BlockState state = part.state();
				BlockPos pos = part.pos();
				Block block = new Block(new Vector3f((float) (pos.getX() - pivot.x), (float) (pos.getY() - pivot.y), (float) (pos.getZ() - pivot.z)),
						state.is(BlockTags.LEAVES) ? p.leafScale() : 1.0F, state);
				resolver.update(block.model, state, DisplayRenderer.BLOCK_DISPLAY_CONTEXT);
				tint(mc, block.model, state, pos);
				layers.computeIfAbsent(block.offset.y, y -> new Layer()).blocks.add(block);
				(block.leaf ? leaves : logs).add(block);
				height = Math.max(height, block.offset.y + 1.0F);
				if (block.leaf && leafParticle == null) {
					leafParticle = FallEffects.leaf(level, state, pos);
				} else if (!block.leaf && chipParticle == null) {
					chipParticle = FallEffects.chip(state);
				}
			}
			if (chipParticle == null) {
				chipParticle = FallEffects.chip(Blocks.OAK_LOG.defaultBlockState());
			}
			layers.forEach((y, layer) -> {
				float up = Math.clamp(y / height, 0.0F, 1.0F);
				layer.lag = WHIP * up * up;
			});
			light(0.0F);
		}

		// Màu theo quần xã tại chỗ cây đứng, không thì lá đổi màu ngay lúc bắt đầu ngã.
		private void tint(Minecraft mc, BlockModelRenderState model, BlockState state, BlockPos pos) {
			IntList tints = model.tintLayers();
			List<BlockTintSource> sources = mc.getBlockColors().getTintSources(state);
			for (int i = 0; i < tints.size() && i < sources.size(); i++) {
				tints.set(i, sources.get(i).colorInWorld(state, level, pos));
			}
		}

		// Tâm khối đang ở đâu khi thân nghiêng `angle`.
		private Vec3 at(Block block, float angle) {
			Vector3f p = new Vector3f(block.offset).add(0.5F, 0.5F, 0.5F).rotateAxis(angle, axis.x, axis.y, axis.z);
			return pivot.add(p.x, p.y, p.z);
		}

		// Ánh sáng ở chỗ khối đang tới. Lọt vào đất đá thì giữ mức cũ, không tối sầm.
		private void light(float angle) {
			for (Layer layer : layers.values()) {
				for (Block block : layer.blocks) {
					BlockPos at = BlockPos.containing(at(block, angle));
					if (block.light == 0 || !level.getBlockState(at).canOcclude()) {
						block.light = LightCoordsUtil.getLightCoords(level, at);
					}
				}
			}
		}

		boolean tick(ClientLevel current) {
			if (current != level || ++age > FallMotion.total(duration)) {
				return true;
			}
			if (age <= duration && age % 3 == 1) { // tick 1: các khối thật vừa biến mất, trời đã rọi vào trong tán
				light(FallMotion.angle(age, duration));
			}
			if (!rehearsal) {
				effects();
			}
			return false;
		}

		// ---------- Tiếng và hạt ----------

		private float pitch() { // cây càng to tiếng càng trầm
			return Math.clamp(1.22F - height * 0.022F, 0.72F, 1.15F) * (0.95F + random.nextFloat() * 0.1F);
		}

		private Vec3 middle() {
			return pivot.add(0.0, height * 0.55 * Math.cos(FallMotion.angle(age, duration)), 0.0)
					.add(forward.scale(height * 0.55 * Math.sin(FallMotion.angle(age, duration))));
		}

		// Thân nứt toác ở gốc, mảnh gỗ văng ra.
		void crack() {
			Vec3 stump = pivot.add(forward.scale(-0.5)).add(0.0, 0.9, 0.0);
			FallEffects.sound(level, stump, "tree.crack", 1.6F, pitch());
			FallEffects.sound(level, stump, "minecraft:block.wood.break", 1.0F, 0.6F);
			for (int i = FallEffects.count(18); i > 0; i--) {
				FallEffects.spawn(level, chipParticle, stump, FallEffects.burst(random, 0.22, 0.28), 20 + random.nextInt(20));
			}
		}

		private void effects() {
			float angle = FallMotion.angle(age, duration);
			if (age == 3) {
				FallEffects.sound(level, pivot.add(0.0, 1.0, 0.0), "tree.creak", 1.1F, pitch());
			}
			if (age == Math.max(2, duration - 32) && !leaves.isEmpty()) {
				FallEffects.sound(level, middle(), "tree.whoosh", 1.0F, 1.0F);
			}
			if (age < duration) {
				// Tán rẽ gió: càng nhanh càng nhiều lá rụng, bay ngược lại phía sau.
				float speed = age / (float) duration;
				int shed = FallEffects.count(10);
				for (int i = random.nextFloat() * 10.0F < shed * speed ? 1 + (int) (speed * 3.0F) : 0; i > 0; i--) {
					shed(angle, forward.scale(-0.05).add(FallEffects.burst(random, 0.05, 0.04)));
				}
			} else if (age == duration) {
				land(angle);
			} else if (age == duration + FallMotion.SECOND_HIT) {
				FallEffects.sound(level, middle(), "tree.rustle", 1.0F, 0.9F);
				FallEffects.sound(level, middle(), "minecraft:block.wood.fall", 1.0F, 0.6F);
				for (int i = FallEffects.count(16); i > 0; i--) {
					shed(angle, FallEffects.burst(random, 0.12, 0.14));
				}
			} else if (age == duration + FallMotion.BOUNCE) {
				// Tan đi: lá bung ra, mảnh gỗ vụn.
				FallEffects.sound(level, middle(), "tree.rustle", 0.8F, 1.1F);
				for (int i = FallEffects.count(45); i > 0; i--) {
					shed(angle, FallEffects.burst(random, 0.10, 0.12));
				}
				for (int i = FallEffects.count(30); i > 0; i--) {
					chip(angle, 0.12, 0.16);
				}
			}
		}

		private void land(float angle) {
			Vec3 middle = middle();
			float pitch = pitch();
			FallEffects.sound(level, middle, "tree.crash", 2.2F, pitch);
			FallEffects.sound(level, middle, "minecraft:block.wood.break", 1.4F, 0.5F);
			if (!leaves.isEmpty()) { // bản thu tiếng lá của game, vài lớp lệch nhau
				Vec3 crown = pivot.add(forward.scale(height * 0.85));
				FallEffects.sound(level, crown, "tree.rustle", 1.4F, 0.85F);
				FallEffects.sound(level, crown, "minecraft:block.grass.break", 1.2F, 0.6F);
				FallEffects.sound(level, middle, "minecraft:block.grass.break", 1.0F, 0.8F);
			}
			for (int i = FallEffects.count(75); i > 0; i--) {
				shed(angle, FallEffects.burst(random, 0.24, 0.26));
			}
			for (int i = FallEffects.count(55); i > 0; i--) {
				chip(angle, 0.22, 0.30);
			}
			for (int i = FallEffects.count(30); i > 0; i--) { // đất, cỏ dưới thân bật lên
				Vec3 at = pivot.add(forward.scale(height * random.nextDouble())).add(random.nextDouble() - 0.5, 0.1, random.nextDouble() - 0.5);
				BlockState ground = level.getBlockState(BlockPos.containing(at.x, at.y - 0.6, at.z));
				if (!ground.isAir()) {
					FallEffects.spawn(level, FallEffects.chip(ground), at, FallEffects.burst(random, 0.15, 0.22), 15 + random.nextInt(20));
				}
			}
		}

		private void shed(float angle, Vec3 speed) {
			if (!leaves.isEmpty()) {
				Vec3 at = at(leaves.get(random.nextInt(leaves.size())), angle).add(random.nextDouble() - 0.5, random.nextDouble() * 0.6, random.nextDouble() - 0.5);
				FallEffects.spawn(level, leafParticle, at, speed, 45 + random.nextInt(50));
			}
		}

		private void chip(float angle, double side, double up) {
			if (!logs.isEmpty()) {
				Vec3 at = at(logs.get(random.nextInt(logs.size())), angle).add(random.nextDouble() - 0.5, 0.3, random.nextDouble() - 0.5);
				FallEffects.spawn(level, chipParticle, at, FallEffects.burst(random, side, up), 20 + random.nextInt(25));
			}
		}

		// ---------- Vẽ ----------

		void submit(PoseStack pose, SubmitNodeCollector out, Vec3 camera, float partial) {
			float time = age + partial;
			float size = FallMotion.size(time, duration);
			if (size <= 0.0F) {
				return;
			}
			pose.pushPose();
			pose.translate(pivot.x - camera.x, pivot.y - camera.y, pivot.z - camera.z);
			if (rehearsal) {
				pose.scale(0.0005F, 0.0005F, 0.0005F);
			}
			for (Layer layer : layers.values()) {
				pose.pushPose();
				pose.rotate(new Quaternionf().rotateAxis(FallMotion.angle(time - layer.lag, duration), axis));
				for (Block block : layer.blocks) {
					float scale = block.scale * size;
					float shift = (1.0F - scale) / 2.0F; // phóng to / thu nhỏ quanh tâm khối
					pose.pushPose();
					pose.translate(block.offset.x + shift, block.offset.y + shift, block.offset.z + shift);
					if (scale != 1.0F) {
						pose.scale(scale, scale, scale);
					}
					block.model.submit(pose, out, block.light, OverlayTexture.NO_OVERLAY, 0);
					pose.popPose();
				}
				pose.popPose();
			}
			pose.popPose();
		}
	}
}

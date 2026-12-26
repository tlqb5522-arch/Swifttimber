package com.tranquoc.swifttimber.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tranquoc.swifttimber.FallMotion;
import com.tranquoc.swifttimber.TreeFall;
import com.tranquoc.swifttimber.TreeFallPayload;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// Vẽ cây đang ngã ngay trên máy chơi: không có thực thể nào, góc tính lại cho TỪNG KHUNG HÌNH theo đồng hồ của máy chơi,
// nên không phụ thuộc nhịp máy chủ và không khựng. Lá giữ đúng màu quần xã.
public final class FallingTrees implements ClientModInitializer {
	private static final List<Tree> TREES = new ArrayList<>();

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(TreeFallPayload.TYPE, (payload, context) -> start(payload));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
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
			TREES.add(new Tree(level, payload));
		}
	}

	private static final class Block {
		final Vector3f offset;
		final float scale;
		final BlockModelRenderState model = new BlockModelRenderState();
		int light;

		Block(Vector3f offset, float scale) {
			this.offset = offset;
			this.scale = scale;
		}
	}

	private static final class Tree {
		final ClientLevel level;
		final Vec3 pivot;
		final Vector3f axis;
		final int duration;
		final List<Block> blocks = new ArrayList<>();
		int age;

		Tree(ClientLevel level, TreeFallPayload p) {
			this.level = level;
			this.pivot = TreeFall.pivot(p.origin(), p.dirX(), p.dirZ());
			this.axis = TreeFall.axis(p.dirX(), p.dirZ());
			this.duration = p.duration();
			Minecraft mc = Minecraft.getInstance();
			BlockModelResolver resolver = new BlockModelResolver(mc.getModelManager());
			for (TreeFallPayload.Part part : p.parts()) {
				BlockState state = part.state();
				BlockPos pos = part.pos();
				Block block = new Block(new Vector3f((float) (pos.getX() - pivot.x), (float) (pos.getY() - pivot.y), (float) (pos.getZ() - pivot.z)),
						state.is(BlockTags.LEAVES) ? p.leafScale() : 1.0F);
				resolver.update(block.model, state, DisplayRenderer.BLOCK_DISPLAY_CONTEXT);
				tint(mc, block.model, state, pos);
				blocks.add(block);
			}
			light(0.0F);
		}

		// Màu theo quần xã tại chỗ cây đứng, không thì lá đổi màu ngay lúc bắt đầu ngã.
		private void tint(Minecraft mc, BlockModelRenderState model, BlockState state, BlockPos pos) {
			IntList layers = model.tintLayers();
			List<BlockTintSource> sources = mc.getBlockColors().getTintSources(state);
			for (int i = 0; i < layers.size() && i < sources.size(); i++) {
				layers.set(i, sources.get(i).colorInWorld(state, level, pos));
			}
		}

		// Ánh sáng ở chỗ khối đang tới. Lọt vào đất đá thì giữ mức cũ, không tối sầm.
		private void light(float angle) {
			Quaternionf rotation = new Quaternionf().rotateAxis(angle, axis);
			for (Block block : blocks) {
				Vector3f p = rotation.transform(new Vector3f(block.offset).add(0.5F, 0.5F, 0.5F));
				BlockPos at = BlockPos.containing(pivot.x + p.x, pivot.y + p.y, pivot.z + p.z);
				int now = LightCoordsUtil.getLightCoords(level, at);
				if (block.light == 0 || !level.getBlockState(at).canOcclude()) {
					block.light = now;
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
			return false;
		}

		void submit(PoseStack pose, SubmitNodeCollector out, Vec3 camera, float partial) {
			float time = age + partial;
			float size = FallMotion.size(time, duration);
			if (size <= 0.0F) {
				return;
			}
			pose.pushPose();
			pose.translate(pivot.x - camera.x, pivot.y - camera.y, pivot.z - camera.z);
			pose.rotate(new Quaternionf().rotateAxis(FallMotion.angle(time, duration), axis));
			for (Block block : blocks) {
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
	}
}

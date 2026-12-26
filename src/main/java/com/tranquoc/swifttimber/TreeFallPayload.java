package com.tranquoc.swifttimber;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

// Một cây bắt đầu đổ. Gửi đúng một lần; máy chơi tự tính góc cho từng khung hình (client/FallingTrees).
public record TreeFallPayload(BlockPos origin, float dirX, float dirZ, int duration, float leafScale, List<Part> parts)
		implements CustomPacketPayload {
	public record Part(BlockPos pos, BlockState state) {}

	public static final Type<TreeFallPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(SwiftTimber.MOD_ID, "tree_fall"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TreeFallPayload> CODEC = StreamCodec.of(TreeFallPayload::write, TreeFallPayload::read);

	private static void write(RegistryFriendlyByteBuf buf, TreeFallPayload p) {
		buf.writeBlockPos(p.origin);
		buf.writeFloat(p.dirX);
		buf.writeFloat(p.dirZ);
		buf.writeVarInt(p.duration);
		buf.writeFloat(p.leafScale);
		buf.writeVarInt(p.parts.size());
		for (Part part : p.parts) {
			buf.writeBlockPos(part.pos);
			buf.writeVarInt(Block.getId(part.state));
		}
	}

	private static TreeFallPayload read(RegistryFriendlyByteBuf buf) {
		BlockPos origin = buf.readBlockPos();
		float x = buf.readFloat();
		float z = buf.readFloat();
		int duration = buf.readVarInt();
		float leafScale = buf.readFloat();
		int size = buf.readVarInt();
		List<Part> parts = new ArrayList<>(Math.min(size, 1024));
		for (int i = 0; i < size; i++) {
			parts.add(new Part(buf.readBlockPos(), Block.stateById(buf.readVarInt())));
		}
		return new TreeFallPayload(origin, x, z, duration, leafScale, parts);
	}

	@Override
	public Type<TreeFallPayload> type() {
		return TYPE;
	}
}

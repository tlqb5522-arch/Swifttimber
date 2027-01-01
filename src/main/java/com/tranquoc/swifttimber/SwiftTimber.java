package com.tranquoc.swifttimber;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Swift Timber: chặt một khúc gỗ của cây tự nhiên bằng rìu thì cả cây đổ ngay trong cùng tick, lá mất cây rụng luôn.
// Ngồi xổm để chặt từng khúc như thường. Máy chơi không bắt buộc cài; có cài thì cây ngã do máy chơi tự vẽ, mượt hơn.
public class SwiftTimber implements ModInitializer {
	public static final String MOD_ID = "swifttimber";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		SwiftTimberConfig.load();
		ServerLifecycleEvents.SERVER_STARTING.register(server -> SwiftTimberConfig.load()); // vào lại thế giới là đọc lại cấu hình
		PayloadTypeRegistry.clientboundPlay().registerLarge(TreeFallPayload.TYPE, TreeFallPayload.CODEC, 1 << 20);
		TreeFall.register();
		// Tính nháp đồ rơi của lá khi mở thế giới: cây đầu tiên khỏi giật vì game mới nạp mã.
		ServerLifecycleEvents.SERVER_STARTED.register(server -> LeafDrops.rehearse(server.overworld()));
		// Khúc đầu tiên người chơi tự chặt xong (game đã xử lý: đồ rơi, mòn rìu...) thì hạ phần còn lại của cây.
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
				TreeFeller.onBlockBroken(serverLevel, serverPlayer, pos, state);
			}
		});
	}
}

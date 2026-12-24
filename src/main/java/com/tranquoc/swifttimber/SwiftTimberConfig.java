package com.tranquoc.swifttimber;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

// config/swifttimber.json — sửa xong vào lại thế giới (hoặc khởi động lại server) là có tác dụng.
public class SwiftTimberConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SwiftTimberConfig instance = new SwiftTimberConfig();

	// Số khúc gỗ tối đa mỗi cây (tính cả khúc đầu tiên). Cây của Better Trees to, nên để rộng.
	public int maxLogs = 512;
	// Ngồi xổm thì chỉ chặt một khúc như thường.
	public boolean sneakToChopOne = true;
	// Phải cầm rìu mới đổ cả cây (tay không vẫn được nếu bật bareHands).
	public boolean requireAxe = true;
	// Tay không cũng đổ cả cây (đầu game chưa có rìu).
	public boolean bareHands = true;
	// Chặt từng khúc (ngồi xổm, không đổ cây) thì lá hết gỗ giữ vẫn rụng ngay, không chờ tự rụng.
	public boolean fastLeafDecay = true;
	// Cây phải có ít nhất chừng này Lá tự nhiên (không do người đặt) quanh thân, để không phá nhà gỗ.
	public int minLeaves = 4;
	// Lá không còn khúc gỗ nào giữ thì rụng ngay (rơi Cây non, Táo, Que như lá tự rụng).
	public boolean breakLeaves = true;
	// Gom đồ rơi và kinh nghiệm về chân người chơi.
	public boolean gatherDrops = true;
	// Dừng khi rìu chỉ còn chừng này độ bền (không làm gãy rìu).
	public int keepDurability = 1;
	// Hoạt ảnh cây ngã (dùng Block Display có sẵn của game, máy chơi không cần cài mod).
	public boolean animation = true;
	// Thời gian cây ngã, tính bằng tick (20 tick = 1 giây).
	public int animationTicks = 30;
	// Lá cũng ngã theo cây; tắt thì lá tan thành hạt ngay.
	public boolean animateLeaves = true;
	// Cây nhiều khối hơn mức này thì chỉ thân và cành ngã (lá tan); thân cành vẫn vượt thì đổ tức thì.
	public int maxAnimatedBlocks = 400;
	// Chế độ Sáng tạo cũng đổ cả cây.
	public boolean inCreative = false;
	// Ghi vào latest.log lý do mỗi lần chặt gỗ mà cây không đổ (để dò lỗi).
	public boolean debug = false;

	public static SwiftTimberConfig get() {
		return instance;
	}

	public static void load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("swifttimber.json");
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file)) {
				SwiftTimberConfig read = GSON.fromJson(reader, SwiftTimberConfig.class);
				if (read != null) {
					instance = read;
				}
			} catch (IOException | RuntimeException e) {
				SwiftTimber.LOGGER.warn("Could not read {}, using defaults", file, e);
			}
		}
		try (Writer writer = Files.newBufferedWriter(file)) {
			GSON.toJson(instance, writer); // ghi lại để có đủ mục mới
		} catch (IOException e) {
			SwiftTimber.LOGGER.warn("Could not write {}", file, e);
		}
	}
}

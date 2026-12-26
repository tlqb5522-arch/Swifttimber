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
	// Hoạt ảnh cây ngã.
	public boolean animation = true;
	// Thời gian ngã của cây cao cỡ 9 khối, tính bằng tick (20 tick = 1 giây); cây cao hơn đổ lâu hơn một chút.
	public int animationTicks = 42;
	// Độ to của tiếng cây đổ (0: tắt) và lượng hạt lá, mảnh gỗ (0: tắt, 2: gấp đôi). Chỉ có tác dụng trên máy chơi có cài mod.
	public float fallSoundVolume = 1.0F;
	public float fallParticles = 1.0F;
	// Lá cũng ngã theo cây; tắt thì lá tan thành hạt ngay.
	public boolean animateLeaves = true;
	// Số khối tối đa cùng ngã trong hoạt ảnh. Cây to hơn thì vẽ bớt lá (lá còn lại to lên cho tán vẫn dày);
	// riêng thân cành đã vượt mức này thì cây đổ tức thì, không có hoạt ảnh.
	public int maxAnimatedBlocks = 180;
	// Như trên, khi máy chơi tự vẽ (có cài mod): không tốn thực thể nên vẽ được nhiều hơn.
	public int maxDrawnBlocks = 700;
	// Số khối đầu có hạt và tiếng vỡ lúc cây gãy; các khối sau vỡ lặng để không tụt khung hình.
	public int breakEffects = 6;
	// Chế độ Sáng tạo cũng đổ cả cây.
	public boolean inCreative = false;
	// Phiên bản file cấu hình (mod tự ghi, đừng sửa).
	public int configVersion = 0;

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
					if (read.configVersion < 2 && read.maxAnimatedBlocks == 400) {
						read.maxAnimatedBlocks = 180; // mức mặc định cũ, nặng máy
					}
				}
			} catch (IOException | RuntimeException e) {
				SwiftTimber.LOGGER.warn("Could not read {}, using defaults", file, e);
			}
		}
		if (instance.configVersion < 3 && instance.maxDrawnBlocks == 320) {
			instance.maxDrawnBlocks = 700; // mức cũ làm tán cây to thưa đi đột ngột lúc gãy
		}
		if (instance.configVersion < 4 && instance.animationTicks == 30) {
			instance.animationTicks = 42; // mặc định cũ đổ hơi nhanh
		}
		instance.configVersion = 4;
		try (Writer writer = Files.newBufferedWriter(file)) {
			GSON.toJson(instance, writer); // ghi lại để có đủ mục mới
		} catch (IOException e) {
			SwiftTimber.LOGGER.warn("Could not write {}", file, e);
		}
	}
}

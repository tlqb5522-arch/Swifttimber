package com.tranquoc.swifttimber;

// Chuyển động của cây ngã theo thời gian (tick, có phần lẻ): máy chủ và máy chơi dùng chung để tiếng, bụi, đồ rơi khớp hình.
public final class FallMotion {
	public static final int BOUNCE = 13;      // chạm đất: nảy lên một nhịp rõ, một nhịp nhỏ
	public static final int SECOND_HIT = 8;   // nhịp đầu rơi xuống lại sau chừng này tick
	public static final int SHRINK = 5;       // rồi thu nhỏ dần, không biến mất đột ngột
	public static final float FLAT = (float) (Math.PI / 2.0);
	private static final float HOP = 0.13F;   // nảy cao khoảng 7,5°
	private static final float SMALL_HOP = 0.035F;

	private FallMotion() {}

	// Cây cao đổ lâu hơn cây thấp (như con lắc: theo căn bậc hai chiều cao). ticks: thời gian của cây cao cỡ 9 khối.
	public static int duration(int ticks, float height) {
		return Math.max(10, Math.round(ticks * Math.clamp((float) Math.sqrt(height / 9.0F), 0.8F, 1.3F)));
	}

	public static int total(int duration) {
		return duration + BOUNCE + SHRINK;
	}

	// Nghiêng ngay từ khung hình đầu (không đứng im sau khi gỗ vỡ) rồi đổ nhanh dần, chạm đất ở 90° thì nảy hai nhịp.
	public static float angle(float age, int duration) {
		if (age >= duration) {
			float b = age - duration;
			if (b < SECOND_HIT) {
				return FLAT - HOP * (float) Math.sin(Math.PI * b / SECOND_HIT);
			}
			b = Math.min(1.0F, (b - SECOND_HIT) / (BOUNCE - SECOND_HIT));
			return FLAT - SMALL_HOP * (float) Math.sin(Math.PI * b);
		}
		float t = Math.max(0.0F, age / duration);
		return FLAT * t * (0.12F + t * (0.33F + 0.55F * t));
	}

	public static float size(float age, int duration) {
		return Math.clamp((total(duration) - age) / SHRINK, 0.0F, 1.0F);
	}
}

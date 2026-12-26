package com.tranquoc.swifttimber;

// Chuyển động của cây ngã theo thời gian (tick, có phần lẻ): máy chủ và máy chơi dùng chung để tiếng, bụi, đồ rơi khớp hình.
public final class FallMotion {
	public static final int BOUNCE = 8;  // chạm đất nảy nhẹ
	public static final int SHRINK = 5;  // rồi thu nhỏ dần, không biến mất đột ngột
	public static final float FLAT = (float) (Math.PI / 2.0);

	private FallMotion() {}

	public static int total(int duration) {
		return duration + BOUNCE + SHRINK;
	}

	// Nghiêng ngay từ khung hình đầu (không đứng im sau khi gỗ vỡ) rồi đổ nhanh dần, chạm đất ở 90° thì nảy lên chừng 3° rồi nằm yên.
	public static float angle(float age, int duration) {
		if (age >= duration) {
			float b = Math.min(1.0F, (age - duration) / BOUNCE);
			return FLAT - 0.07F * (float) Math.sin(Math.PI * b) * (1.0F - b);
		}
		float t = Math.max(0.0F, age / duration);
		return FLAT * t * (0.15F + t * (0.4F + 0.45F * t));
	}

	public static float size(float age, int duration) {
		return Math.clamp((total(duration) - age) / SHRINK, 0.0F, 1.0F);
	}
}

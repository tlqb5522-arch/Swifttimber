package com.tranquoc.swifttimber.client;

import com.tranquoc.swifttimber.SwiftTimber;
import com.tranquoc.swifttimber.SwiftTimberConfig;
import com.tranquoc.swifttimber.mixin.LeafParticleAccessor;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.UntintedParticleLeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Hạt (lá bay, mảnh gỗ, đất) và tiếng của cây đổ, chỉ có trên máy chơi.
final class FallEffects {
	private FallEffects() {}

	// Hạt lá đúng loại lá: lá của game và mod có hạt riêng thì dùng hạt đó, còn lại là hạt lá nhuộm màu tán.
	static ParticleOptions leaf(ClientLevel level, BlockState state, BlockPos pos) {
		if (state.getBlock() instanceof UntintedParticleLeavesBlock block) {
			return ((LeafParticleAccessor) block).swifttimber$leafParticle();
		}
		List<BlockTintSource> tints = Minecraft.getInstance().getBlockColors().getTintSources(state);
		int color = tints.isEmpty() ? state.getMapColor(level, pos).col : tints.get(0).colorInWorld(state, level, pos);
		return ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, 0xFF000000 | color);
	}

	static ParticleOptions chip(BlockState state) {
		return new BlockParticleOption(ParticleTypes.BLOCK, state);
	}

	// Bao nhiêu hạt, theo mức hạt trong cài đặt đồ họa.
	static int count(int full) {
		float share = switch (Minecraft.getInstance().options.particles().get()) {
			case ALL -> 1.0F;
			case DECREASED -> 0.5F;
			case MINIMAL -> 0.15F;
		};
		return Math.round(full * share * Math.max(0.0F, SwiftTimberConfig.get().fallParticles));
	}

	static void spawn(ClientLevel level, ParticleOptions options, Vec3 at, Vec3 speed, int life) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(at).mutable();
		double y = at.y;
		for (int i = 0; i < 3 && level.getBlockState(pos).canOcclude(); i++) { // khối lọt vào đất: đưa hạt lên mặt đất
			pos.move(0, 1, 0);
			y = pos.getY() + 0.05;
		}
		Particle particle = Minecraft.getInstance().particleEngine.createParticle(options, at.x, y, at.z, 0.0, 0.0, 0.0);
		if (particle != null) {
			particle.setParticleSpeed(speed.x, speed.y, speed.z);
			particle.setLifetime(life);
		}
	}

	// Bắn tung tóe: ra ngoài và lên trên.
	static Vec3 burst(RandomSource random, double side, double up) {
		double turn = random.nextDouble() * Math.PI * 2.0;
		double out = side * (0.3 + 0.7 * random.nextDouble());
		return new Vec3(Math.cos(turn) * out, up * (0.35 + 0.65 * random.nextDouble()), Math.sin(turn) * out);
	}

	static void sound(ClientLevel level, Vec3 at, String name, float volume, float pitch) {
		float master = SwiftTimberConfig.get().fallSoundVolume;
		if (master <= 0.0F) {
			return;
		}
		Identifier id = name.indexOf(':') >= 0 ? Identifier.parse(name) : Identifier.fromNamespaceAndPath(SwiftTimber.MOD_ID, name);
		SoundEvent event = SoundEvent.createVariableRangeEvent(id);
		level.playLocalSound(at.x, at.y, at.z, event, SoundSource.BLOCKS, volume * master, pitch, false);
	}
}

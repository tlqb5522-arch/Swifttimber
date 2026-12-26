package com.tranquoc.swifttimber.mixin;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.block.UntintedParticleLeavesBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Hạt lá rơi riêng của loại lá (Anh đào, Sồi nhạt, lá của mod khác).
@Mixin(UntintedParticleLeavesBlock.class)
public interface LeafParticleAccessor {
	@Accessor("leafParticle")
	ParticleOptions swifttimber$leafParticle();
}

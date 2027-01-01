package com.tranquoc.swifttimber.mixin;

import com.tranquoc.swifttimber.FellBatch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.LevelEvent;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
	@Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
	private void swifttimber$mergeDrops(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (FellBatch.absorb((ServerLevel) (Object) this, entity)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "levelEvent(Lnet/minecraft/world/entity/Entity;ILnet/minecraft/core/BlockPos;I)V", at = @At("HEAD"), cancellable = true)
	private void swifttimber$fewerBreakEffects(@Nullable Entity source, int type, BlockPos pos, int data, CallbackInfo ci) {
		// Game phá khối bằng mã có cả tiếng (2001); mã chỉ có hạt (2014) là mã khác.
		if ((type == LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK || type == LevelEvent.PARTICLES_DESTROY_BLOCK) && FellBatch.muteBreakEffect((ServerLevel) (Object) this)) {
			ci.cancel();
		}
	}
}

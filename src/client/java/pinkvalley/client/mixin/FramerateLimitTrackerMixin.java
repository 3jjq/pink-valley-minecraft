package pinkvalley.client.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.mojang.blaze3d.platform.FramerateLimitTracker.FramerateThrottleReason;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pinkvalley.client.PlayScreen;

/** Menus outside a world are held at 60 pictures per second. Our game is such a menu to Minecraft, but follows the player's own limit. */
@Mixin(FramerateLimitTracker.class)
abstract class FramerateLimitTrackerMixin {
	@Shadow @Final private Minecraft minecraft;

	@Inject(method = "getThrottleReason", at = @At("RETURN"), cancellable = true)
	private void pinkvalley$fullSpeed(CallbackInfoReturnable<FramerateThrottleReason> r) {
		if (r.getReturnValue() == FramerateThrottleReason.OUT_OF_LEVEL_MENU && minecraft.gui.screen() instanceof PlayScreen) r.setReturnValue(FramerateThrottleReason.NONE);
	}
}

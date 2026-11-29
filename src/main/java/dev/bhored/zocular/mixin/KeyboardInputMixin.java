package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.CameraControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends Input {
	@Inject(method = "tick", at = @At("TAIL"))
	private void zocular$freezePlayer(boolean slow, float slowFactor, CallbackInfo ci) {
		// The movement keys are flying the free camera, so the player stands still.
		CameraControl control = CameraControl.get();
		if (control.freezesPlayer()) {
			up = false;
			down = false;
			left = false;
			right = false;
			jumping = false;
			shiftKeyDown = false;
			forwardImpulse = 0.0F;
			leftImpulse = 0.0F;
		} else if (control.mode() == CameraControl.Mode.OVERHEAD && Minecraft.getInstance().player != null) {
			LocalPlayer player = Minecraft.getInstance().player;
			if (control.rpgActive()) {
				// Face the way the keys point on screen, then just walk forwards.
				float heading = control.rpgHeading(leftImpulse, forwardImpulse);
				if (!Float.isNaN(heading)) {
					float yaw = player.getYRot() + Mth.wrapDegrees(heading - player.getYRot());
					player.setYRot(yaw);
					player.setYHeadRot(yaw);
					forwardImpulse = Math.min(1.0F, (float) Math.sqrt(leftImpulse * leftImpulse + forwardImpulse * forwardImpulse));
					leftImpulse = 0.0F;
					up = true;
					down = false;
					left = false;
					right = false;
				}
				return;
			}
			if (control.leagueActive()) {
				// Shift is the build modifier in League mode, so it doesn't crouch.
				boolean manual = leftImpulse * leftImpulse + forwardImpulse * forwardImpulse > 1.0E-4F;
				if (manual) {
					control.overhead().clearWalk();
				} else {
					Vec2 walk = control.overhead().walkInput(player);
					if (walk != null) {
						// Hop up single blocks on the way, like League's pathing would go round them.
						jumping = jumping || player.horizontalCollision && player.onGround();
						up = true;
						down = false;
						left = false;
						right = false;
						shiftKeyDown = false;
						leftImpulse = walk.x;
						forwardImpulse = walk.y;
						return;
					}
				}
				shiftKeyDown = false;
			}
			// The player faces the cursor, so turn the keys to match the screen: forward is always up.
			float turn = control.overheadMoveTurn(player);
			float cos = Mth.cos(turn);
			float sin = Mth.sin(turn);
			float x = leftImpulse;
			float y = forwardImpulse;
			leftImpulse = x * cos - y * sin;
			forwardImpulse = y * cos + x * sin;
		}
	}
}

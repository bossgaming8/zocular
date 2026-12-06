package dev.bhored.zocular.util;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class Motion {
	private Motion() {
	}

	/**
	 * How far to move toward a target this frame so the gap shrinks exponentially, independent of frame rate.
	 * {@code seconds} is the time constant; zero or less means "snap".
	 */
	public static double follow(double seconds, double dt) {
		return seconds <= 0.0 ? 1.0 : 1.0 - Math.exp(-dt / seconds);
	}

	/**
	 * Eases {@code current} after a target that moved from {@code previousTarget} to {@code target} over the last
	 * {@code dt} seconds, with time constant {@code seconds}.
	 *
	 * <p>{@link #follow} treats the target as if it had jumped there at the end of the frame, so how far behind a moving
	 * target it trails depends on how long each frame took. Frames never take exactly the same time, so a camera
	 * eased that way after a player flying past shivers against them. This assumes the target moved at a steady speed
	 * through the frame instead (the exact answer for that case), which keeps the gap the same whatever the frame
	 * times are: a steadily moving player stays still on screen.
	 */
	public static double trail(double current, double previousTarget, double target, double seconds, double dt) {
		if (seconds <= 0.0) {
			return target;
		}
		double x = Math.max(dt, 0.0) / seconds;
		double keep = Math.exp(-x);
		// (1 - e^-x) / x, which tends to 1 as x goes to 0.
		double ramp = x < 1.0E-6 ? 1.0 - x * 0.5 : (1.0 - keep) / x;
		return target - (target - previousTarget) * ramp + (current - previousTarget) * keep;
	}

	public static Vec3 trail(Vec3 current, Vec3 previousTarget, Vec3 target, double seconds, double dt) {
		return new Vec3(
			trail(current.x, previousTarget.x, target.x, seconds, dt),
			trail(current.y, previousTarget.y, target.y, seconds, dt),
			trail(current.z, previousTarget.z, target.z, seconds, dt)
		);
	}

	/** {@link #trail} for an angle in degrees, taking the short way round. */
	public static float trailDegrees(float current, float previousTarget, float target, double seconds, double dt) {
		float from = current + Mth.wrapDegrees(previousTarget - current);
		float to = from + Mth.wrapDegrees(target - previousTarget);
		return (float) trail(current, from, to, seconds, dt);
	}

	public static float easeInOut(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float) Math.pow(-2.0F * t + 2.0F, 3.0) / 2.0F;
	}

	public static float easeInOutSine(float t) {
		return 0.5F - 0.5F * Mth.cos(Mth.clamp(t, 0.0F, 1.0F) * Mth.PI);
	}

	public static float easeOut(float t) {
		t = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
		return 1.0F - t * t * t;
	}
}

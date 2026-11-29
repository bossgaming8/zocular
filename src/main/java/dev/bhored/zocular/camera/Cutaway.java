package dev.bhored.zocular.camera;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The RPG view's indoor cutaway. The world projection's near clipping plane is swapped for a level plane at the
 * ceiling, so everything above it (the roof, the floor above, a tree's leaves) is simply not drawn and the room shows
 * from above, the way the handheld games show indoors. Nothing in the world changes.
 *
 * <p>This is the oblique near plane trick from Eric Lengyel's "Oblique View Frustum Depth Projection and Clipping",
 * written for any depth layout: the near and far depth values are read off the matrix, so it works the same for
 * -1..1 and 0..1 depth and for reversed depth.
 */
public final class Cutaway {
	private static final float NEAR = 0.05F;

	private Cutaway() {
	}

	/**
	 * Clips everything above {@code cutY} out of a perspective projection, in place. Does nothing unless the camera
	 * sits above the cut.
	 *
	 * @param projection the world projection matrix (view space to clip space)
	 * @param cameraRotation the camera's rotation; the view rotation is its inverse
	 */
	public static void apply(Matrix4f projection, Quaternionf cameraRotation, double cameraY, double cutY) {
		float height = (float) (cutY - cameraY);
		if (!(height < -0.25F)) {
			return;
		}
		// The plane in view space, positive on the side that stays (below the cut). The camera is on the negative side.
		Vector3f up = cameraRotation.conjugate(new Quaternionf()).transform(new Vector3f(0.0F, 1.0F, 0.0F));
		Vector4f plane = new Vector4f(-up.x, -up.y, -up.z, height);

		float near = depthAt(projection, NEAR);
		float zn = Math.round(near);
		// Standard depth puts the far plane at 1; reversed depth puts it at -1 or 0.
		float zf = zn < 0.5F ? 1.0F : depthAt(projection, 1000.0F) < -0.5F ? -1.0F : 0.0F;
		float range = Math.abs(zf - zn);
		float side = Math.signum(zf - zn);

		// Scale the plane so the new far plane still takes in the old far corners below the cut.
		Matrix4f inverse = projection.invert(new Matrix4f());
		float scale = Float.MAX_VALUE;
		for (int corner = 0; corner < 4; corner++) {
			Vector4f point = inverse.transform(new Vector4f((corner & 1) == 0 ? -1.0F : 1.0F, (corner & 2) == 0 ? -1.0F : 1.0F, zf, 1.0F));
			point.div(point.w);
			float w = projection.m03() * point.x + projection.m13() * point.y + projection.m23() * point.z + projection.m33();
			float onPlane = plane.dot(point);
			if (onPlane > 1.0E-6F && w > 0.0F) {
				scale = Math.min(scale, range * w / onPlane);
			}
		}
		if (scale == Float.MAX_VALUE || !Float.isFinite(scale)) {
			return;
		}

		// New depth row: near becomes the plane, far moves out to the corner found above.
		float a = side * scale;
		projection.m02(zn * projection.m03() + a * plane.x);
		projection.m12(zn * projection.m13() + a * plane.y);
		projection.m22(zn * projection.m23() + a * plane.z);
		projection.m32(zn * projection.m33() + a * plane.w);
	}

	/** Normalized device depth of a point straight ahead at the given distance. */
	private static float depthAt(Matrix4f projection, float distance) {
		Vector4f clip = projection.transform(new Vector4f(0.0F, 0.0F, -distance, 1.0F));
		return clip.z / clip.w;
	}
}

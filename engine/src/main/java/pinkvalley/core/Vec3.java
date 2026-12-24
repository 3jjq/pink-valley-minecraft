package pinkvalley.core;

/** Immutable, so scripts get value semantics for free. */
public record Vec3(double x, double y, double z) {
	public static final Vec3 ZERO = new Vec3(0, 0, 0);

	public Vec3 withX(double v) { return new Vec3(v, y, z); }
	public Vec3 withY(double v) { return new Vec3(x, v, z); }
	public Vec3 withZ(double v) { return new Vec3(x, y, v); }
	public Vec2 xy() { return new Vec2(x, y); }
	public Vec3 plusZ(double d) { return new Vec3(x, y, z + d); }
	public Vec3 withXy(Vec2 v) { return new Vec3(v.x(), v.y(), z); }
	public Vec3 plus(Vec3 o) { return new Vec3(x + o.x, y + o.y, z + o.z); }
	public Vec3 plus(double dx, double dy, double dz) { return new Vec3(x + dx, y + dy, z + dz); }
	public Vec3 minus(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }
	public Vec3 times(double f) { return new Vec3(x * f, y * f, z * f); }
	public double dot(Vec3 o) { return x * o.x + y * o.y + z * o.z; }
	public Vec3 cross(Vec3 o) { return new Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x); }
	public double length() { return Math.sqrt(x * x + y * y + z * z); }
	public double lengthSquared() { return x * x + y * y + z * z; }
	public Vec3 unit() { double l = length(); return l == 0 ? ZERO : times(1 / l); }
	public boolean isZero() { return x == 0 && y == 0 && z == 0; }
}

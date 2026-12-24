package pinkvalley.core;

/** Immutable, so scripts get value semantics for free. */
public record Vec2(double x, double y) {
	public static final Vec2 ZERO = new Vec2(0, 0);

	public Vec2 withX(double v) { return new Vec2(v, y); }
	public Vec2 withY(double v) { return new Vec2(x, v); }
	public Vec2 plus(Vec2 o) { return new Vec2(x + o.x, y + o.y); }
	public Vec2 minus(Vec2 o) { return new Vec2(x - o.x, y - o.y); }
	public Vec2 times(double f) { return new Vec2(x * f, y * f); }
	public double dot(Vec2 o) { return x * o.x + y * o.y; }
	public double length() { return Math.sqrt(x * x + y * y); }
	public double lengthSquared() { return x * x + y * y; }
	public Vec2 unit() { double l = length(); return l == 0 ? ZERO : times(1 / l); }
	/** Direction in degrees. */
	public double angle() { return Math.toDegrees(Math.atan2(y, x)); }
	public static Vec2 polar(double angle, double length) { double r = Math.toRadians(angle); return new Vec2(length * Math.cos(r), length * Math.sin(r)); }
	public Vec3 at(double z) { return new Vec3(x, y, z); }
}

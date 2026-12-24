package pinkvalley.core;

/** ax + by + cz + d = 0, normal pointing into the room (up for floors, down for ceilings). */
public final class Plane {
	public double a, b, c, d;

	public static Plane floor(double z) {
		Plane p = new Plane();
		p.c = 1;
		p.d = -z;
		return p;
	}

	public static Plane ceiling(double z) {
		Plane p = new Plane();
		p.c = -1;
		p.d = z;
		return p;
	}

	public void set(double a, double b, double c, double d) {
		this.a = a;
		this.b = b;
		this.c = c;
		this.d = d;
	}

	public void set(Plane p) {
		set(p.a, p.b, p.c, p.d);
	}

	public double z(double x, double y) {
		return -(a * x + b * y + d) / c;
	}

	public boolean sloped() {
		return a != 0 || b != 0;
	}

	public double ZatPoint(Vec2 v) { return z(v.x(), v.y()); }

	/** Same surface with the normal pointing up. */
	public Plane facingUp() {
		if (c >= 0) return this;
		Plane p = new Plane();
		p.set(-a, -b, -c, -d);
		return p;
	}

	public Plane copy() {
		Plane p = new Plane();
		p.set(this);
		return p;
	}

	public boolean same(Plane p) { return a == p.a && b == p.b && c == p.c && d == p.d; }

	/** Moves the plane up by h. */
	public void raise(double h) {
		d -= h * c;
	}
}

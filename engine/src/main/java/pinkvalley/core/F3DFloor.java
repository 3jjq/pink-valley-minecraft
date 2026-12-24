package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;

/** A solid or liquid floor inside another sector, shaped by its model sector. */
public final class F3DFloor {
	public static final int EXISTS = 1, SOLID = 2, RENDERSIDES = 4, RENDERPLANES = 8, RENDERALL = 12, SWIMMABLE = 0x10, NOSHADE = 0x20, BOTHPLANES = 0x200, TRANSLUCENT = 0x800,
		FOG = 0x1000, INVERTPLANES = 0x2000, ALLSIDES = 0x4000, INVERTSIDES = 0x8000, DOUBLESHADOW = 0x10000, UPPERTEXTURE = 0x20000, LOWERTEXTURE = 0x40000, THINFLOOR = 0x80000,
		NODAMAGE = 0x100000, FIX = 0x200000, INVERTSECTOR = 0x400000, DYNAMIC = 0x800000, CLIPPED = 0x1000000, SEETHROUGH = 0x2000000, SHOOTTHROUGH = 0x4000000, FADEWALLS = 0x8000000,
		ADDITIVETRANS = 0x10000000, FLOOD = 0x20000000, THISINSIDE = 0x40000000, RESET = 0x80000000;

	/** Planes of the sectors that give the shape, so they move along with them. */
	public Plane bottom, top;
	public Sector.Surface bottomSurface, topSurface;
	/** Sector whose light shows on top of the floor. */
	public Sector topLight;
	public int flags, alpha;
	/** The plane belongs to another 3D floor that cuts this one, so it isn't drawn twice. */
	public boolean topCopied, bottomCopied;
	public Line master;
	public Sector model, target;

	public boolean is(int f) { return (flags & f) != 0; }
	boolean solid() { return (flags & (EXISTS | SOLID)) == (EXISTS | SOLID); }

	/** Light that applies below a plane, down to the next entry. */
	public record Light(Plane plane, Sector source, F3DFloor caster) {}

	static void add(Sector sec, Sector model, Line master, int flags, int alpha) {
		if ((flags & THISINSIDE) == 0) {
			if (model.attached.contains(sec)) return;
			model.attached.add(sec);
		}
		F3DFloor f = new F3DFloor();
		f.model = model;
		f.target = sec;
		boolean thin = (flags & THINFLOOR) != 0, fix = (flags & FIX) != 0;
		f.bottom = thin ? model.ceilingplane : model.floorplane;
		f.bottomSurface = model.surface[thin ? Sector.CEILING : Sector.FLOOR];
		f.top = fix ? sec.floorplane : model.ceilingplane;
		f.topSurface = model.surface[fix ? Sector.FLOOR : Sector.CEILING];
		f.topLight = fix ? sec : model;
		if ((flags & INVERTSECTOR) != 0) {
			f.swap();
			if ((flags & SWIMMABLE) != 0) f.bottom = sec.floorplane;
		}
		f.flags = flags;
		f.master = master;
		f.alpha = Math.clamp(alpha, 0, 255);
		if (f.top.sloped() || f.bottom.sloped()) {
			f.alpha = 255;
			f.flags &= ~ADDITIVETRANS;
		}
		if ((flags & THISINSIDE) != 0) f.swap();
		if (!(sec.ffloors instanceof ArrayList)) sec.ffloors = new ArrayList<>();
		sec.ffloors.add(f);
		if ((flags & BOTHPLANES) != 0) add(sec, model, master, EXISTS | THISINSIDE | RENDERPLANES | NOSHADE | SEETHROUGH | SHOOTTHROUGH | flags & (INVERTSECTOR | TRANSLUCENT | ADDITIVETRANS), alpha);
	}

	private void swap() {
		Plane p = top;
		top = bottom;
		bottom = p;
		Sector.Surface s = topSurface;
		topSurface = bottomSurface;
		bottomSurface = s;
	}

	private F3DFloor dynamic() {
		F3DFloor f = new F3DFloor();
		f.bottom = bottom;
		f.top = top;
		f.bottomSurface = bottomSurface;
		f.topSurface = topSurface;
		f.topLight = topLight;
		f.flags = flags;
		f.alpha = alpha;
		f.master = master;
		f.model = model;
		f.target = target;
		f.topCopied = topCopied;
		f.bottomCopied = bottomCopied;
		return f;
	}

	private void clip() { flags = flags & ~EXISTS | CLIPPED; }

	/** Sorts the floors from top to bottom and cuts liquids where solid floors run through them. */
	static void recalculate(Sector sec) {
		if (sec.ffloors.size() < 2) return;
		double cx = sec.centerspot.x(), cy = sec.centerspot.y();
		List<F3DFloor> old = new ArrayList<>(), out = new ArrayList<>();
		for (F3DFloor f : sec.ffloors) {
			if (f.is(DYNAMIC)) continue;
			if (f.is(CLIPPED)) f.flags = f.flags & ~CLIPPED | EXISTS;
			old.add(f);
		}
		F3DFloor clipped = null, solid = null;
		double solidBottom = 0, clippedBottom = 0;
		while (!old.isEmpty()) {
			F3DFloor pick = old.getFirst();
			double height = pick.top.z(cx, cy);
			for (F3DFloor f : old) if (f.top.z(cx, cy) > height) {
				pick = f;
				height = f.top.z(cx, cy);
			}
			old.remove(pick);
			double pickBottom = pick.bottom.z(cx, cy);
			if (pick.is(THISINSIDE)) out.add(pick);
			else if ((pick.is(SWIMMABLE | TRANSLUCENT) || !pick.is(RENDERALL)) && pick.is(EXISTS)) {
				if (solid != null && solidBottom < height) {
					out.add(pick);
					if (solidBottom < pickBottom) pick.clip();
					else {
						F3DFloor dyn = pick.dynamic();
						pick.clip();
						dyn.flags |= DYNAMIC;
						dyn.top = solid.bottom;
						dyn.topSurface = solid.bottomSurface;
						dyn.topCopied = true;
						out.add(dyn);
						clipped = dyn;
						clippedBottom = pickBottom;
					}
				} else if (pickBottom > height) {
					F3DFloor dyn = pick.dynamic();
					pick.clip();
					dyn.flags |= DYNAMIC;
					dyn.bottom = pick.top;
					dyn.bottomSurface = pick.topSurface;
					dyn.bottomCopied = true;
					out.add(pick);
					out.add(dyn);
				} else {
					clipped = pick;
					clippedBottom = pickBottom;
					out.add(pick);
				}
			} else if (clipped != null && clippedBottom < height) {
				F3DFloor dyn = clipped.dynamic();
				clipped.clip();
				dyn.flags |= DYNAMIC;
				dyn.bottom = pick.top;
				dyn.bottomSurface = pick.topSurface;
				dyn.bottomCopied = true;
				out.add(dyn);
				out.add(pick);
				if (pickBottom <= clippedBottom) clipped = null;
				else {
					dyn = clipped.dynamic();
					dyn.flags |= DYNAMIC | EXISTS;
					dyn.top = pick.bottom;
					dyn.topSurface = pick.bottomSurface;
					dyn.topCopied = true;
					out.add(dyn);
					clipped = dyn;
				}
				solid = pick;
				solidBottom = pickBottom;
			} else {
				clipped = null;
				if (solid == null || solidBottom > pickBottom) {
					solid = pick;
					solidBottom = pickBottom;
				}
				out.add(pick);
			}
		}
		sec.ffloors = out;
	}

	/** Light zones of a sector from its ceiling down. */
	public static List<Light> lights(Sector sec) {
		List<Light> l = new ArrayList<>();
		l.add(new Light(sec.ceilingplane, sec, null));
		double cx = sec.centerspot.x(), cy = sec.centerspot.y(), max = sec.ceilingplane.z(cx, cy), min = sec.floorplane.z(cx, cy);
		Light reset = l.getFirst();
		for (F3DFloor f : sec.ffloors) {
			if (!f.is(EXISTS) || f.is(NOSHADE)) continue;
			double t = f.top.z(cx, cy), b = f.bottom.z(cx, cy);
			if (t < min) break;
			if (t < max) l.add(new Light(f.top, f.topLight, f));
			else if (b < max) l.set(0, new Light(l.getFirst().plane, f.topLight, f));
			if (!f.is(DOUBLESHADOW | RESET)) reset = l.getLast();
			else if (f.is(RESET)) reset = new Light(null, sec, null);
			if (f.is(DOUBLESHADOW) && b < max && b > min) l.add(new Light(f.bottom, reset.source, f));
		}
		return l;
	}
}

package pinkvalley.core;

/** The gap a two-sided line leaves for something that wants through. */
final class Opening {
	double top, bottom, range, lowfloor;
	Sector topsec, bottomsec;
	String ceilingpic, floorpic;
	Plane frontfloor, backfloor;
	F3DFloor topffloor, bottomffloor;

	/** "thing" may be null, then 3D floors don't count. "ref" decides between floors of equal height. */
	static Opening of(Actor thing, Line l, double x, double y, Vec2 ref) { return of(thing, l, x, y, ref, 0); }

	/** "flags" as for Move.findFloorCeiling. */
	static Opening of(Actor thing, Line l, double x, double y, Vec2 ref, int flags) {
		Opening o = new Opening();
		if (l.back == null) return o;
		Sector f = l.front.sector, b = l.back.sector;
		double fc = f.ceilingplane.z(x, y), bc = b.ceilingplane.z(x, y), ff = f.floorplane.z(x, y), bf = b.floorplane.z(x, y);
		o.topsec = fc < bc ? f : b;
		o.top = Math.min(fc, bc);
		boolean front;
		if (ref == null || Math.abs(ff - bf) > 1 / 256.0) front = ff > bf;
		else if (!f.floorplane.sloped()) front = true;
		else if (!b.floorplane.sloped()) front = false;
		else front = l.sideOf(ref.x(), ref.y()) == 0;
		o.bottomsec = front ? f : b;
		o.bottom = front ? ff : bf;
		o.lowfloor = front ? bf : ff;
		o.ceilingpic = o.topsec.surface[1].texture;
		o.floorpic = o.bottomsec.surface[0].texture;
		o.frontfloor = f.floorplane;
		o.backfloor = b.floorplane;
		if ((flags & Move.ONLY_3D) != 0) {
			o.top = o.lowfloor = 32767;
			o.bottom = -32768;
		}
		if (thing != null && (!f.ffloors.isEmpty() || !b.ffloors.isEmpty())) o.ffloors(thing, f, b, x, y, (flags & Move.RESTRICT_3D) != 0);
		o.range = o.top - o.bottom;
		return o;
	}

	private void ffloors(Actor thing, Sector f, Sector b, double x, double y, boolean restrict) {
		double bot = thing.pos.z(), tp = bot + thing.height;
		double[] low = {f.floorplane.z(x, y), b.floorplane.z(x, y)};
		for (int j = 0; j < 2; j++) {
			Sector s = j == 0 ? f : b;
			Plane high = s.floorplane;
			for (F3DFloor r : s.ffloors) {
				if (!r.solid()) continue;
				double fb = r.bottom.z(x, y), ft = r.top.z(x, y), mid = (fb + ft) / 2, d1 = Math.abs(bot - mid), d2 = Math.abs(tp - mid);
				if (fb < top && d1 > d2) {
					top = fb;
					ceilingpic = r.bottomSurface.texture;
					topsec = s;
					topffloor = r;
				}
				if (d1 <= d2 && (!restrict || bot >= ft)) {
					if (ft > bottom) {
						bottom = ft;
						floorpic = r.topSurface.texture;
						bottomsec = s;
						bottomffloor = r;
					}
					if (ft > high.z(x, y)) high = r.top;
				}
				if (ft > low[j] && ft <= bot + thing.maxStepHeight) low[j] = ft;
			}
			if (j == 0) frontfloor = high.facingUp(); else backfloor = high.facingUp();
		}
		lowfloor = Math.min(low[0], low[1]);
	}
}

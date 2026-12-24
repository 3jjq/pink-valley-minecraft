version "4.14"

// Puts a camera where the picture test of the port puts its own.
class PvCamera : Actor
{
	Default
	{
		+NOINTERACTION
		+NOGRAVITY
		CameraHeight 0;
		RenderStyle "None";
	}
}

class PvReference : EventHandler
{
	// The world stands still from the same tic on as in the picture test, so moving things are in the same place.
	override void WorldTick()
	{
		if (level.maptime == 1)
		{
			// For ThingsTest of the engine.
			let it = ThinkerIterator.Create("Actor");
			Actor a;
			while (a = Actor(it.Next())) if (!(a is "Inventory" && Inventory(a).owner)) Console.Printf("pvthing %s %.1f %.1f %.2f %.2f %.2f", a.GetClassName(), a.pos.x, a.pos.y, a.pos.z, a.floorz, a.ceilingz);
		}
		if (level.maptime != 70) return;
		level.setFrozen(true);
		// Freezing only stops actors.
		let all = ThinkerIterator.Create("Thinker");
		Thinker t;
		while (t = all.Next()) if (t.GetClassName() == 'Scroller') t.Destroy();
	}

	override void NetworkProcess(ConsoleEvent e)
	{
		Array<String> p;
		e.Name.Split(p, ":");
		if (p[0] == "eye")
		{
			// eye:x:y:z:angle:pitch:weapon:thing:x:y:z looks through the player's own eyes, with the weapon in hand and the thing in the world. The world goes on.
			let me = players[0].mo;
			level.setFrozen(false);
			me.bINVISIBLE = false;
			players[0].camera = me;
			me.SetOrigin((p[1].ToDouble(), p[2].ToDouble(), p[3].ToDouble()), false);
			me.Angle = p[4].ToDouble();
			me.Pitch = p[5].ToDouble();
			me.GiveInventoryType((class<Inventory>)(p[6]));
			players[0].PendingWeapon = Weapon(me.FindInventory((class<Inventory>)(p[6])));
			if (p[7] != "-") Actor.Spawn(p[7], (p[8].ToDouble(), p[9].ToDouble(), p[10].ToDouble()));
			return;
		}
		if (p[0] != "pvcam") return;
		let c = Actor.Spawn("PvCamera", (p[1].ToDouble(), p[2].ToDouble(), p[3].ToDouble()));
		c.Angle = p[4].ToDouble();
		c.Pitch = p[5].ToDouble();
		players[0].camera = c;
		// Not from inside his own head.
		players[0].mo.bINVISIBLE = players[0].mo.Distance2D(c) < 40;
	}
}

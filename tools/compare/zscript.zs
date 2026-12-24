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
	override void NetworkProcess(ConsoleEvent e)
	{
		Array<String> p;
		e.Name.Split(p, ":");
		if (p[0] != "pvcam") return;
		let c = Actor.Spawn("PvCamera", (p[1].ToDouble(), p[2].ToDouble(), p[3].ToDouble()));
		c.Angle = p[4].ToDouble();
		c.Pitch = p[5].ToDouble();
		players[0].camera = c;
		Console.Printf("pvtime %d", level.maptime);
	}
}

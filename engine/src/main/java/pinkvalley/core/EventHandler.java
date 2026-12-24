package pinkvalley.core;

/** Script class that is told about hits and deaths. The PK3 uses no other events. */
public class EventHandler extends ZObject {
	public void WorldThingDamaged(WorldEvent e) {}
	public void WorldThingDied(WorldEvent e) {}
}

package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;
import pinkvalley.loader.MapInfo;
import pinkvalley.script.Scripts;

/** The event handlers listed in ZMAPINFO. */
final class Events {
	private Events() {}

	private static List<EventHandler> handlers = List.of();

	static void start(MapInfo mi) {
		handlers = new ArrayList<>();
		for (String n : mi.handlers) handlers.add((EventHandler) Scripts.current.get(n).create());
	}

	static void damaged(Actor t, Actor inflictor, Actor source, int damage, String type, int flags, double angle) {
		WorldEvent e = new WorldEvent();
		e.thing = t;
		e.inflictor = inflictor;
		e.damageSource = source;
		e.damage = damage;
		e.damageType = type;
		e.damageFlags = flags;
		e.damageAngle = angle;
		for (EventHandler h : handlers) h.WorldThingDamaged(e);
	}

	static void died(Actor t, Actor inflictor) {
		WorldEvent e = new WorldEvent();
		e.thing = t;
		e.inflictor = inflictor;
		for (EventHandler h : handlers) h.WorldThingDied(e);
	}
}

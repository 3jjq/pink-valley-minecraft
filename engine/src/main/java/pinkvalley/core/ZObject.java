package pinkvalley.core;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import pinkvalley.script.ZClass;
import pinkvalley.script.ZList;

/** Base of everything that has a script class. */
public class ZObject implements Cloneable {
	public ZClass zclass;
	public boolean bDestroyed;

	private static final ConcurrentHashMap<Class<?>, List<Field>> OWNED = new ConcurrentHashMap<>();

	public static List<Field> fields(Class<?> c) {
		List<Field> l = new ArrayList<>();
		for (Field f : c.getFields()) if (!Modifier.isStatic(f.getModifiers())) l.add(f);
		return l;
	}

	/** Copy with its own arrays. */
	public ZObject copy() {
		try {
			ZObject o = (ZObject) super.clone();
			for (Field f : OWNED.computeIfAbsent(getClass(), c -> fields(c).stream().filter(x -> x.getType().isArray() || x.getType() == ZList.class).toList())) f.set(o, copyValue(f.get(this)));
			return o;
		} catch (ReflectiveOperationException | CloneNotSupportedException e) {
			throw new IllegalStateException(e);
		}
	}

	public static Object copyValue(Object v) {
		if (v instanceof ZList l) return l.clone();
		if (v == null || !v.getClass().isArray()) return v;
		int n = Array.getLength(v);
		Object r = Array.newInstance(v.getClass().getComponentType(), n);
		System.arraycopy(v, 0, r, 0, n);
		return r;
	}

	public void Destroy() {
		if (bDestroyed) return;
		OnDestroy();
		bDestroyed = true;
	}

	public void OnDestroy() {}

	// Global functions of the scripts.
	public static void ThrowAbortException(String f, Object[] args) { throw new IllegalStateException(pinkvalley.script.Rt.format(f, args)); }
	public static void MarkSound(String s) {}
	/** The skills of the PK3 leave everything else at its default. */
	public static int G_SkillPropertyInt(int p) { return p == 5 ? Globals.level.skill.spawnFilter : p == 11 && Globals.level.skill.noInfighting ? -1 : 0; }
	public static double G_SkillPropertyFloat(int p) {
		return switch (p) {
			case 0 -> Globals.level.skill.ammo;
			case 1 -> -1;
			case 2 -> Globals.level.skill.armor;
			case 4 -> Globals.level.skill.damage;
			case 6 -> Globals.level.skill.health;
			default -> 1;
		};
	}
}

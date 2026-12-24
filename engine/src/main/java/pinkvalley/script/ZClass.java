package pinkvalley.script;

import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import pinkvalley.core.ZObject;
import pinkvalley.script.Ast.ClassDef;

/** A script class or struct, linked to the Java class generated for it. */
public final class ZClass {
	record FieldInfo(String jname, T type, ClassDesc owner, Class<?> ownerJava, Class<?> jtype, boolean isStatic, Integer bit) {}

	static final class MethodInfo {
		ZClass owner;
		Ast.Method m;
		String jname;
		ClassDesc jowner;
		/** Set when the function is written in Java. */
		Method java;
		/** Java types of the declared parameters, without self, invoker and info. */
		Class<?>[] params;
		Class<?> ret;
		List<T> ptypes = new ArrayList<>(), returns = new ArrayList<>();
		/** Compiled as a Java static method: static, action and struct functions. */
		boolean jstatic, missing;

		boolean action() { return m.action; }
		boolean hasSelf() { return !m.isStatic; }

		MethodTypeDesc desc() {
			List<ClassDesc> p = new ArrayList<>();
			if (java != null) {
				for (Class<?> c : java.getParameterTypes()) p.add(T.desc(c));
				return MethodTypeDesc.of(T.desc(java.getReturnType()), p);
			}
			if (jstatic && hasSelf()) p.add(m.action ? T.desc(pinkvalley.core.Actor.class) : T.desc(owner.javaBase()));
			if (m.action) { p.add(T.desc(Object.class)); p.add(T.desc(StateInfo.class)); }
			for (Class<?> c : params) p.add(T.desc(c));
			return MethodTypeDesc.of(T.desc(ret), p);
		}
	}

	public final String name, displayName;
	final int id;
	public ZClass parent;
	final Scripts scripts;
	/** The class itself, then its "extend" parts. */
	final List<ClassDef> parts = new ArrayList<>();
	final boolean struct;
	/** The hand written Java class with the native part, if there is one for exactly this class. */
	Class<?> nativeClass;
	final Map<String, FieldInfo> fields = new HashMap<>();
	final Map<String, MethodInfo> methods = new HashMap<>();
	final Map<String, Ast.Expr> constants = new HashMap<>();
	final Map<String, Ast.LocalArray> arrays = new HashMap<>();
	public final List<State> states = new ArrayList<>();
	public final Map<String, State> labels = new LinkedHashMap<>();
	/** Actions of the states, by State.actionId. */
	final List<Ast.Block> actions = new ArrayList<>();
	/** Formula of the Damage property, or null. */
	Ast.Expr damageExpr;
	public ZClass replacedBy, replaces;
	public int edNum = -1;
	private Class<?> jclass;
	private ZObject defaults;
	boolean statesBuilt;
	/** Things that belong to the class and not to an object: drops, damage factors, start items, ... */
	public Map<String, Object> info = new HashMap<>();

	ZClass(Scripts scripts, ClassDef def) {
		this.scripts = scripts;
		id = scripts.all().size();
		name = def.name;
		displayName = def.displayName;
		struct = def.isStruct;
		edNum = def.edNum;
		parts.add(def);
	}

	public boolean isAbstract() { return parts.getFirst().isAbstract; }

	public boolean isA(ZClass c) {
		for (ZClass z = this; z != null; z = z.parent) if (z == c) return true;
		return false;
	}

	public boolean isA(String n) {
		for (ZClass z = this; z != null; z = z.parent) if (z.name.equals(n)) return true;
		return false;
	}

	Class<?> javaBase() {
		for (ZClass z = this; z != null; z = z.parent) if (z.nativeClass != null) return z.nativeClass;
		return struct ? Object.class : ZObject.class;
	}

	boolean decorate() { return parts.getFirst().decorate; }

	String internalName() {
		StringBuilder b = new StringBuilder("zs.");
		for (char c : name.toCharArray()) if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_') b.append(c); else b.append('$').append((int) c).append('$');
		return b.toString();
	}

	ClassDesc desc() { return ClassDesc.of(internalName()); }

	FieldInfo field(String n) {
		for (ZClass z = this; z != null; z = z.parent) {
			FieldInfo f = z.fields.get(n);
			if (f != null) return f;
		}
		return null;
	}

	MethodInfo method(String n) {
		for (ZClass z = this; z != null; z = z.parent) {
			MethodInfo f = z.methods.get(n);
			if (f != null) return f;
		}
		return null;
	}

	public Class<?> java() {
		if (jclass == null) try {
			jclass = Class.forName(internalName(), true, scripts.loader);
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
		return jclass;
	}

	MethodHandle stateAction(int id) throws ReflectiveOperationException {
		MethodType t = MethodType.methodType(Object.class, pinkvalley.core.Actor.class, Object.class, StateInfo.class);
		return MethodHandles.publicLookup().findStatic(java(), "state_" + id, t).asType(MethodType.methodType(Object.class, Object.class, Object.class, StateInfo.class));
	}

	/** Something stored for the class or the nearest parent that has it. */
	@SuppressWarnings("unchecked")
	public <V> V info(String key) {
		defaults();
		for (ZClass z = this; z != null; z = z.parent) if (z.info.containsKey(key)) return (V) z.info.get(key);
		return null;
	}

	/** The class whose Damage formula applies, or null. */
	private MethodHandle damageFn;
	public int damageOf(pinkvalley.core.Actor a) {
		try {
			if (damageFn == null) damageFn = MethodHandles.publicLookup().findStatic(((ZClass) info("damageclass")).java(), "damage_fn", MethodType.methodType(int.class, pinkvalley.core.Actor.class));
			return (int) damageFn.invokeExact(a);
		} catch (Throwable e) {
			throw new IllegalStateException("Damage of " + displayName, e);
		}
	}

	/** A new object with its fields at zero, for classes that have no Default block. */
	public Object create() {
		try {
			Object o = java().getConstructor().newInstance();
			if (o instanceof ZObject z) z.zclass = this;
			return o;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not create " + displayName, e);
		}
	}

	/** The object that holds the values of the Default block. Spawning copies it. */
	public ZObject defaults() {
		if (defaults == null) {
			defaults = Defaults.build(this);
			if (defaults instanceof pinkvalley.core.Actor a) {
				a.spawnState = findState("spawn", false);
				a.seeState = findState("see", false);
				a.meleeState = findState("melee", false);
				a.missileState = findState("missile", false);
			}
		}
		return defaults;
	}

	/** State for a label such as "Death.Fire". With exact unset it falls back to "Death". */
	public State findState(String label, boolean exact) {
		scripts.buildStates(this);
		String l = label.toLowerCase(java.util.Locale.ROOT);
		while (true) {
			for (ZClass z = this; z != null; z = z.parent) {
				scripts.buildStates(z);
				if (z.labels.containsKey(l)) return z.labels.get(l);
			}
			int dot = l.lastIndexOf('.');
			if (exact || dot < 0) return null;
			l = l.substring(0, dot);
		}
	}

	/** Whether this class or a parent has a label that begins like this. */
	public boolean hasLabel(String start) {
		for (ZClass z = this; z != null; z = z.parent) {
			scripts.buildStates(z);
			for (String l : z.labels.keySet()) if (l.startsWith(start)) return true;
		}
		return false;
	}

	/** The state some places after another one, if this class wrote it. */
	public State ownState(State s, int skip) { return s == null || s.owner != this ? null : s.plus(skip); }

	/** The class to spawn for this one. */
	public ZClass replacement() {
		ZClass z = this;
		for (int i = 0; i < 10 && z.replacedBy != null; i++) z = z.replacedBy;
		return z;
	}

	@Override public String toString() { return displayName; }
}

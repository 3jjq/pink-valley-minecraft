package pinkvalley.script;

import java.io.IOException;
import java.io.InputStream;
import java.lang.constant.ClassDesc;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import pinkvalley.core.*;
import pinkvalley.loader.GameData;
import pinkvalley.loader.LoadException;
import pinkvalley.loader.Lump;
import pinkvalley.script.Ast.*;
import pinkvalley.script.ZClass.FieldInfo;
import pinkvalley.script.ZClass.MethodInfo;

/** All script classes of the engine and the mod. */
public final class Scripts {
	/** Generated code looks classes up here, so only one set can be active. */
	public static Scripts current;

	/** Script classes and structs with a hand written Java part. */
	private static final Map<String, Class<?>> NATIVE = new HashMap<>();
	static {
		NATIVE.putAll(Natives.CLASSES);
		NATIVE.put("object", ZObject.class);
		NATIVE.put("state", State.class);
		NATIVE.put("fstateparaminfo", StateInfo.class);
	}

	private final Map<String, ZClass> classes = new LinkedHashMap<>();
	final Map<String, Expr> constants = new HashMap<>();
	final ClassLoader loader = new ClassLoader(Scripts.class.getClassLoader()) {
		@Override protected Class<?> findClass(String n) throws ClassNotFoundException {
			ZClass c = byInternal.get(n);
			if (c == null) throw new ClassNotFoundException(n);
			byte[] b = new Compiler(Scripts.this, c).compile();
			return defineClass(n, b, 0, b.length);
		}
	};
	ZClass byInternal(String n) { return byInternal.get(n); }
	/** Values of global constants that have been worked out: type and value. */
	final Map<String, Object> folded = new java.util.concurrent.ConcurrentHashMap<>();
	/** Class names in the scripts that do not exist, with the places that use them. */
	public final Map<String, Set<String>> unknownClasses = java.util.Collections.synchronizedMap(new TreeMap<>());
	private List<ZClass> list;
	ZClass byId(int id) { return list.get(id); }
	private final Map<String, ZClass> byInternal = new HashMap<>();
	/** Problems found while compiling. The function concerned throws when it is called. */
	public final List<String> errors = java.util.Collections.synchronizedList(new ArrayList<>());
	/** Functions that are declared native but not written in Java yet, with their callers. */
	public final Map<String, Set<String>> missing = java.util.Collections.synchronizedMap(new TreeMap<>());

	final Map<String, String> missingFields = new HashMap<>();

	public static Scripts load(GameData data) {
		Scripts s = new Scripts();
		// The part of the status bar the actor scripts talk to.
		s.add(Parser.zscript("gzdoom/statusbar", "class BaseStatusBar : Object native { native void FlashItem(class<Inventory> type); native void ReceivedWeapon(Weapon weap); }"), false);
		for (String f : resource("index.txt").strip().split("\\s+")) s.add(Parser.zscript("gzdoom/" + f, resource("zscript/" + f)), false);
		if (data != null) {
			for (Lump l : data.all("ZSCRIPT")) s.add(Parser.zscript(l.path(), l.text()), true);
			for (Lump l : data.all("DECORATE")) s.add(Parser.decorate(l.path(), l.text()), true);
		}
		s.link();
		return current = s;
	}

	public static String resource(String n) {
		try (InputStream in = Scripts.class.getResourceAsStream("/gzdoom/" + n)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new LoadException("Could not read the built-in file " + n, e);
		}
	}

	public final Set<String> unknownFlags = new TreeSet<>();
	public final Map<Integer, ZClass> spawnIds = new HashMap<>();
	/** Who calls what, for finding out which functions matter. */
	public final Map<String, Set<String>> calls = java.util.Collections.synchronizedMap(new HashMap<>());

	private void add(Unit u, boolean mod) {
		for (LocalConst c : u.constants()) constants.put(c.name(), c.value());
		for (ClassDef d : u.classes()) {
			if (d.extend) {
				extensions.add(d);
				continue;
			}
			if (classes.containsKey(d.name)) {
				// GZDoom keeps the first one and gives the second a name nobody uses.
				duplicates.add(d.displayName);
				d.name = d.name + "@" + d.file;
			}
			classes.put(d.name, new ZClass(this, d));
		}
	}

	/** Flags by the name scripts use, such as "shootable" or "inventory.pickupflash". */
	public void flag(Actor a, String name, boolean on) { Defaults.setFlag(a, name, on); }

	public boolean flag(Actor a, String name) {
		FieldInfo f = a.zclass.field("b" + name.substring(name.lastIndexOf('.') + 1));
		if (f == null || f.type().k() != T.K.BOOL) return false;
		try {
			Field j = (f.ownerJava() != null ? f.ownerJava() : a.getClass()).getField(f.jname());
			return f.bit() == null ? j.getBoolean(a) : (j.getInt(a) >> f.bit() & 1) != 0;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	public final List<String> duplicates = new ArrayList<>();

	public ZClass find(String n) { return n == null ? null : classes.get(n.toLowerCase(Locale.ROOT)); }

	public ZClass get(String n) {
		ZClass c = find(n);
		if (c == null) throw new LoadException("The script class '" + n + "' does not exist");
		return c;
	}

	public Collection<ZClass> all() { return classes.values(); }

	private final List<ClassDef> extensions = new ArrayList<>();

	private void link() {
		for (ClassDef d : extensions) {
			ZClass c = classes.get(d.name);
			if (c == null) throw Parser.error(d.lexer, d.pos, "unknown class " + d.displayName);
			c.parts.add(d);
		}
		list = new ArrayList<>(classes.values());
		for (ZClass c : classes.values()) {
			ClassDef d = c.parts.getFirst();
			byInternal.put(c.internalName(), c);
			c.nativeClass = NATIVE.get(c.name);
			if (!c.struct && !c.name.equals("object")) {
				c.parent = find(d.parent == null ? "object" : d.parent);
				if (c.parent == null) throw Parser.error(d.lexer, d.pos, "unknown parent class " + d.parent);
			}
			if (d.replaces != null) {
				ZClass r = find(d.replaces);
				if (r != null) { r.replacedBy = c; c.replaces = r; }
			}
			for (ClassDef p : c.parts) {
				for (LocalConst k : p.constants) c.constants.put(k.name(), k.value());
				for (LocalArray a : p.arrays) c.arrays.put(a.name(), a);
			}
		}
		for (ZClass c : classes.values()) members(c);
	}

	private final Set<ZClass> done = new java.util.HashSet<>();

	private void members(ZClass c) {
		if (!done.add(c)) return;
		if (c.parent != null) members(c.parent);
		Class<?> base = c.javaBase();
		for (ClassDef d : c.parts) {
			for (Ast.Field f : d.fields) {
				T t = type(f.type(), c, d.lexer, f.pos());
				Field j = javaField(base, f.name());
				if (j != null) c.fields.put(f.name(), new FieldInfo(j.getName(), t, T.desc(j.getDeclaringClass()), j.getDeclaringClass(), j.getType(), Modifier.isStatic(j.getModifiers()), null));
				else {
					if (f.isNative()) {
						missing.computeIfAbsent("field " + c.displayName + "." + f.name(), k -> new TreeSet<>());
						missingFields.put(c.internalName() + "." + f.name(), "field " + c.displayName + "." + f.name());
					}
					c.fields.put(f.name(), new FieldInfo("f_" + f.name(), t, c.desc(), null, t.java(), f.isStatic() || c.struct && c.nativeClass != null || c.name.equals("_"), null));
				}
			}
			for (Prop p : d.flagDefs) {
				// Flags tied to "none" are obsolete and do nothing.
				if (((Id) p.values().getFirst()).name().equals("none")) continue;
				FieldInfo f = c.field(((Id) p.values().getFirst()).name());
				int bit = ((Number) new Compiler(this, c).constant(p.values().get(1), p.lexer(), p.pos())).intValue();
				c.fields.put("b" + p.name(), new FieldInfo(f.jname(), T.BOOL, f.owner(), f.ownerJava(), f.jtype(), false, bit));
			}
			for (Ast.Method m : d.methods) method(c, d, m, base);
		}
		// Flags of actors are plain Java fields.
		if (c.nativeClass == Actor.class) for (Field j : Actor.class.getFields()) if (j.getName().startsWith("b") && j.getType() == boolean.class && !c.fields.containsKey(j.getName().toLowerCase(Locale.ROOT)))
			c.fields.put(j.getName().toLowerCase(Locale.ROOT), new FieldInfo(j.getName(), T.BOOL, T.desc(j.getDeclaringClass()), j.getDeclaringClass(), boolean.class, false, null));
	}

	private void method(ZClass c, ClassDef d, Ast.Method m, Class<?> base) {
		MethodInfo i = new MethodInfo();
		i.owner = c;
		i.m = m;
		for (Type t : m.returns) i.returns.add(type(t, c, d.lexer, m.pos));
		for (Param p : m.params) i.ptypes.add(type(p.type(), c, d.lexer, m.pos));
		MethodInfo up = c.parent == null ? null : c.parent.method(m.name);
		if (up != null && m.override && !up.jstatic) {
			// An override keeps the shape of the first declaration.
			i.jname = up.jname;
			i.params = up.params;
			i.ret = up.ret;
			i.jowner = c.desc();
			c.methods.put(m.name, i);
			return;
		}
		i.jstatic = m.isStatic || m.action || c.struct;
		int extra = m.varargs ? 1 : 0;
		i.params = new Class<?>[m.params.size() + extra];
		for (int k = 0; k < m.params.size(); k++) i.params[k] = byRef(m.params.get(k), i.ptypes.get(k)) ? Ref.class : i.ptypes.get(k).java();
		if (extra == 1) i.params[m.params.size()] = Object[].class;
		i.ret = i.returns.size() > 1 ? Object[].class : i.returns.isEmpty() ? void.class : i.returns.getFirst().java();
		i.jname = "z_" + m.name;
		i.jowner = c.desc();
		Method j = null;
		if (m.isNative || !m.isStatic && !m.action && !c.struct) j = javaMethod(base, m, i.params.length);
		if (j != null) {
			Class<?>[] p = j.getParameterTypes();
			int skip = p.length - i.params.length;
			i.params = java.util.Arrays.copyOfRange(p, skip, p.length);
			i.ret = j.getReturnType();
			i.jname = j.getName();
			i.jstatic = Modifier.isStatic(j.getModifiers());
			if (m.isNative) { i.java = j; i.jowner = T.desc(j.getDeclaringClass()); }
		} else if (m.isNative) {
			i.missing = true;
			missing.computeIfAbsent(c.displayName + "." + m.name, k -> new TreeSet<>());
		}
		c.methods.put(m.name, i);
	}

	/** Structs and arrays are references already. */
	static boolean byRef(Param p, T t) {
		return p.out() && t.k() != T.K.STRUCT && t.k() != T.K.LIST && t.k() != T.K.ARRAY && t.k() != T.K.MAP;
	}

	private static final Map<Class<?>, Map<String, List<Method>>> METHODS = new java.util.concurrent.ConcurrentHashMap<>();

	private static Method javaMethod(Class<?> base, Ast.Method m, int params) {
		List<Method> l = METHODS.computeIfAbsent(base, b -> {
			Map<String, List<Method>> r = new HashMap<>();
			for (Method x : b.getMethods()) if (x.getDeclaringClass() != Object.class && !x.isBridge()) r.computeIfAbsent(x.getName().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(x);
			return r;
		}).get(m.name);
		if (l == null) return null;
		int want = params + (m.action ? 3 : 0);
		for (Method x : l) if (x.getParameterCount() == want && Modifier.isStatic(x.getModifiers()) == (m.isStatic || m.action)) return x;
		return null;
	}

	private static Field javaField(Class<?> base, String n) {
		return FIELDS.computeIfAbsent(base, b -> {
			Map<String, Field> r = new HashMap<>();
			for (Field f : b.getFields()) r.putIfAbsent(f.getName().toLowerCase(Locale.ROOT), f);
			return r;
		}).get(n);
	}

	private static final Map<Class<?>, Map<String, Field>> FIELDS = new java.util.concurrent.ConcurrentHashMap<>();

	T type(Type t, ZClass in, Lexer lx, int pos) {
		T r = switch (t.name()) {
			case "void" -> T.VOID;
			case "bool" -> T.BOOL;
			case "int", "int8", "uint8", "int16", "uint16", "byte", "short" -> T.INT;
			case "uint" -> T.UINT;
			case "double", "float", "float32", "float64" -> T.DOUBLE;
			case "string" -> T.STRING;
			case "name" -> T.NAME;
			case "sound" -> T.SOUND;
			case "color" -> T.COLOR;
			case "textureid" -> T.TEXTURE;
			case "spriteid" -> T.of(T.K.SPRITE);
			case "translationid" -> T.of(T.K.TRANSLATION);
			case "vector2" -> T.VEC2;
			case "vector3" -> T.VEC3;
			case "state" -> T.STATE;
			case "statelabel" -> T.LABEL;
			case "class" -> new T(T.K.CLASS, t.inner() == null ? find("object") : find(t.inner().name()), null, 0);
			case "array" -> new T(T.K.LIST, null, type(t.inner(), in, lx, pos), 0);
			case "map" -> T.of(T.K.MAP);
			case "voidptr", "function", "vmfunction", "quat", "fquat", "vector4", "mapiterator", "let" -> T.OTHER;
			default -> {
				ZClass c = find(t.name());
				if (c != null) yield new T(c.struct ? T.K.STRUCT : T.K.OBJ, c, null, 0);
				if (Parser.enums.contains(t.name())) yield T.INT;
				// Menus, fonts and the like are not bundled.
				if (lx.file.startsWith("gzdoom/")) yield T.OTHER;
				throw Parser.error(lx, pos, "unknown type " + t);
			}
		};
		for (int i = t.sizes().size() - 1; i >= 0; i--) {
			Expr e = t.sizes().get(i);
			r = new T(T.K.ARRAY, null, r, e == null ? 0 : ((Number) new Compiler(this, in).constant(e, lx, pos)).intValue());
		}
		return r;
	}

	// ---- states ----

	void buildStates(ZClass c) {
		if (c.statesBuilt) return;
		c.statesBuilt = true;
		if (c.struct || !c.isA("actor")) return;
		record Jump(State from, Flow to, Lexer lx) {}
		List<Jump> jumps = new ArrayList<>();
		for (ClassDef d : c.parts) {
			List<String> pending = new ArrayList<>();
			/* A label directly before a flow command points to where the command leads. */
			Map<String, Jump> aliases = new LinkedHashMap<>();
			State last = null, loop = null;
			for (StateItem it : d.states) switch (it) {
				case Label l -> { pending.add(l.name()); last = null; }
				case Frames f -> {
					for (int i = 0; i < f.frames().length(); i++) {
						State s = new State();
						s.owner = c;
						s.index = c.states.size();
						s.sprite = Sprites.id(f.sprite());
						s.frame = f.frames().charAt(i) == '#' ? -1 : f.frames().charAt(i) - 'A';
						s.tics = f.tics();
						s.ticsMax = f.ticsMax();
						s.offX = f.offX();
						s.offY = f.offY();
						s.bright = f.bright();
						s.fast = f.fast();
						s.slow = f.slow();
						s.noDelay = f.noDelay();
						s.canRaise = f.canRaise();
						s.lights = f.lights();
						if (f.action() != null) {
							if (i == 0) c.actions.add(f.action());
							s.actionId = c.actions.size() - 1;
						}
						c.states.add(s);
						if (last != null) last.nextState = s;
						last = s;
						if (!pending.isEmpty()) {
							for (String p : pending) c.labels.put(p, s);
							pending.clear();
							loop = s;
						}
					}
				}
				case Flow f -> {
					if (!pending.isEmpty()) {
						for (String p : pending) {
							if (f.kind().equals("goto")) aliases.put(p, new Jump(null, f, d.lexer));
							else c.labels.put(p, null);
						}
						pending.clear();
						last = null;
					} else if (last != null) {
						switch (f.kind()) {
							case "loop" -> last.nextState = loop;
							case "wait" -> last.nextState = last;
							case "goto" -> jumps.add(new Jump(last, f, d.lexer));
							default -> last.nextState = null;
						}
						last = null;
					}
				}
			}
			for (var e : aliases.entrySet()) c.labels.put(e.getKey(), target(c, e.getValue().to, d.lexer));
		}
		for (Jump j : jumps) j.from.nextState = target(c, j.to, j.lx);
	}

	private State target(ZClass c, Flow f, Lexer lx) {
		String l = f.target();
		ZClass from = c;
		int sep = l.indexOf("::");
		if (sep >= 0) {
			String s = l.substring(0, sep);
			from = s.equals("super") ? c.parent : get(s);
			l = l.substring(sep + 2);
		}
		State s = from.findState(l, true);
		if (s == null) {
			if (from.labels.containsKey(l)) return null;
			errors.add(lx.file + " line " + lx.line(f.pos()) + ": " + c.displayName + " jumps to the unknown state " + f.target());
			return null;
		}
		return f.offset() == 0 ? s : s.plus(f.offset());
	}
}

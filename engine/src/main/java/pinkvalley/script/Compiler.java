package pinkvalley.script;

import static java.lang.constant.ConstantDescs.CD_Object;
import static java.lang.constant.ConstantDescs.CD_double;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_void;

import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.Label;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicConstantDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import pinkvalley.core.Actor;
import pinkvalley.core.Vec2;
import pinkvalley.core.Vec3;
import pinkvalley.core.ZObject;
import pinkvalley.loader.LoadException;
import pinkvalley.script.Ast.*;
import pinkvalley.script.T.K;
import pinkvalley.script.ZClass.FieldInfo;
import pinkvalley.script.ZClass.MethodInfo;

/** Turns one script class into a Java class. Script names never clash with Java ones: functions get the prefix z_, fields f_. */
final class Compiler {
	private static final ClassDesc RT = T.desc(Rt.class), RNG = T.desc(Rng.class), LIST = T.desc(ZList.class), CLS = T.desc(ZClass.class), STR = ConstantDescs.CD_String, REF = T.desc(Ref.class),
		V2 = T.desc(Vec2.class), V3 = T.desc(Vec3.class), ACTOR = T.desc(Actor.class), INFO = T.desc(StateInfo.class), STATE = T.desc(State.class);
	private static final DirectMethodHandleDesc CLASS_CONST = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, RT, "classConstant",
		MethodTypeDesc.of(CLS, ConstantDescs.CD_MethodHandles_Lookup, STR, ConstantDescs.CD_Class));

	/** A checked expression: its type, its value if it is constant, and the code that puts it on the stack. */
	private record Node(T t, Object c, Runnable emit, Place place) {
		Node(T t, Runnable emit) { this(t, null, emit, null); }
	}

	/** Something that can be assigned to. "prepare" leaves "slots" references or ints on the stack that load and store use up. */
	private abstract static class Place {
		int slots;
		abstract void prepare();
		abstract void load();
		abstract void store();
	}

	private record Var(int slot, T t, Class<?> java, boolean ref, Object constant) {}

	private final Scripts scripts;
	private final ZClass cls;
	private CodeBuilder cb;
	private Lexer lx;

	// The function being compiled.
	private MethodInfo fn;
	private boolean stateFn, isStatic, action, decorate;
	private T self;
	private final Deque<Map<String, Var>> scopes = new ArrayDeque<>();
	private final Deque<Label> breaks = new ArrayDeque<>(), continues = new ArrayDeque<>();
	private String where = "";

	Compiler(Scripts scripts, ZClass cls) {
		this.scripts = scripts;
		this.cls = cls;
		lx = cls.parts.getFirst().lexer;
	}

	private LoadException error(int pos, String m) { return Parser.error(lx, pos, m); }

	// ---- the class ----

	byte[] compile() {
		scripts.buildStates(cls);
		ClassDesc me = cls.desc();
		ClassDesc up = cls.struct ? T.desc(pinkvalley.core.ZStruct.class) : cls.nativeClass != null ? T.desc(cls.nativeClass) : cls.parent.desc();
		Set<String> bad = new HashSet<>();
		ClassFile cf = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(this::hierarchy));
		while (true) {
			String[] now = {null};
			try {
				return cf.build(me, clb -> {
					clb.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_SUPER).withSuperclass(up);
					fields(clb, me);
					constructor(clb, me, up);
					for (MethodInfo m : cls.methods.values()) {
						if (m.java != null) continue;
						now[0] = m.m.name;
						function(clb, m, bad.contains(m.m.name));
					}
					if (cls.damageExpr != null) {
						now[0] = "damage function";
						damageFunction(clb, bad.contains(now[0]));
					}
					for (int i = 0; i < cls.actions.size(); i++) {
						now[0] = "state action " + i;
						stateFunction(clb, i, bad.contains(now[0]));
					}
				});
			} catch (RuntimeException e) {
				java.util.regex.Matcher at = java.util.regex.Pattern.compile("method z_(\\w+)\\(|method state_(\\d+)\\(").matcher(String.valueOf(e.getMessage()));
				if (at.find()) now[0] = at.group(1) != null ? at.group(1) : "state action " + at.group(2);
				if (now[0] == null || !bad.add(now[0])) throw new IllegalStateException("Could not compile " + cls.displayName + " (" + now[0] + ")", e);
				scripts.errors.add(cls.displayName + (now[0].contains(" ") ? " " : ".") + now[0] + ": " + (e instanceof LoadException ? e.getMessage() : e.toString() + " at " + e.getStackTrace()[0]));
				if (Boolean.getBoolean("pinkvalley.traces") && !(e instanceof LoadException)) e.printStackTrace();
			}
		}
	}

	private ClassHierarchyResolver.ClassHierarchyInfo hierarchy(ClassDesc d) {
		String n = d.descriptorString().substring(1, d.descriptorString().length() - 1).replace('/', '.');
		if (n.startsWith("zs.")) {
			ZClass c = scripts.byInternal(n);
			return ClassHierarchyResolver.ClassHierarchyInfo.ofClass(c.struct ? T.desc(pinkvalley.core.ZStruct.class) : c.nativeClass != null ? T.desc(c.nativeClass) : c.parent.desc());
		}
		return ClassHierarchyResolver.ofClassLoading(getClass().getClassLoader()).getClassInfo(d);
	}

	private void fields(ClassBuilder clb, ClassDesc me) {
		for (FieldInfo f : cls.fields.values())
			if (f.owner().equals(me) && f.bit() == null) clb.withField(f.jname(), T.desc(f.jtype()), ClassFile.ACC_PUBLIC | (f.isStatic() ? ClassFile.ACC_STATIC : 0));
		for (String a : cls.arrays.keySet()) clb.withField("a_" + a, T.desc(arrayType(cls.arrays.get(a)).java()), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
		if (!cls.arrays.isEmpty()) clb.withMethodBody("<clinit>", MethodTypeDesc.of(CD_void), ClassFile.ACC_STATIC, b -> {
			cb = b;
			for (LocalArray a : cls.arrays.values()) {
				T t = arrayType(a);
				arrayLiteral(t, a.values());
				cb.putstatic(me, "a_" + a.name(), T.desc(t.java()));
			}
			cb.return_();
		});
	}

	private T arrayType(LocalArray a) { return new T(K.ARRAY, null, scripts.type(a.type(), cls, lx, 0), a.values().size()); }

	private void arrayLiteral(T t, List<Expr> values) {
		cb.loadConstant(values.size());
		newArray(t.elem());
		for (int i = 0; i < values.size(); i++) {
			cb.dup().loadConstant(i);
			coerce(expr(values.get(i)), t.elem(), 0).emit.run();
			cb.arrayStore(arrayKind(t.elem()));
		}
	}

	private static TypeKind arrayKind(T e) { return e.k() == K.BOOL ? TypeKind.BOOLEAN : e.kind(); }

	private void newArray(T e) {
		if (e.ref()) cb.anewarray(T.desc(e.java()));
		else cb.newarray(arrayKind(e));
	}

	private void constructor(ClassBuilder clb, ClassDesc me, ClassDesc up) {
		clb.withMethodBody("<init>", MethodTypeDesc.of(CD_void), ClassFile.ACC_PUBLIC, b -> {
			cb = b;
			cb.aload(0).invokespecial(up, "<init>", MethodTypeDesc.of(CD_void));
			for (FieldInfo f : cls.fields.values()) if (f.owner().equals(me) && f.bit() == null && !f.isStatic() && hasDefault(f.type())) {
				cb.aload(0);
				zero(f.type());
				cb.putfield(me, f.jname(), T.desc(f.jtype()));
			}
			cb.return_();
		});
	}

	private static boolean hasDefault(T t) {
		return switch (t.k()) {
			case STRING, NAME, SOUND, VEC2, VEC3, ARRAY, LIST -> true;
			case STRUCT -> t.c().nativeClass == null && !t.c().parts.getFirst().isNative;
			default -> false;
		};
	}

	/** Puts the start value of a type on the stack. */
	private void zero(T t) {
		switch (t.k()) {
			case STRING, SOUND -> cb.ldc("");
			case NAME -> cb.ldc("none");
			case VEC2 -> cb.getstatic(V2, "ZERO", V2);
			case VEC3 -> cb.getstatic(V3, "ZERO", V3);
			case DOUBLE -> cb.dconst_0();
			case ARRAY -> {
				cb.loadConstant(t.size());
				newArray(t.elem());
				if (hasDefault(t.elem())) for (int i = 0; i < t.size(); i++) {
					cb.dup().loadConstant(i);
					zero(t.elem());
					cb.arrayStore(arrayKind(t.elem()));
				}
			}
			case LIST -> {
				cb.new_(LIST).dup();
				if (t.elem().ref() && !t.elem().text()) cb.aconst_null();
				else { zero(t.elem()); box(t.elem()); }
				cb.invokespecial(LIST, "<init>", MethodTypeDesc.of(CD_void, CD_Object));
			}
			case STRUCT -> {
				ClassDesc d = t.c().nativeClass != null ? T.desc(t.c().nativeClass) : t.c().desc();
				// Sectors, lines and the like exist only once; such a variable is a reference.
				if (t.c().nativeClass != null && java.util.Arrays.stream(t.c().nativeClass.getConstructors()).noneMatch(x -> x.getParameterCount() == 0)) cb.aconst_null();
				else cb.new_(d).dup().invokespecial(d, "<init>", MethodTypeDesc.of(CD_void));
			}
			default -> { if (t.ints()) cb.iconst_0(); else cb.aconst_null(); }
		}
	}

	// ---- functions ----

	private void function(ClassBuilder clb, MethodInfo m, boolean broken) {
		int flags = ClassFile.ACC_PUBLIC | (m.jstatic ? ClassFile.ACC_STATIC : 0);
		clb.withMethodBody(m.jname, m.desc(), flags, b -> {
			cb = b;
			for (ClassDef d : cls.parts) if (d.methods.contains(m.m)) lx = d.lexer;
			where = cls.displayName + "." + m.m.name;
			if (broken || m.missing || m.m.body == null) {
				cb.ldc(broken ? "broken function " + where : where).invokestatic(RT, "missing", MethodTypeDesc.of(T.desc(RuntimeException.class), STR)).athrow();
				return;
			}
			fn = m;
			stateFn = false;
			isStatic = m.m.isStatic;
			action = m.m.action;
			decorate = cls.decorate();
			self = selfType(m);
			begin();
			int p = (m.jstatic && m.hasSelf() ? 1 : 0) + (action ? 2 : 0);
			for (int i = 0; i < m.m.params.size(); i++) {
				Param q = m.m.params.get(i);
				scopes.peek().put(q.name(), new Var(cb.parameterSlot(p + i), m.ptypes.get(i), m.params[i], m.params[i] == Ref.class, null));
			}
			block(m.m.body);
			end(m);
		});
	}

	private T selfType(MethodInfo m) {
		if (m.m.isStatic) return null;
		if (m.m.action && cls.isA("stateprovider")) return new T(K.OBJ, scripts.get("actor"), null, 0);
		return new T(cls.struct ? K.STRUCT : K.OBJ, cls, null, 0);
	}

	private void begin() {
		scopes.clear();
		breaks.clear();
		continues.clear();
		scopes.push(new HashMap<>());
	}

	private void end(MethodInfo m) {
		if (m.ret == void.class) cb.return_();
		else {
			if (m.returns.size() > 1) cb.aconst_null();
			else if (m.ret == double.class) cb.dconst_0();
			else if (m.ret.isPrimitive()) cb.iconst_0();
			else cb.aconst_null();
			cb.return_(m.ret == double.class ? TypeKind.DOUBLE : m.ret.isPrimitive() ? TypeKind.INT : TypeKind.REFERENCE);
		}
	}

	private void stateFunction(ClassBuilder clb, int id, boolean broken) {
		clb.withMethodBody("state_" + id, MethodTypeDesc.of(CD_Object, ACTOR, CD_Object, INFO), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, b -> {
			cb = b;
			where = cls.displayName + " state action " + id;
			if (broken) {
				cb.ldc("broken " + where).invokestatic(RT, "missing", MethodTypeDesc.of(T.desc(RuntimeException.class), STR)).athrow();
				return;
			}
			fn = null;
			stateFn = action = true;
			isStatic = false;
			decorate = cls.decorate();
			self = new T(K.OBJ, cls.isA("stateprovider") ? scripts.get("actor") : cls, null, 0);
			begin();
			block(cls.actions.get(id));
			cb.aconst_null().areturn();
		});
	}

	/** Damage written as a formula in brackets. */
	private void damageFunction(ClassBuilder clb, boolean broken) {
		clb.withMethodBody("damage_fn", MethodTypeDesc.of(CD_int, ACTOR), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, b -> {
			cb = b;
			where = cls.displayName + " damage";
			fn = null;
			stateFn = action = isStatic = false;
			decorate = cls.decorate();
			self = new T(K.OBJ, cls, null, 0);
			begin();
			if (broken) cb.iconst_0(); else coerce(expr(cls.damageExpr), T.INT, 0).emit.run();
			cb.ireturn();
		});
	}

	// ---- statements ----

	private void block(Block b) {
		scopes.push(new HashMap<>());
		for (Stmt s : b.body()) statement(s);
		scopes.pop();
	}

	private Var local(String n, T t) {
		Var v = new Var(cb.allocateLocal(t.kind()), t, t.java(), false, null);
		scopes.peek().put(n, v);
		return v;
	}

	private void condition(Expr e) { bool(expr(e)).emit.run(); }

	private void statement(Stmt s) {
		switch (s) {
			case Block b -> block(b);
			case ExprStmt e -> {
				if (e.e() instanceof Assign a) assign(a, false).run();
				else if (e.e() instanceof PostInc p) assign(new Assign(p.op().equals("++") ? "+=" : "-=", p.of(), new IntLit(1), p.pos()), false).run();
				else if (e.e() instanceof Unary u && (u.op().equals("++") || u.op().equals("--"))) assign(new Assign(u.op().equals("++") ? "+=" : "-=", u.of(), new IntLit(1), u.pos()), false).run();
				else {
					Node n = expr(e.e());
					n.emit.run();
					drop(n.t);
				}
			}
			case Local l -> declare(l);
			case LocalConst c -> {
				Node n = expr(c.value());
				if (n.c == null) throw error(0, "'" + c.name() + "' is not constant");
				scopes.peek().put(c.name(), new Var(-1, n.t, null, false, n.c));
			}
			case LocalArray a -> {
				T t = arrayType(a);
				arrayLiteral(t, a.values());
				cb.astore(local(a.name(), t).slot);
			}
			case If i -> {
				Label no = cb.newLabel(), done = cb.newLabel();
				condition(i.c());
				cb.ifeq(no);
				scoped(i.a());
				if (i.b() != null) cb.goto_(done);
				cb.labelBinding(no);
				if (i.b() != null) scoped(i.b());
				cb.labelBinding(done);
			}
			case While w -> loop(null, w.c(), w.until(), List.of(), w.body(), false);
			case DoWhile w -> loop(null, w.c(), w.until(), List.of(), w.body(), true);
			case For f -> loop(f.init(), f.c(), false, f.step(), f.body(), false);
			case ForEach f -> throw error(f.pos(), "foreach is not supported");
			case Switch w -> choose(w);
			case Case c -> throw error(0, "case outside of switch");
			case Break b -> {
				if (breaks.isEmpty()) throw error(0, "break outside of a loop");
				cb.goto_(breaks.peek());
			}
			case Continue c -> cb.goto_(continues.peek());
			case Return r -> giveBack(r);
			case MultiAssign m -> multi(m);
		}
	}

	private void scoped(Stmt s) {
		scopes.push(new HashMap<>());
		statement(s);
		scopes.pop();
	}

	private void declare(Local l) {
		if (l.type().name().equals("let")) {
			Node n = expr(l.init());
			T t = n.t.k() == K.NULL ? T.OTHER : n.t;
			n.emit.run();
			adaptTop(n.t.java(), t.java());
			cb.storeLocal(t.kind(), local(l.name(), t).slot);
			return;
		}
		T t = scripts.type(l.type(), cls, lx, l.pos());
		if (l.list() != null) {
			T full = new T(K.ARRAY, null, t.elem(), l.list().size());
			arrayLiteral(full, l.list());
		} else if (l.init() != null) coerce(expr(l.init()), t, l.pos()).emit.run();
		else zero(t);
		cb.storeLocal(t.kind(), local(l.name(), t).slot);
	}

	private void loop(Stmt init, Expr c, boolean until, List<Expr> step, Stmt body, boolean bodyFirst) {
		scopes.push(new HashMap<>());
		if (init instanceof Block b) for (Stmt s : b.body()) statement(s);
		Label start = cb.newLabel(), next = cb.newLabel(), test = cb.newLabel(), done = cb.newLabel();
		if (!bodyFirst) cb.goto_(test);
		cb.labelBinding(start);
		breaks.push(done);
		continues.push(next);
		scoped(body);
		breaks.pop();
		continues.pop();
		cb.labelBinding(next);
		for (Expr e : step) statement(new ExprStmt(e, 0));
		cb.labelBinding(test);
		if (c == null) cb.goto_(start);
		else {
			condition(c);
			if (until) cb.ifeq(start); else cb.ifne(start);
		}
		cb.labelBinding(done);
		scopes.pop();
	}

	private void choose(Switch w) {
		Node v = expr(w.of());
		if (v.t.k() == K.STRING) v = coerce(v, T.NAME, w.pos());
		v.emit.run();
		int slot = cb.allocateLocal(v.t.kind());
		cb.storeLocal(v.t.kind(), slot);
		Label done = cb.newLabel(), other = null;
		List<Label> labels = new ArrayList<>();
		T t = v.t;
		Node saved = new Node(t, () -> cb.loadLocal(t.kind(), slot));
		for (Stmt s : w.body()) if (s instanceof Case c) {
			Label l = cb.newLabel();
			labels.add(l);
			if (c.value() == null) other = l;
			else {
				compare("==", saved, expr(c.value()), w.pos()).emit.run();
				cb.ifne(l);
			}
		}
		cb.goto_(other != null ? other : done);
		breaks.push(done);
		scopes.push(new HashMap<>());
		int i = 0;
		for (Stmt s : w.body()) if (s instanceof Case) cb.labelBinding(labels.get(i++)); else statement(s);
		scopes.pop();
		breaks.pop();
		cb.labelBinding(done);
	}

	private void giveBack(Return r) {
		if (stateFn) {
			if (r.values().isEmpty()) cb.aconst_null();
			else {
				Node n = expr(r.values().getFirst());
				if (n.t.k() == K.STRING || n.t.k() == K.LABEL || n.t.k() == K.NULL) n = coerce(n, T.STATE, r.pos());
				n.emit.run();
				if (n.t.k() == K.STATE && multiCall(r.values().getFirst()) == null) cb.invokestatic(RT, "jump", MethodTypeDesc.of(CD_Object, STATE));
				else if (n.t.ints()) cb.invokestatic(T.desc(Boolean.class), "valueOf", MethodTypeDesc.of(T.desc(Boolean.class), ConstantDescs.CD_boolean));
				else if (n.t.k() == K.STATE) cb.invokestatic(RT, "jump", MethodTypeDesc.of(CD_Object, STATE));
				else { drop(n.t); cb.aconst_null(); }
			}
			cb.areturn();
			return;
		}
		List<T> types = fn.returns;
		if (types.size() > 1) {
			MethodInfo m = r.values().size() == 1 ? multiCall(r.values().getFirst()) : null;
			if (m != null) rawMulti = true;
			if (m != null) { expr(r.values().getFirst()).emit.run(); cb.areturn(); return; }
			cb.loadConstant(types.size()).anewarray(CD_Object);
			for (int i = 0; i < types.size(); i++) {
				cb.dup().loadConstant(i);
				if (i < r.values().size()) coerce(expr(r.values().get(i)), types.get(i), r.pos()).emit.run(); else zero(types.get(i));
				box(types.get(i));
				cb.aastore();
			}
			cb.areturn();
			return;
		}
		if (r.values().isEmpty() || types.isEmpty() || types.getFirst().k() == K.VOID) {
			if (!r.values().isEmpty()) { Node n = expr(r.values().getFirst()); n.emit.run(); drop(n.t); }
			end(fn);
			return;
		}
		T t = types.getFirst();
		coerce(expr(r.values().getFirst()), t, r.pos()).emit.run();
		toJava(t, fn.ret);
		cb.return_(fn.ret == double.class ? TypeKind.DOUBLE : fn.ret.isPrimitive() ? TypeKind.INT : TypeKind.REFERENCE);
	}

	/** Set right before a call whose whole result array is wanted. */
	private boolean rawMulti;

	private MethodInfo multiCall(Expr e) {
		if (!(e instanceof Call c)) return null;
		MethodInfo m = null;
		if (c.target() instanceof Id i) m = cls.method(i.name());
		else if (c.target() instanceof Member k) {
			if (k.of() instanceof Id i && i.name().equals("super")) m = cls.parent.method(k.name());
			else {
				T t = typeName(k.of());
				if (t == null) t = expr(k.of()).t;
				if (t.c() != null) m = t.c().method(k.name());
			}
		}
		return m != null && m.returns.size() > 1 ? m : null;
	}

	private void multi(MultiAssign m) {
		MethodInfo f = multiCall(m.from());
		if (f == null) throw error(m.pos(), "this function returns only one value");
		rawMulti = true;
		expr(m.from()).emit.run();
		int slot = cb.allocateLocal(TypeKind.REFERENCE);
		cb.astore(slot);
		for (int i = 0; i < m.to().size(); i++) {
			T t = f.returns.get(i);
			int k = i;
			Node v = new Node(t, () -> { cb.aload(slot).loadConstant(k).aaload(); unbox(t); });
			if (m.declare()) {
				v.emit.run();
				cb.storeLocal(t.kind(), local(((Id) m.to().get(i)).name(), t).slot);
			} else {
				Node to = expr(m.to().get(i));
				if (to.place == null) throw error(m.pos(), "cannot assign to this");
				to.place.prepare();
				coerce(v, to.t, m.pos()).emit.run();
				to.place.store();
			}
		}
	}

	private void drop(T t) {
		if (t.k() == K.DOUBLE) cb.pop2(); else if (t.k() != K.VOID) cb.pop();
	}

	// ---- conversions ----

	private void box(T t) {
		if (t.ints()) cb.invokestatic(ConstantDescs.CD_Integer, "valueOf", MethodTypeDesc.of(ConstantDescs.CD_Integer, CD_int));
		else if (t.k() == K.DOUBLE) cb.invokestatic(ConstantDescs.CD_Double, "valueOf", MethodTypeDesc.of(ConstantDescs.CD_Double, CD_double));
	}

	private void unbox(T t) {
		if (t.ints()) cb.invokestatic(RT, "toInt", MethodTypeDesc.of(CD_int, CD_Object));
		else if (t.k() == K.DOUBLE) cb.invokestatic(RT, "toDouble", MethodTypeDesc.of(CD_double, CD_Object));
		else if (t.java() != Object.class) cb.checkcast(T.desc(t.java()));
	}

	private void adaptTop(Class<?> from, Class<?> to) {
		if (!to.isPrimitive() && !to.isAssignableFrom(from)) cb.checkcast(T.desc(to));
	}

	/** The value on the stack has script type t; a Java field or parameter wants c. */
	private void toJava(T t, Class<?> c) {
		if (c == double.class) { if (t.ints()) cb.i2d(); }
		else if (c == int.class || c == boolean.class) { if (t.k() == K.DOUBLE) cb.d2i(); else if (!t.ints()) throw new LoadException("Java wants a number but the script has " + t); }
		else if (c.isPrimitive()) throw new LoadException("unsupported Java type " + c);
		else {
			if (!t.ref()) { if (c != Object.class) throw new LoadException("Java wants " + c.getSimpleName() + " but the script has " + t); box(t); }
			else adaptTop(t.java(), c);
		}
	}

	private void fromJava(Class<?> c, T t) {
		if (c == double.class) { if (t.ints()) cb.d2i(); }
		else if (c == int.class || c == boolean.class) { if (t.k() == K.DOUBLE) cb.i2d(); else if (!t.ints()) throw new LoadException("Java gives a number but the script wants " + t); }
		else if (t.number()) unbox(t);
		else if (t.k() != K.VOID) adaptTop(c, t.java());
	}

	private Node constantNode(T t, Object v) {
		return new Node(t, v, () -> {
			if (t.k() == K.DOUBLE) cb.loadConstant(((Number) v).doubleValue());
			else if (t.ints()) cb.loadConstant(v instanceof Boolean b ? b ? 1 : 0 : ((Number) v).intValue());
			else cb.ldc((String) v);
		}, null);
	}

	private Node bool(Node n) {
		if (n.t.k() == K.BOOL) return n;
		if (n.c != null && n.t.number()) return constantNode(T.BOOL, ((Number) n.c).doubleValue() != 0 ? 1 : 0);
		return new Node(T.BOOL, () -> {
			n.emit.run();
			if (n.t.ints()) flag(Opcode.IFNE);
			else if (n.t.k() == K.DOUBLE) { cb.dconst_0().dcmpl(); flag(Opcode.IFNE); }
			else if (n.t.text()) cb.invokestatic(RT, n.t.k() == K.STRING ? "nonEmpty" : "nonNone", MethodTypeDesc.of(ConstantDescs.CD_boolean, STR));
			else flag(Opcode.IFNONNULL);
		});
	}

	/** Turns a jump condition into 0 or 1. */
	private void flag(Opcode op) {
		cb.ifThenElse(op, a -> a.iconst_1(), a -> a.iconst_0());
	}

	private Node coerce(Node n, T to, int pos) {
		if (n.t.equals(to)) return n;
		T from = n.t;
		K f = from.k(), k = to.k();
		if (k == K.VOID) return n;
		if (f == K.VOID) throw error(pos, "this function returns nothing, but a value of type " + to + " is needed");
		if (k == K.BOOL) return bool(n);
		if (to.ints()) {
			if (from.ints()) return n.c != null ? constantNode(to, n.c) : new Node(to, n.emit);
			if (f == K.DOUBLE) return n.c != null ? constantNode(to, (int) ((Number) n.c).doubleValue()) : new Node(to, () -> { n.emit.run(); cb.d2i(); });
			if (from.text()) {
				if (n.c != null && k == K.COLOR) return constantNode(to, Rt.color((String) n.c));
				String m = switch (k) { case COLOR -> "color"; case SPRITE -> "sprite"; case TRANSLATION -> "translation"; default -> "parseInt"; };
				return new Node(to, () -> { n.emit.run(); cb.invokestatic(RT, m, MethodTypeDesc.of(CD_int, STR)); });
			}
		}
		if (k == K.DOUBLE && from.ints())
			return n.c != null ? constantNode(to, ((Number) n.c).doubleValue()) : new Node(to, () -> {
				n.emit.run();
				if (f == K.UINT) cb.invokestatic(RT, "unsigned", MethodTypeDesc.of(CD_double, CD_int)); else cb.i2d();
			});
		if (to.text()) {
			if (from.text()) {
				if (k == K.STRING) return n.c != null ? constantNode(to, n.c) : new Node(to, n.emit);
				if (f != K.STRING) return new Node(to, n.c, n.emit, null);
				if (n.c != null) return constantNode(to, k == K.NAME ? Rt.name((String) n.c) : k == K.SOUND ? Rt.name0((String) n.c) : n.c);
				return new Node(to, () -> { n.emit.run(); if (k != K.TEXTURE) cb.invokestatic(RT, k == K.NAME ? "name" : "name0", MethodTypeDesc.of(STR, STR)); });
			}
			if (f == K.NULL) return constantNode(to, k == K.NAME ? "none" : "");
			if (k == K.SOUND && from.ints()) return constantNode(to, "");
			if (f == K.CLASS) return new Node(to, () -> { n.emit.run(); cb.invokestatic(RT, "className", MethodTypeDesc.of(STR, CLS)); });
			if (k == K.STRING || k == K.NAME) return new Node(to, () -> { n.emit.run(); box(from); cb.invokestatic(RT, "string", MethodTypeDesc.of(STR, CD_Object)); });
		}
		if (k == K.CLASS) {
			if (f == K.CLASS || f == K.NULL) return new Node(to, n.emit);
			if (from.text()) {
				if (n.c != null) {
					String s = ((String) n.c).toLowerCase(Locale.ROOT);
					if (s.isEmpty() || s.equals("none")) return new Node(to, () -> cb.aconst_null());
					ZClass c = scripts.find(s);
					if (c == null) {
						scripts.unknownClasses.computeIfAbsent((String) n.c, x -> new TreeSet<>()).add(where);
						return new Node(to, () -> cb.aconst_null());
					}
					return classNode(c, to);
				}
				return new Node(to, () -> { n.emit.run(); cb.invokestatic(RT, "findClass", MethodTypeDesc.of(CLS, STR)); });
			}
			if (f == K.OTHER || f == K.OBJ) return new Node(to, () -> { n.emit.run(); cb.checkcast(CLS); });
		}
		if (k == K.STATE) {
			if (f == K.NULL) return new Node(to, n.emit);
			if (from.text() || f == K.LABEL || from.ints()) {
				if (n.c instanceof String s && s.isEmpty()) return new Node(to, () -> cb.aconst_null());
				return new Node(to, () -> resolveLabel(from.ints() ? coerce(n, T.LABEL, pos) : n));
			}
		}
		if (k == K.LABEL) {
			if (from.text() || f == K.STATE || f == K.NULL) return new Node(to, n.emit);
			if (from.ints()) {
				if (!stateFn) throw error(pos, "a number of frames to jump only works in a state");
				if (n.c != null && ((Number) n.c).intValue() == 0) return new Node(to, () -> cb.aconst_null());
				return new Node(to, () -> { cb.aload(2); n.emit.run(); cb.invokestatic(RT, "offset", MethodTypeDesc.of(CD_Object, INFO, CD_int)); });
			}
		}
		if (f == K.NULL && to.ref()) return new Node(to, n.emit);
		if (k == K.OTHER) return new Node(to, () -> { n.emit.run(); box(from); });
		if (k == K.VEC3 && f == K.VEC2) return new Node(to, () -> { n.emit.run(); cb.invokestatic(RT, "vec3", MethodTypeDesc.of(V3, V2)); });
		if (f == K.OTHER) return new Node(to, () -> { n.emit.run(); unbox(to); });
		if (to.c() != null && from.c() != null) {
			if (!from.c().isA(to.c()) && !to.c().isA(from.c())) throw error(pos, "cannot turn " + from + " into " + to);
			return new Node(to, () -> { n.emit.run(); adaptTop(from.java(), to.java()); });
		}
		if (f == k && (k == K.ARRAY || k == K.LIST || k == K.MAP)) return n;
		throw error(pos, "cannot turn " + from + " into " + to);
	}

	private Node classNode(ZClass c, T t) {
		return new Node(t, () -> cb.ldc(DynamicConstantDesc.ofNamed(CLASS_CONST, "c" + c.id, CLS)));
	}

	private void resolveLabel(Node n) {
		if (action) cb.aload(0).aload(1).aload(2);
		else if (self != null && self.k() == K.OBJ) cb.aload(0).aconst_null().aconst_null();
		else throw new LoadException("a state label needs an actor");
		n.emit.run();
		cb.invokestatic(RT, "resolveState", MethodTypeDesc.of(STATE, CD_Object, CD_Object, INFO, CD_Object));
	}

	// ---- expressions ----

	/** Value of a constant expression, or an error. */
	Object constant(Expr e, Lexer at, int pos) {
		lx = at;
		Node n = expr(e);
		if (n.c == null) throw error(pos, "this must be a constant");
		return n.c;
	}

	/** Value for a Default block: a number, text, ZClass, Vec2 or Vec3, or null for a missing class. */
	Object value(Expr e, T want, Lexer at, int pos) {
		lx = at;
		decorate = cls.decorate();
		if (e instanceof Vec v) {
			double[] d = new double[3];
			for (int i = 0; i < v.parts().size(); i++) d[i] = ((Number) constant(v.parts().get(i), at, pos)).doubleValue();
			return v.parts().size() == 2 ? new Vec2(d[0], d[1]) : new Vec3(d[0], d[1], d[2]);
		}
		Node n = expr(e);
		if (n.t.k() == K.NULL) return null;
		if (n.c == null) throw error(pos, "this must be a constant");
		if (want == null) return n.c;
		if (want.k() == K.CLASS) {
			ZClass c = scripts.find((String) n.c);
			if (c == null && !((String) n.c).isEmpty() && !n.c.equals("none")) scripts.unknownClasses.computeIfAbsent((String) n.c, x -> new TreeSet<>()).add(cls.displayName + " defaults");
			return c;
		}
		return coerce(n, want, pos).c;
	}

	private Node expr(Expr e) {
		return switch (e) {
			case IntLit i -> constantNode(T.INT, i.v());
			case FloatLit f -> constantNode(T.DOUBLE, f.v());
			case StrLit s -> constantNode(T.STRING, s.v());
			case NameLit s -> constantNode(T.NAME, Rt.name(s.v()));
			case BoolLit b -> constantNode(T.BOOL, b.v() ? 1 : 0);
			case NullLit n -> new Node(T.NULL, () -> cb.aconst_null());
			case Id i -> name(i);
			case Member m -> member(m);
			case Index i -> index(i);
			case Call c -> call(c);
			case NamedArg n -> throw error(0, "named argument in the wrong place");
			case ClassCast c -> {
				ZClass want = scripts.get(c.type().name());
				Node v = expr(c.value());
				T t = new T(K.CLASS, want, null, 0);
				Node w = coerce(v, t, c.pos());
				yield v.c != null ? w : new Node(t, () -> {
					w.emit.run();
					classNode(want, t).emit.run();
					cb.invokestatic(RT, "castClass", MethodTypeDesc.of(CLS, CLS, CLS));
				});
			}
			case Unary u -> unary(u);
			case PostInc p -> {
				Node n = expr(p.of());
				Runnable r = assign(new Assign(p.op().equals("++") ? "+=" : "-=", p.of(), new IntLit(1), p.pos()), false);
				yield new Node(n.t, () -> { n.emit.run(); r.run(); });
			}
			case Binary b -> binary(b);
			case Assign a -> {
				T t = expr(a.to()).t;
				yield new Node(t, assign(a, true));
			}
			case Cond c -> {
				Node q = bool(expr(c.c())), a = expr(c.a()), b = expr(c.b());
				T t = common(a.t, b.t, c.pos());
				Node x = coerce(a, t, c.pos()), y = coerce(b, t, c.pos());
				yield new Node(t, () -> {
					Label no = cb.newLabel(), done = cb.newLabel();
					q.emit.run();
					cb.ifeq(no);
					x.emit.run();
					if (t.ref() && t.java() != Object.class) cb.checkcast(T.desc(t.java()));
					cb.goto_(done).labelBinding(no);
					y.emit.run();
					if (t.ref() && t.java() != Object.class) cb.checkcast(T.desc(t.java()));
					cb.labelBinding(done);
				});
			}
			case Vec v -> {
				List<Node> p = new ArrayList<>();
				for (Expr x : v.parts()) p.add(expr(x));
				if (p.size() == 2 && p.getFirst().t.k() == K.VEC2) {
					Node z = coerce(p.get(1), T.DOUBLE, v.pos());
					yield new Node(T.VEC3, () -> { p.getFirst().emit.run(); z.emit.run(); cb.invokestatic(RT, "vec3", MethodTypeDesc.of(V3, V2, CD_double)); });
				}
				boolean three = p.size() == 3;
				yield new Node(three ? T.VEC3 : T.VEC2, () -> {
					for (Node n : p) coerce(n, T.DOUBLE, v.pos()).emit.run();
					if (three) cb.invokestatic(RT, "vec3", MethodTypeDesc.of(V3, CD_double, CD_double, CD_double));
					else cb.invokestatic(RT, "vec2", MethodTypeDesc.of(V2, CD_double, CD_double));
				});
			}
			case Ast.Random r -> random(r);
		};
	}

	private T common(T a, T b, int pos) {
		if (a.equals(b)) return a;
		if (a.number() && b.number()) return a.k() == K.DOUBLE || b.k() == K.DOUBLE ? T.DOUBLE : a.k() == K.UINT && b.k() == K.UINT ? T.UINT : a.k() == K.COLOR ? a : T.INT;
		if (a.k() == K.NULL) return b;
		if (b.k() == K.NULL) return a;
		if (a.text() && b.text()) return a.k() == K.STRING ? b.k() == K.NAME ? T.NAME : b : a;
		if (a.k() == K.STATE && (b.text() || b.k() == K.LABEL)) return a;
		if (b.k() == K.STATE && (a.text() || a.k() == K.LABEL)) return b;
		if (a.k() == K.CLASS && b.text()) return a;
		if (b.k() == K.CLASS && a.text()) return b;
		if (a.c() != null && b.c() != null && a.k() == b.k()) for (ZClass z = a.c(); z != null; z = z.parent) if (b.c().isA(z)) return new T(a.k(), z, null, 0);
		throw error(pos, "the two values have different types: " + a + " and " + b);
	}

	private Var var(String n) {
		for (Map<String, Var> m : scopes) {
			Var v = m.get(n);
			if (v != null) return v;
		}
		return null;
	}

	private Node place(T t, Place p) {
		return new Node(t, null, () -> { p.prepare(); p.load(); }, p);
	}

	private Node self() { return new Node(self, () -> cb.aload(0)); }

	private T invokerType() { return new T(K.OBJ, cls, null, 0); }

	private Node name(Id i) {
		String n = i.name();
		Var v = var(n);
		if (v != null) {
			if (v.slot < 0) return constantNode(v.t, v.constant);
			return place(v.t, new Place() {
				@Override void prepare() {}
				@Override void load() {
					if (v.ref) { cb.aload(v.slot).getfield(REF, "v", CD_Object); unbox(v.t); }
					else { cb.loadLocal(v.t.kind(), v.slot); adaptTop(v.java, v.t.java()); if (v.t.k() == K.DOUBLE != (v.java == double.class)) throw new LoadException("parameter kinds differ"); }
				}
				@Override void store() {
					if (v.ref) { box(v.t); cb.aload(v.slot).swap().putfield(REF, "v", CD_Object); }
					else cb.storeLocal(v.t.kind(), v.slot);
				}
			});
		}
		if (n.equals("self") && self != null) return self();
		if (n.equals("invoker") && action) return new Node(invokerType(), () -> { cb.aload(1); if (invokerType().java() != Object.class) cb.checkcast(T.desc(invokerType().java())); });
		if (n.equals("default") && self != null) return defaultOf(self());
		Node c = constantIn(cls, n);
		if (c != null) return c;
		if (self != null) {
			Node f = fieldOf(self(), n, i.pos());
			if (f != null) return f;
		}
		FieldInfo st = cls.field(n);
		if (st != null && st.isStatic()) return staticField(st);
		if (cls.arrays.containsKey(n)) return arrayConst(cls, n);
		Expr g = scripts.constants.get(n);
		if (g != null) return foldGlobal(n, g);
		ZClass globals = scripts.find("_");
		FieldInfo gf = globals.field(n);
		if (gf != null) return staticField(gf);
		if (pinkvalley.core.CVars.exists(n)) {
			Object d = pinkvalley.core.CVars.get(n);
			T t = d instanceof Double ? T.DOUBLE : d instanceof Boolean ? T.BOOL : d instanceof String ? T.STRING : T.INT;
			return new Node(t, () -> { cb.ldc(n).invokestatic(T.desc(pinkvalley.core.CVars.class), "get", MethodTypeDesc.of(CD_Object, STR)); unbox(t); });
		}
		if (n.equals("stateinfo") && action) return new Node(new T(K.STRUCT, scripts.get("fstateparaminfo"), null, 0), () -> cb.aload(2));
		Integer special = pinkvalley.core.Specials.number(n);
		if (special != null) return constantNode(T.INT, special);
		throw error(i.pos(), "unknown name '" + n + "'");
	}

	private Node arrayConst(ZClass c, String n) {
		T t = new Compiler(scripts, c).arrayType(c.arrays.get(n));
		return new Node(t, () -> cb.getstatic(c.desc(), "a_" + n, T.desc(t.java())));
	}

	private Node foldGlobal(String n, Expr e) {
		Object o = scripts.folded.get(n);
		Node r;
		if (o == null) {
			r = new Compiler(scripts, scripts.get("object")).expr(e);
			if (r.c == null) throw new LoadException("'" + n + "' is not constant");
			scripts.folded.put(n, new Object[] {r.t, r.c});
			return constantNode(r.t, r.c);
		}
		return constantNode((T) ((Object[]) o)[0], ((Object[]) o)[1]);
	}

	private Node constantIn(ZClass c, String n) {
		for (ZClass z = c; z != null; z = z.parent) {
			Expr e = z.constants.get(n);
			if (e != null) {
				Compiler k = new Compiler(scripts, z);
				Node r = k.expr(e);
				if (r.c == null) throw new LoadException("constant '" + n + "' of " + z.displayName + " has no fixed value");
				return constantNode(r.t, r.c);
			}
		}
		return null;
	}

	/** Notes who uses a native field that has no Java field yet; it would always read as zero. */
	private void noteField(FieldInfo f) {
		if (f.ownerJava() != null || scripts.missingFields.isEmpty() || !f.jname().startsWith("f_")) return;
		String k = scripts.missingFields.get(f.owner().packageName() + "." + f.owner().displayName() + "." + f.jname().substring(2));
		if (k != null) scripts.missing.get(k).add(where);
	}

	private Node staticField(FieldInfo f) {
		noteField(f);
		return place(f.type(), new Place() {
			@Override void prepare() {}
			@Override void load() { cb.getstatic(f.owner(), f.jname(), T.desc(f.jtype())); live(f.type(), f.jtype()); fromJava(f.jtype(), f.type()); }
			@Override void store() { toJava(f.type(), f.jtype()); cb.putstatic(f.owner(), f.jname(), T.desc(f.jtype())); }
		});
	}

	/** Replaces a reference to something destroyed with null. */
	private void live(T t, Class<?> j) {
		if (t.k() != K.OBJ || !ZObject.class.isAssignableFrom(j)) return;
		cb.invokestatic(RT, "live", MethodTypeDesc.of(T.desc(ZObject.class), T.desc(ZObject.class)));
		if (j != ZObject.class) cb.checkcast(T.desc(j));
	}

	private Node defaultOf(Node o) {
		return new Node(o.t, () -> {
			o.emit.run();
			adaptTop(o.t.java(), ZObject.class);
			cb.invokestatic(RT, "defaults", MethodTypeDesc.of(T.desc(ZObject.class), T.desc(ZObject.class)));
			adaptTop(ZObject.class, o.t.java());
		});
	}

	private static final Map<String, String[]> OLD_NAMES = Map.ofEntries(Map.entry("x", new String[] {"pos", "x"}), Map.entry("y", new String[] {"pos", "y"}), Map.entry("z", new String[] {"pos", "z"}),
		Map.entry("velx", new String[] {"vel", "x"}), Map.entry("vely", new String[] {"vel", "y"}), Map.entry("velz", new String[] {"vel", "z"}),
		Map.entry("momx", new String[] {"vel", "x"}), Map.entry("momy", new String[] {"vel", "y"}), Map.entry("momz", new String[] {"vel", "z"}),
		Map.entry("scalex", new String[] {"scale", "x"}), Map.entry("scaley", new String[] {"scale", "y"}));

	/** Puts the owner of a member on the stack with the right Java type. */
	private void receiver(Node o, ClassDesc owner, Class<?> ownerJava) {
		o.emit.run();
		if (ownerJava != null) adaptTop(o.t.java(), ownerJava);
		else cb.checkcast(owner);
	}

	private Node fieldOf(Node o, String n, int pos) {
		if (o.t.c() == null) return null;
		String[] old = o.t.k() == K.OBJ && o.t.c().isA("actor") ? OLD_NAMES.get(n) : null;
		if (old != null) return component(fieldOf(o, old[0], pos), old[1]);
		FieldInfo f = o.t.c().field(n);
		if (f == null) return null;
		if (f.isStatic()) return staticField(f);
		noteField(f);
		ClassDesc jd = T.desc(f.jtype());
		if (f.bit() != null) return place(T.BOOL, new Place() {
			{ slots = 1; }
			@Override void prepare() { receiver(o, f.owner(), f.ownerJava()); }
			@Override void load() { cb.getfield(f.owner(), f.jname(), jd).loadConstant(f.bit()).iushr().iconst_1().iand(); }
			@Override void store() {
				int v = cb.allocateLocal(TypeKind.INT);
				cb.istore(v).dup().getfield(f.owner(), f.jname(), jd).loadConstant(~(1 << f.bit())).iand().iload(v).loadConstant(f.bit()).ishl().ior().putfield(f.owner(), f.jname(), jd);
			}
		});
		return place(f.type(), new Place() {
			{ slots = 1; }
			@Override void prepare() { receiver(o, f.owner(), f.ownerJava()); }
			@Override void load() { cb.getfield(f.owner(), f.jname(), jd); live(f.type(), f.jtype()); fromJava(f.jtype(), f.type()); }
			@Override void store() { toJava(f.type(), f.jtype()); cb.putfield(f.owner(), f.jname(), jd); }
		});
	}

	/** x, y, z and xy of a vector, or r, g, b, a of a color. */
	private Node component(Node v, String n) {
		if (v.t.k() == K.COLOR) {
			int shift = switch (n) { case "r" -> 16; case "g" -> 8; case "b" -> 0; case "a" -> 24; default -> -1; };
			return shift < 0 ? null : new Node(T.INT, () -> { v.emit.run(); cb.loadConstant(shift).iushr().loadConstant(255).iand(); });
		}
		boolean three = v.t.k() == K.VEC3;
		ClassDesc d = three ? V3 : V2;
		boolean xy = three && n.equals("xy");
		if (!xy && !n.equals("x") && !n.equals("y") && !(three && n.equals("z"))) return null;
		T t = xy ? T.VEC2 : T.DOUBLE;
		ClassDesc td = xy ? V2 : CD_double;
		Runnable get = () -> cb.invokevirtual(d, n, MethodTypeDesc.of(td));
		if (v.place == null) return new Node(t, () -> { v.emit.run(); get.run(); });
		Place p = v.place;
		return new Node(t, null, () -> { v.emit.run(); get.run(); }, new Place() {
			{ slots = p.slots; }
			@Override void prepare() { p.prepare(); }
			@Override void load() { p.load(); get.run(); }
			@Override void store() {
				int s = cb.allocateLocal(t.kind());
				cb.storeLocal(t.kind(), s);
				if (slots == 1) cb.dup(); else if (slots == 2) cb.dup2();
				p.load();
				cb.loadLocal(t.kind(), s).invokevirtual(d, "with" + Character.toUpperCase(n.charAt(0)) + n.substring(1), MethodTypeDesc.of(d, td));
				p.store();
			}
		});
	}

	/** The type named by an expression, unless a variable or field hides it. */
	private T typeName(Expr e) {
		if (!(e instanceof Id i) || var(i.name()) != null || i.name().equals("self")) return null;
		if (cls.field(i.name()) != null && self != null) return null;
		ZClass c = scripts.find(i.name().equals("string") ? "stringstruct" : i.name());
		if (c == null || i.name().equals("level") || scripts.find("_").field(i.name()) != null) return null;
		return new T(c.struct ? K.STRUCT : K.OBJ, c, null, 0);
	}

	private Node member(Member m) {
		String n = m.name();
		if (m.of() instanceof Id i && var(i.name()) == null) {
			Object lim = switch (i.name() + "." + n) {
				case "int.max" -> Integer.MAX_VALUE;
				case "int.min" -> Integer.MIN_VALUE;
				case "double.max", "float.max" -> Double.MAX_VALUE;
				case "double.min_normal" -> Double.MIN_NORMAL;
				case "double.epsilon" -> Math.ulp(1.0);
				case "double.infinity" -> Double.POSITIVE_INFINITY;
				default -> null;
			};
			if (lim != null) return constantNode(lim instanceof Integer ? T.INT : T.DOUBLE, lim);
			T t = typeName(m.of());
			if (t != null) {
				Node c = constantIn(t.c(), n);
				if (c != null) return c;
				FieldInfo f = t.c().field(n);
				if (f != null && f.isStatic()) return staticField(f);
				if (t.c().arrays.containsKey(n)) return arrayConst(t.c(), n);
			}
		}
		Node o = expr(m.of());
		if (n.equals("default") && o.t.k() == K.OBJ) return defaultOf(o);
		Node r = switch (o.t.k()) {
			case VEC2, VEC3, COLOR -> component(o, n);
			case STATE -> fieldOf(new Node(new T(K.STRUCT, scripts.get("state"), null, 0), o.emit), n, m.pos());
			case ARRAY -> n.equals("size") ? constantNode(T.INT, o.t.size()) : null;
			default -> null;
		};
		if (r == null && o.t.c() != null) {
			r = fieldOf(o, n, m.pos());
			if (r == null) r = constantIn(o.t.c(), n);
		}
		if (r == null) throw error(m.pos(), "'" + n + "' does not exist in " + o.t);
		return r;
	}

	private Node index(Index x) {
		Node o = expr(x.of()), i = coerce(expr(x.index()), T.INT, x.pos());
		if (o.t.k() == K.ARRAY) {
			T e = o.t.elem();
			return place(e, new Place() {
				{ slots = 2; }
				@Override void prepare() { o.emit.run(); i.emit.run(); }
				@Override void load() { cb.arrayLoad(arrayKind(e)); live(e, e.java()); }
				@Override void store() { cb.arrayStore(arrayKind(e)); }
			});
		}
		if (o.t.k() == K.LIST) {
			T e = o.t.elem();
			return place(e, new Place() {
				{ slots = 2; }
				@Override void prepare() { o.emit.run(); i.emit.run(); }
				@Override void load() { cb.invokevirtual(LIST, "get", MethodTypeDesc.of(CD_Object, CD_int)); unbox(e); live(e, e.java()); }
				@Override void store() { box(e); cb.invokevirtual(LIST, "set", MethodTypeDesc.of(CD_Object, CD_int, CD_Object)).pop(); }
			});
		}
		throw error(x.pos(), "cannot index " + o.t);
	}

	private Runnable assign(Assign a, boolean keep) {
		Node to = expr(a.to());
		if (to.place == null) throw error(a.pos(), "cannot assign to this");
		Node v = expr(a.value());
		Place p = to.place;
		return () -> {
			p.prepare();
			if (a.op().equals("=")) coerce(v, to.t, a.pos()).emit.run();
			else {
				if (p.slots == 1) cb.dup(); else if (p.slots == 2) cb.dup2();
				Node old = new Node(to.t, p::load);
				coerce(operate(a.op().substring(0, a.op().length() - 1), old, v, a.pos()), to.t, a.pos()).emit.run();
			}
			if (keep) {
				int s = cb.allocateLocal(to.t.kind());
				cb.storeLocal(to.t.kind(), s).loadLocal(to.t.kind(), s);
				p.store();
				cb.loadLocal(to.t.kind(), s);
			} else p.store();
		};
	}

	private Node unary(Unary u) {
		if (u.op().equals("++") || u.op().equals("--")) {
			Assign a = new Assign(u.op().equals("++") ? "+=" : "-=", u.of(), new IntLit(1), u.pos());
			return new Node(expr(u.of()).t, assign(a, true));
		}
		Node n = expr(u.of());
		return switch (u.op()) {
			case "-" -> {
				if (n.t.k() == K.DOUBLE) yield n.c != null ? constantNode(T.DOUBLE, -(double) n.c) : new Node(n.t, () -> { n.emit.run(); cb.dneg(); });
				if (n.t.k() == K.VEC2 || n.t.k() == K.VEC3) yield operate("*", n, constantNode(T.DOUBLE, -1.0), u.pos());
				Node i = coerce(n, T.INT, u.pos());
				yield i.c != null ? constantNode(T.INT, -((Number) i.c).intValue()) : new Node(T.INT, () -> { i.emit.run(); cb.ineg(); });
			}
			case "~" -> {
				Node i = coerce(n, T.INT, u.pos());
				yield i.c != null ? constantNode(T.INT, ~((Number) i.c).intValue()) : new Node(T.INT, () -> { i.emit.run(); cb.iconst_m1().ixor(); });
			}
			case "!" -> {
				Node b = bool(n);
				yield b.c != null ? constantNode(T.BOOL, ((Number) b.c).intValue() ^ 1) : new Node(T.BOOL, () -> { b.emit.run(); cb.iconst_1().ixor(); });
			}
			default -> throw error(u.pos(), "'" + u.op() + "' is not supported");
		};
	}

	private Node binary(Binary b) {
		if (b.op().equals("&&") || b.op().equals("||")) {
			Node x = bool(expr(b.a())), y = bool(expr(b.b()));
			boolean and = b.op().equals("&&");
			if (x.c != null && y.c != null) return constantNode(T.BOOL, and ? ((Number) x.c).intValue() & ((Number) y.c).intValue() : ((Number) x.c).intValue() | ((Number) y.c).intValue());
			return new Node(T.BOOL, () -> {
				Label done = cb.newLabel();
				x.emit.run();
				cb.dup();
				if (and) cb.ifeq(done); else cb.ifne(done);
				cb.pop();
				y.emit.run();
				cb.labelBinding(done);
			});
		}
		if (b.op().equals("is")) {
			Node x = expr(b.a());
			Node y = coerce(b.b() instanceof Id i && typeName(i) != null ? constantNode(T.STRING, i.name()) : expr(b.b()), new T(K.CLASS, scripts.get("object"), null, 0), b.pos());
			return new Node(T.BOOL, () -> { x.emit.run(); y.emit.run(); cb.invokestatic(RT, "is", MethodTypeDesc.of(ConstantDescs.CD_boolean, CD_Object, CLS)); });
		}
		return operate(b.op(), expr(b.a()), expr(b.b()), b.pos());
	}

	private Node operate(String op, Node a, Node b, int pos) {
		switch (op) {
			case "==", "!=", "<", ">", "<=", ">=", "~==" -> { return compare(op, a, b, pos); }
			case ".." -> {
				Node x = coerce(a, T.STRING, pos), y = coerce(b, T.STRING, pos);
				if (x.c != null && y.c != null) return constantNode(T.STRING, (String) x.c + y.c);
				return new Node(T.STRING, () -> { x.emit.run(); y.emit.run(); cb.invokevirtual(STR, "concat", MethodTypeDesc.of(STR, STR)); });
			}
			default -> { }
		}
		boolean va = a.t.k() == K.VEC2 || a.t.k() == K.VEC3, vb = b.t.k() == K.VEC2 || b.t.k() == K.VEC3;
		if (va || vb) {
			if (va && vb) {
				Node x = a.t.k() == b.t.k() ? a : coerce(a, T.VEC3, pos), y = a.t.k() == b.t.k() ? b : coerce(b, T.VEC3, pos);
				ClassDesc d = x.t.k() == K.VEC3 ? V3 : V2;
				boolean dot = op.equals("dot");
				String f = switch (op) { case "+" -> "plus"; case "-" -> "minus"; case "dot" -> "dot"; case "cross" -> "cross"; default -> throw error(pos, "'" + op + "' does not work on vectors"); };
				return new Node(dot ? T.DOUBLE : x.t, () -> { x.emit.run(); y.emit.run(); cb.invokevirtual(d, f, MethodTypeDesc.of(dot ? CD_double : d, d)); });
			}
			Node v = va ? a : b, s = coerce(va ? b : a, T.DOUBLE, pos);
			ClassDesc d = v.t.k() == K.VEC3 ? V3 : V2;
			if (!op.equals("*") && !(op.equals("/") && va)) throw error(pos, "'" + op + "' does not work on vectors");
			return new Node(v.t, () -> {
				v.emit.run();
				if (op.equals("/")) { cb.dconst_1(); s.emit.run(); cb.ddiv(); } else s.emit.run();
				cb.invokevirtual(d, "times", MethodTypeDesc.of(d, CD_double));
			});
		}
		if (op.equals("+") && a.t.k() == K.STATE && b.t.ints()) return new Node(T.STATE, () -> { a.emit.run(); b.emit.run(); cb.invokevirtual(STATE, "plus", MethodTypeDesc.of(STATE, CD_int)); });
		// shortcut: numbered neighbours of a picture are only used by the Heretic wings, replace when that item is needed
		if (op.equals("+") && a.t.k() == K.TEXTURE && b.t.ints()) return a;
		boolean bits = switch (op) { case "&", "|", "^", "<<", ">>", ">>>" -> true; default -> false; };
		if (op.equals("**")) {
			Node x = coerce(a, T.DOUBLE, pos), y = coerce(b, T.DOUBLE, pos);
			if (x.c != null && y.c != null) return constantNode(T.DOUBLE, Math.pow((double) x.c, (double) y.c));
			return new Node(T.DOUBLE, () -> { x.emit.run(); y.emit.run(); cb.invokestatic(T.desc(Math.class), "pow", MethodTypeDesc.of(CD_double, CD_double, CD_double)); });
		}
		if (!a.t.number() && !decorate || !b.t.number() && !decorate) throw error(pos, "'" + op + "' does not work on " + a.t + " and " + b.t);
		boolean dbl = !bits && (a.t.k() == K.DOUBLE || b.t.k() == K.DOUBLE);
		boolean uns = a.t.k() == K.UINT || b.t.k() == K.UINT && op.length() == 1 && b.c == null;
		T t = dbl ? T.DOUBLE : bits && a.t.k() == K.BOOL && b.t.k() == K.BOOL ? T.BOOL : uns ? T.UINT : T.INT;
		Node x = coerce(a, t, pos), y = coerce(b, t.k() == K.BOOL ? T.BOOL : t, pos);
		if (x.c != null && y.c != null) {
			if (dbl) {
				double p = ((Number) x.c).doubleValue(), q = ((Number) y.c).doubleValue();
				return constantNode(t, switch (op) { case "+" -> p + q; case "-" -> p - q; case "*" -> p * q; case "/" -> p / q; default -> p % q; });
			}
			int p = ((Number) x.c).intValue(), q = ((Number) y.c).intValue();
			if ((op.equals("/") || op.equals("%")) && q == 0) throw error(pos, "division by zero");
			return constantNode(t, switch (op) { case "+" -> p + q; case "-" -> p - q; case "*" -> p * q; case "/" -> p / q; case "%" -> p % q; case "&" -> p & q; case "|" -> p | q; case "^" -> p ^ q; case "<<" -> p << q; case ">>" -> uns ? p >>> q : p >> q; default -> p >>> q; });
		}
		return new Node(t, () -> {
			x.emit.run();
			y.emit.run();
			if (dbl) switch (op) { case "+" -> cb.dadd(); case "-" -> cb.dsub(); case "*" -> cb.dmul(); case "/" -> cb.ddiv(); default -> cb.drem(); }
			else switch (op) {
				case "+" -> cb.iadd();
				case "-" -> cb.isub();
				case "*" -> cb.imul();
				case "/" -> { if (uns) cb.invokestatic(ConstantDescs.CD_Integer, "divideUnsigned", MethodTypeDesc.of(CD_int, CD_int, CD_int)); else cb.idiv(); }
				case "%" -> { if (uns) cb.invokestatic(ConstantDescs.CD_Integer, "remainderUnsigned", MethodTypeDesc.of(CD_int, CD_int, CD_int)); else cb.irem(); }
				case "&" -> cb.iand();
				case "|" -> cb.ior();
				case "^" -> cb.ixor();
				case "<<" -> cb.ishl();
				case ">>" -> { if (uns) cb.iushr(); else cb.ishr(); }
				default -> cb.iushr();
			}
		});
	}

	private Node compare(String op, Node a, Node b, int pos) {
		if (a.t.number() && b.t.number()) {
			boolean dbl = a.t.k() == K.DOUBLE || b.t.k() == K.DOUBLE;
			if (a.c != null && b.c != null) {
				double p = ((Number) a.c).doubleValue(), q = ((Number) b.c).doubleValue();
				return constantNode(T.BOOL, switch (op) { case "==" -> p == q; case "!=" -> p != q; case "<" -> p < q; case ">" -> p > q; case "<=" -> p <= q; case ">=" -> p >= q; default -> Math.abs(p - q) < 1 / 65536.0; } ? 1 : 0);
			}
			if (dbl) {
				Node x = coerce(a, T.DOUBLE, pos), y = coerce(b, T.DOUBLE, pos);
				if (op.equals("~==")) return new Node(T.BOOL, () -> { x.emit.run(); y.emit.run(); cb.invokestatic(RT, "near", MethodTypeDesc.of(ConstantDescs.CD_boolean, CD_double, CD_double)); });
				return new Node(T.BOOL, () -> {
					x.emit.run();
					y.emit.run();
					if (op.startsWith("<")) cb.dcmpg(); else cb.dcmpl();
					flag(zeroTest(op));
				});
			}
			boolean uns = a.t.k() == K.UINT && b.t.k() == K.UINT && op.length() + 0 > 0 && !op.equals("==") && !op.equals("!=");
			return new Node(T.BOOL, () -> {
				a.emit.run();
				b.emit.run();
				if (uns) { cb.invokestatic(ConstantDescs.CD_Integer, "compareUnsigned", MethodTypeDesc.of(CD_int, CD_int, CD_int)); flag(zeroTest(op)); }
				else flag(switch (op) { case "==", "~==" -> Opcode.IF_ICMPEQ; case "!=" -> Opcode.IF_ICMPNE; case "<" -> Opcode.IF_ICMPLT; case ">" -> Opcode.IF_ICMPGT; case "<=" -> Opcode.IF_ICMPLE; default -> Opcode.IF_ICMPGE; });
			});
		}
		if (op.length() == 2 && (op.charAt(0) == '=' || op.charAt(0) == '!') || op.equals("~==")) {
			Node x, y;
			if (a.t.ref() && b.t.ref() && (a.t.text() && b.t.text() || a.t.c() == null || b.t.c() == null)) { T t = common(a.t, b.t, pos); x = coerce(a, t, pos); y = coerce(b, t, pos); }
			else { x = a.t.ints() && b.t.text() ? coerce(a, b.t, pos) : a; y = b.t.ints() && a.t.text() ? coerce(b, a.t, pos) : b; }
			boolean byValue = x.t.text() || x.t.k() == K.VEC2 || x.t.k() == K.VEC3 || x.t.k() == K.OTHER;
			return new Node(T.BOOL, () -> {
				x.emit.run();
				y.emit.run();
				if (op.equals("~==")) cb.invokestatic(RT, "sameText", MethodTypeDesc.of(ConstantDescs.CD_boolean, CD_Object, CD_Object));
				else if (byValue) { cb.invokestatic(T.desc(java.util.Objects.class), "equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, CD_Object, CD_Object)); if (op.equals("!=")) cb.iconst_1().ixor(); }
				else flag(op.equals("==") ? Opcode.IF_ACMPEQ : Opcode.IF_ACMPNE);
			});
		}
		throw error(pos, "cannot compare " + a.t + " and " + b.t);
	}

	private static Opcode zeroTest(String op) {
		return switch (op) { case "==" -> Opcode.IFEQ; case "!=" -> Opcode.IFNE; case "<" -> Opcode.IFLT; case ">" -> Opcode.IFGT; case "<=" -> Opcode.IFLE; default -> Opcode.IFGE; };
	}

	private Node random(Ast.Random r) {
		List<Node> a = new ArrayList<>();
		for (Expr e : r.args()) a.add(expr(e));
		String rng = r.rng();
		boolean real = r.fn().startsWith("f") || r.fn().startsWith("cf");
		T t = real ? T.DOUBLE : T.INT;
		ClassDesc td = real ? CD_double : CD_int;
		if (r.fn().endsWith("pick")) return new Node(t, () -> {
			// Pick a number, then walk to the value with that number.
			int s = cb.allocateLocal(TypeKind.INT);
			cb.ldc(rng).loadConstant(a.size()).invokestatic(RNG, "pick", MethodTypeDesc.of(CD_int, STR, CD_int)).istore(s);
			Label done = cb.newLabel();
			for (int i = 0; i < a.size(); i++) {
				Label next = cb.newLabel();
				if (i < a.size() - 1) cb.iload(s).loadConstant(i).if_icmpne(next);
				coerce(a.get(i), t, r.pos()).emit.run();
				cb.goto_(done).labelBinding(next);
			}
			if (real) cb.dconst_0(); else cb.iconst_0();
			cb.labelBinding(done);
		});
		if (r.fn().equals("random2")) return new Node(t, () -> {
			cb.ldc(rng);
			if (a.isEmpty()) cb.loadConstant(255); else coerce(a.getFirst(), T.INT, r.pos()).emit.run();
			cb.invokestatic(RNG, "random2", MethodTypeDesc.of(CD_int, STR, CD_int));
		});
		return new Node(t, () -> {
			cb.ldc(rng);
			if (a.isEmpty()) { if (real) cb.dconst_0().dconst_1(); else cb.iconst_0().loadConstant(255); }
			else { coerce(a.get(0), t, r.pos()).emit.run(); coerce(a.get(1), t, r.pos()).emit.run(); }
			cb.invokestatic(RNG, real ? "frandom" : "random", MethodTypeDesc.of(td, STR, td, td));
		});
	}

	// ---- calls ----

	private Node call(Call c) {
		if (c.target() instanceof Id i) {
			MethodInfo m = cls.method(i.name());
			if (m == null) {
				Node b = builtin(i.name(), c);
				if (b != null) return b;
				Integer special = pinkvalley.core.Specials.number(i.name());
				if (special != null) return lineSpecial(special, c);
				// Weapon and item states may call functions of the actor that owns them, and the other way round.
				throw error(c.pos(), "unknown function '" + i.name() + "'");
			}
			if (m.m.isStatic) return invoke(m, null, c, false);
			if (self == null) throw error(c.pos(), "'" + i.name() + "' needs an object");
			if (!m.m.action && action && !self.c().isA(m.owner)) {
				Node inv = name(new Id("invoker", c.pos()));
				return invoke(m, inv, c, false);
			}
			return invoke(m, self(), c, false);
		}
		if (c.target() instanceof Member m) {
			if (m.of() instanceof Id i && i.name().equals("super")) {
				MethodInfo f = cls.parent.method(m.name());
				if (f == null) throw error(c.pos(), "the parent has no function '" + m.name() + "'");
				return invoke(f, self(), c, true);
			}
			T t = typeName(m.of());
			if (t != null) {
				MethodInfo f = t.c().method(m.name());
				if (f != null) {
					if (!f.m.isStatic) {
						// Parent.Function(): a call to that exact version.
						if (self != null && cls.isA(t.c())) return invoke(f, self(), c, true);
						throw error(c.pos(), m.name() + " is not static");
					}
					return invoke(f, null, c, false);
				}
			}
			Node o = expr(m.of());
			Node r = switch (o.t.k()) {
				case STRING, NAME, SOUND -> textCall(o, m.name(), c);
				case VEC2, VEC3 -> switch (m.name()) {
					case "length" -> simple(o, m.name(), T.DOUBLE);
					case "lengthsquared" -> simple(o, "lengthSquared", T.DOUBLE);
					case "unit" -> simple(o, m.name(), o.t);
					case "angle" -> simple(o, m.name(), T.DOUBLE);
					case "plusz" -> { Node z = coerce(expr(c.args().getFirst()), T.DOUBLE, c.pos()); yield new Node(o.t, () -> { o.emit.run(); z.emit.run(); cb.invokevirtual(V3, "plusZ", MethodTypeDesc.of(V3, CD_double)); }); }
					default -> null;
				};
				case TEXTURE -> switch (m.name()) {
					case "isvalid", "exists" -> new Node(T.BOOL, () -> { o.emit.run(); cb.invokestatic(RT, "textureValid", MethodTypeDesc.of(ConstantDescs.CD_boolean, STR)); });
					case "isnull" -> new Node(T.BOOL, () -> { o.emit.run(); cb.ldc("-").invokevirtual(STR, "equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, CD_Object)); });
					case "setinvalid", "setnull" -> new Node(T.VOID, () -> { o.place.prepare(); cb.ldc(m.name().equals("setnull") ? "-" : ""); o.place.store(); });
					default -> null;
				};
				case LIST -> listCall(o, m.name(), c);
				case ARRAY -> m.name().equals("size") ? constantNode(T.INT, o.t.size()) : null;
				case CLASS -> switch (m.name()) {
					case "getclassname" -> new Node(T.NAME, () -> { o.emit.run(); cb.invokestatic(RT, "className", MethodTypeDesc.of(STR, CLS)); });
					case "isabstract" -> new Node(T.BOOL, () -> { o.emit.run(); cb.invokevirtual(CLS, "isAbstract", MethodTypeDesc.of(ConstantDescs.CD_boolean)); });
					case "getparentclass" -> new Node(o.t, () -> { o.emit.run(); cb.getfield(CLS, "parent", CLS); });
					default -> {
						MethodInfo f = o.t.c().method(m.name());
						yield f != null && f.m.isStatic ? invoke(f, null, c, false) : null;
					}
				};
				case STATE -> invoke(scripts.get("state").method(m.name()), new Node(new T(K.STRUCT, scripts.get("state"), null, 0), o.emit), c, false);
				case OBJ, STRUCT -> {
					if (o.t.k() == K.OBJ) {
						if (m.name().equals("getclass")) yield getClass(o);
						if (m.name().equals("getclassname")) yield new Node(T.NAME, () -> { getClass(o).emit.run(); cb.invokestatic(RT, "className", MethodTypeDesc.of(STR, CLS)); });
						if (m.name().equals("getparentclass")) yield new Node(new T(K.CLASS, scripts.get("object"), null, 0), () -> { getClass(o).emit.run(); cb.getfield(CLS, "parent", CLS); });
					}
					MethodInfo f = o.t.c().method(m.name());
					yield f == null ? null : invoke(f, f.m.isStatic ? null : o, c, false);
				}
				default -> null;
			};
			if (r == null) throw error(c.pos(), "'" + m.name() + "' does not exist in " + o.t);
			return r;
		}
		throw error(c.pos(), "this cannot be called");
	}

	private Node simple(Node o, String f, T ret) {
		ClassDesc d = T.desc(o.t.java());
		return new Node(ret, () -> { o.emit.run(); cb.invokevirtual(d, f, MethodTypeDesc.of(T.desc(ret.java()))); });
	}

	private Node getClass(Node o) {
		return new Node(new T(K.CLASS, o.t.c(), null, 0), () -> { o.emit.run(); adaptTop(o.t.java(), ZObject.class); cb.getfield(T.desc(ZObject.class), "zclass", CLS); });
	}

	private Node lineSpecial(int special, Call c) {
		if (self == null && !decorate) throw error(c.pos(), "a line special needs an actor");
		return new Node(T.INT, () -> {
			cb.loadConstant(special);
			if (self != null) cb.aload(0); else cb.aconst_null();
			for (int i = 0; i < 5; i++) {
				if (i >= c.args().size()) { cb.iconst_0(); continue; }
				Node a = expr(c.args().get(i));
				// Named scripts travel as negative numbers.
				if (a.t.text()) { a.emit.run(); cb.invokestatic(RT, "scriptName", MethodTypeDesc.of(CD_int, STR)); }
				else coerce(a, T.INT, c.pos()).emit.run();
			}
			cb.invokestatic(RT, "special", MethodTypeDesc.of(CD_int, CD_int, CD_Object, CD_int, CD_int, CD_int, CD_int, CD_int));
		});
	}

	private Node invoke(MethodInfo m, Node o, Call c, boolean exact) {
		if (m == null) throw error(c.pos(), "unknown function");
		boolean raw = rawMulti;
		rawMulti = false;
		List<Expr> args = c.args();
		int n = m.m.params.size();
		Node[] a = new Node[n];
		List<Node> rest = new ArrayList<>();
		int at = 0;
		for (Expr raw0 : args) {
			Expr e = raw0;
			// DECORATE reads arguments by the type of the parameter: a bare word is text.
			if (decorate && at < n && e != null) e = word(e, m.ptypes.get(at));
			int k = at++;
			if (e instanceof NamedArg na) {
				k = -1;
				for (int i = 0; i < n; i++) if (m.m.params.get(i).name().equals(na.name())) k = i;
				if (k < 0) throw error(c.pos(), m.m.name + " has no parameter '" + na.name() + "'");
				at = k + 1;
				e = na.value();
			}
			if (e == null) continue;
			if (k >= n) {
				if (!m.m.varargs) throw error(c.pos(), "too many arguments for " + m.m.name);
				Node v = expr(e);
				rest.add(n > 0 && m.ptypes.getLast().k() == K.LABEL ? coerce(v, T.LABEL, c.pos()) : v);
			} else if (m.params[k] == Ref.class) {
				a[k] = e instanceof NullLit ? new Node(T.OTHER, () -> cb.aconst_null()) : expr(e);
			} else a[k] = coerce(expr(e), m.ptypes.get(k), c.pos());
		}
		for (int i = 0; i < n; i++) if (a[i] == null) {
			Expr d = m.m.params.get(i).def();
			if (d == null) {
				if (decorate || m.m.params.get(i).out()) { T t = m.ptypes.get(i); a[i] = m.params[i] == Ref.class ? new Node(T.OTHER, () -> cb.aconst_null()) : new Node(t, () -> zero(t)); continue; }
				throw error(c.pos(), "argument '" + m.m.params.get(i).name() + "' of " + m.m.name + " is missing");
			}
			if (m.params[i] == Ref.class) { a[i] = new Node(T.OTHER, () -> cb.aconst_null()); continue; }
			Compiler k = new Compiler(scripts, m.owner);
			Node v = k.expr(d);
			a[i] = coerce(v.c != null ? constantNode(v.t, v.c) : expr(d), m.ptypes.get(i), c.pos());
		}
		String full = m.owner.displayName + "." + m.m.name;
		scripts.calls.computeIfAbsent(where, x -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(full);
		if (m.missing) scripts.missing.get(full).add(where);
		T result = m.returns.isEmpty() ? T.VOID : raw ? T.OTHER : m.returns.getFirst();
		return new Node(result, () -> {
			if (m.m.action) {
				o.emit.run();
				adaptTop(o.t.java(), Actor.class);
				if (action && isSelf(c)) cb.aload(1).aload(2);
				else if (isSelf(c) || exact) cb.aload(0).aconst_null();
				else cb.dup().aconst_null();
			} else if (!m.m.isStatic) {
				if (m.jstatic) { o.emit.run(); adaptTop(o.t.java(), m.owner.javaBase()); }
				else if (exact) cb.aload(0);
				else if (m.java != null) { o.emit.run(); adaptTop(o.t.java(), m.java.getDeclaringClass()); }
				else { o.emit.run(); cb.checkcast(m.jowner); }
			}
			List<Runnable> after = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				Node x = a[i];
				if (m.params[i] == Ref.class && x.t.k() != K.OTHER) {
					T want = m.ptypes.get(i);
					int s = cb.allocateLocal(TypeKind.REFERENCE);
					cb.new_(REF).dup();
					coerce(x, want, c.pos()).emit.run();
					box(want);
					cb.invokespecial(REF, "<init>", MethodTypeDesc.of(CD_void, CD_Object)).dup().astore(s);
					if (x.place != null) after.add(() -> {
						x.place.prepare();
						coerce(new Node(want, () -> { cb.aload(s).getfield(REF, "v", CD_Object); unbox(want); }), x.t, c.pos()).emit.run();
						x.place.store();
					});
				} else {
					x.emit.run();
					if (m.params[i] != Ref.class) toJava(m.ptypes.get(i), m.params[i]);
				}
			}
			if (m.m.varargs) {
				cb.loadConstant(rest.size()).anewarray(CD_Object);
				for (int i = 0; i < rest.size(); i++) {
					cb.dup().loadConstant(i);
					rest.get(i).emit.run();
					box(rest.get(i).t);
					cb.aastore();
				}
			}
			if (m.jstatic) cb.invokestatic(m.jowner, m.jname, m.desc());
			else if (exact) cb.invokespecial(cls.nativeClass != null ? T.desc(cls.nativeClass) : cls.parent.desc(), m.jname, m.desc());
			else cb.invokevirtual(m.jowner, m.jname, m.desc());
			if (m.returns.size() > 1) {
				if (!raw) { cb.iconst_0().aaload(); unbox(result); }
			} else if (result.k() == K.VOID && m.ret != void.class) { if (m.ret == double.class) cb.pop2(); else cb.pop(); }
			else if (m.ret != void.class) fromJava(m.ret, result);
			for (Runnable r : after) r.run();
		});
	}

	private static Expr word(Expr e, T t) {
		boolean text = t.text() || t.k() == K.CLASS || t.k() == K.COLOR;
		if (text && e instanceof Id i) e = new StrLit(i.name());
		else if (text && e instanceof IntLit i) e = new StrLit(i.v() == 0 && t.k() == K.CLASS ? "" : String.valueOf(i.v()));
		// Colors get a mark, because 0 means "default".
		if (t.k() == K.COLOR && e instanceof StrLit s) return new IntLit(s.v().equalsIgnoreCase("none") ? -1 : s.v().isEmpty() ? 0 : 1 << 24 | Rt.color(s.v()));
		return e;
	}

	private static boolean isSelf(Call c) { return c.target() instanceof Id || c.target() instanceof Member m && m.of() instanceof Id i && (i.name().equals("super") || i.name().equals("self")); }

	private Node listCall(Node o, String f, Call c) {
		T e = o.t.elem();
		List<Node> a = new ArrayList<>();
		for (Expr x : c.args()) a.add(expr(x));
		record F(MethodTypeDesc d, T ret, T... params) {}
		F x = switch (f) {
			case "size" -> new F(MethodTypeDesc.of(CD_int), T.INT);
			case "push" -> new F(MethodTypeDesc.of(CD_int, CD_Object), T.INT, e);
			case "pop" -> new F(MethodTypeDesc.of(ConstantDescs.CD_boolean), T.BOOL);
			case "find" -> new F(MethodTypeDesc.of(CD_int, CD_Object), T.INT, e);
			case "delete" -> { if (a.size() == 1) a.add(constantNode(T.INT, 1)); yield new F(MethodTypeDesc.of(CD_void, CD_int, CD_int), T.VOID, T.INT, T.INT); }
			case "insert" -> new F(MethodTypeDesc.of(CD_void, CD_int, CD_Object), T.VOID, T.INT, e);
			case "clear", "shrinktofit" -> new F(MethodTypeDesc.of(CD_void), T.VOID);
			case "resize" -> new F(MethodTypeDesc.of(CD_void, CD_int), T.VOID, T.INT);
			case "reserve" -> new F(MethodTypeDesc.of(CD_int, CD_int), T.INT, T.INT);
			case "copy", "move", "append" -> new F(MethodTypeDesc.of(CD_void, LIST), T.VOID, o.t);
			default -> throw error(c.pos(), "arrays have no function '" + f + "'");
		};
		return new Node(x.ret, () -> {
			o.emit.run();
			for (int i = 0; i < x.params.length; i++) {
				coerce(a.get(i), x.params[i], c.pos()).emit.run();
				if (x.d.parameterType(i).equals(CD_Object)) box(x.params[i]);
			}
			cb.invokevirtual(LIST, f, x.d);
		});
	}

	private static final Set<String> CHANGES = Set.of("replace", "truncate", "remove", "toupper", "tolower", "appendcharacter", "deletelastcharacter", "substitute", "stripleft", "stripright", "stripleftright", "appendformat");

	private Node textCall(Node o, String f, Call c) {
		List<Node> a = new ArrayList<>();
		for (Expr x : c.args()) a.add(expr(x));
		java.lang.reflect.Method m = null;
		for (java.lang.reflect.Method x : Text.class.getMethods()) if (x.getName().equalsIgnoreCase(f) && (x.getParameterCount() == a.size() + 1 || x.isVarArgs())) m = x;
		if (m == null) return null;
		java.lang.reflect.Method j = m;
		Class<?>[] p = j.getParameterTypes();
		Runnable body = () -> {
			int fixed = j.isVarArgs() ? p.length - 1 : p.length;
			for (int i = 1; i < fixed; i++) coerce(a.get(i - 1), javaToT(p[i]), c.pos()).emit.run();
			if (j.isVarArgs()) {
				cb.loadConstant(a.size() + 1 - fixed).anewarray(CD_Object);
				for (int i = fixed; i <= a.size(); i++) { cb.dup().loadConstant(i - fixed); a.get(i - 1).emit.run(); box(a.get(i - 1).t); cb.aastore(); }
			}
			cb.invokestatic(T.desc(Text.class), j.getName(), java.lang.invoke.MethodType.methodType(j.getReturnType(), p).describeConstable().orElseThrow());
		};
		if (CHANGES.contains(f)) return new Node(T.VOID, () -> { o.place.prepare(); o.emit.run(); body.run(); o.place.store(); });
		return new Node(javaToT(j.getReturnType()), () -> { o.emit.run(); body.run(); });
	}

	private static T javaToT(Class<?> c) { return c == int.class ? T.INT : c == boolean.class ? T.BOOL : c == double.class ? T.DOUBLE : c == String.class ? T.STRING : c == void.class ? T.VOID : c == ZList.class ? new T(K.LIST, null, T.STRING, 0) : T.OTHER; }

	/** Functions and casts that belong to the language. */
	private Node builtin(String n, Call c) {
		int pos = c.pos();
		List<Node> a = new ArrayList<>();
		for (Expr x : c.args()) a.add(x == null ? null : expr(x));
		switch (n) {
			case "int" -> { return coerce(a.getFirst(), T.INT, pos); }
			case "uint" -> { return coerce(coerce(a.getFirst(), T.INT, pos), T.UINT, pos); }
			case "double", "float" -> { return coerce(a.getFirst(), T.DOUBLE, pos); }
			case "bool" -> { return bool(a.getFirst()); }
			case "string" -> { return coerce(a.getFirst(), T.STRING, pos); }
			case "name" -> { return coerce(a.getFirst(), T.NAME, pos); }
			case "sound" -> { return coerce(a.getFirst(), T.SOUND, pos); }
			case "textureid" -> { return a.getFirst(); }
			case "spriteid" -> { return coerce(a.getFirst(), T.of(K.SPRITE), pos); }
			case "state" -> { return coerce(a.getFirst(), T.STATE, pos); }
			case "color" -> {
				if (a.size() == 1) return coerce(a.getFirst(), T.COLOR, pos);
				return new Node(T.COLOR, () -> {
					if (a.size() == 3) cb.iconst_0();
					for (Node x : a) coerce(x, T.INT, pos).emit.run();
					cb.invokestatic(RT, "color", MethodTypeDesc.of(CD_int, CD_int, CD_int, CD_int, CD_int));
				});
			}
			case "abs" -> {
				if (a.getFirst().t.k() == K.DOUBLE) return math("abs", T.DOUBLE, a, pos);
				return math("abs", T.INT, a, pos);
			}
			case "min", "max" -> {
				boolean d = false;
				for (Node x : a) d |= x.t.k() == K.DOUBLE;
				T t = d ? T.DOUBLE : T.INT;
				ClassDesc td = d ? CD_double : CD_int;
				return new Node(t, () -> {
					coerce(a.getFirst(), t, pos).emit.run();
					for (int i = 1; i < a.size(); i++) { coerce(a.get(i), t, pos).emit.run(); cb.invokestatic(T.desc(Math.class), n, MethodTypeDesc.of(td, td, td)); }
				});
			}
			case "clamp" -> {
				boolean d = false;
				for (Node x : a) d |= x.t.k() == K.DOUBLE;
				T t = d ? T.DOUBLE : T.INT;
				ClassDesc td = d ? CD_double : CD_int;
				return new Node(t, () -> { for (Node x : a) coerce(x, t, pos).emit.run(); cb.invokestatic(RT, "clamp", MethodTypeDesc.of(td, td, td, td)); });
			}
			case "sqrt", "floor", "ceil", "exp", "log10", "log", "sinh", "cosh", "tanh" -> { return math(n, T.DOUBLE, a, pos); }
			case "sin", "cos", "tan", "asin", "acos", "atan", "atan2", "vectorangle", "round" -> {
				ClassDesc[] p = new ClassDesc[a.size()];
				java.util.Arrays.fill(p, CD_double);
				return new Node(T.DOUBLE, () -> { for (Node x : a) coerce(x, T.DOUBLE, pos).emit.run(); cb.invokestatic(RT, n, MethodTypeDesc.of(CD_double, p)); });
			}
			case "getclass" -> { return getClass(self()); }
			case "getclassname" -> { Node g = getClass(self()); return new Node(T.NAME, () -> { g.emit.run(); cb.invokestatic(RT, "className", MethodTypeDesc.of(STR, CLS)); }); }
			case "getparentclass" -> { Node g = getClass(self()); return new Node(g.t, () -> { g.emit.run(); cb.getfield(CLS, "parent", CLS); }); }
			case "getdefaultbytype" -> {
				Node k = a.getFirst();
				ZClass of = k.t.k() == K.CLASS ? k.t.c() : k.c != null ? scripts.get((String) k.c) : scripts.get("actor");
				Node kk = coerce(k, new T(K.CLASS, of, null, 0), pos);
				T t = new T(K.OBJ, of, null, 0);
				return new Node(t, () -> { kk.emit.run(); cb.invokestatic(RT, "defaultsOf", MethodTypeDesc.of(T.desc(ZObject.class), CLS)); adaptTop(ZObject.class, t.java()); });
			}
			case "new" -> {
				Node k = a.getFirst();
				ZClass of = k.t.k() == K.CLASS ? k.t.c() : k.c != null ? scripts.get((String) k.c) : scripts.get("object");
				Node kk = coerce(k, new T(K.CLASS, of, null, 0), pos);
				T t = new T(K.OBJ, of, null, 0);
				return new Node(t, () -> { kk.emit.run(); cb.invokestatic(RT, "create", MethodTypeDesc.of(T.desc(ZObject.class), CLS)); adaptTop(ZObject.class, t.java()); });
			}
			default -> { }
		}
		ZClass k = scripts.find(n);
		if (k != null && a.size() == 1) {
			// Weapon(x): the object if it has that class, else null.
			Node v = a.getFirst();
			if (v.t.k() == K.NULL) return v;
			T t = new T(k.struct ? K.STRUCT : K.OBJ, k, null, 0);
			Node want = classNode(k, new T(K.CLASS, k, null, 0));
			return new Node(t, () -> {
				v.emit.run();
				if (!k.struct) { want.emit.run(); cb.invokestatic(RT, "cast", MethodTypeDesc.of(CD_Object, CD_Object, CLS)); }
				if (t.java() != Object.class) cb.checkcast(T.desc(t.java()));
			});
		}
		return null;
	}

	private Node math(String f, T t, List<Node> a, int pos) {
		ClassDesc td = T.desc(t.java());
		Node x = coerce(a.getFirst(), t, pos);
		return new Node(t, () -> { x.emit.run(); cb.invokestatic(T.desc(Math.class), f, MethodTypeDesc.of(td, td)); });
	}
}

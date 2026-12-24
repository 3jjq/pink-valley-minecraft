package pinkvalley.script;

import java.util.ArrayList;
import java.util.List;

/** Syntax tree. Names are lower case, because ZScript ignores case. */
public final class Ast {
	private Ast() {}

	/** "int", "class&lt;actor&gt;", "array&lt;int&gt;", ... with array sizes. */
	public record Type(String name, Type inner, Type inner2, List<Expr> sizes) {
		public static Type of(String n) { return new Type(n, null, null, List.of()); }
		@Override public String toString() { return name + (inner == null ? "" : "<" + inner + (inner2 == null ? "" : "," + inner2) + ">") + (sizes.isEmpty() ? "" : "[" + sizes.size() + "]"); }
	}

	public sealed interface Expr {}
	public record IntLit(int v) implements Expr {}
	public record FloatLit(double v) implements Expr {}
	public record StrLit(String v) implements Expr {}
	public record NameLit(String v) implements Expr {}
	public record BoolLit(boolean v) implements Expr {}
	public record NullLit() implements Expr {}
	public record Id(String name, int pos) implements Expr {}
	public record Member(Expr of, String name, int pos) implements Expr {}
	public record Index(Expr of, Expr index, int pos) implements Expr {}
	public record Call(Expr target, List<Expr> args, int pos) implements Expr {}
	public record NamedArg(String name, Expr value) implements Expr {}
	public record ClassCast(Type type, Expr value, int pos) implements Expr {}
	public record Unary(String op, Expr of, int pos) implements Expr {}
	public record PostInc(String op, Expr of, int pos) implements Expr {}
	public record Binary(String op, Expr a, Expr b, int pos) implements Expr {}
	public record Assign(String op, Expr to, Expr value, int pos) implements Expr {}
	public record Cond(Expr c, Expr a, Expr b, int pos) implements Expr {}
	public record Vec(List<Expr> parts, int pos) implements Expr {}
	/** random[rng](a, b), frandom, random2, ... */
	public record Random(String fn, String rng, List<Expr> args, int pos) implements Expr {}

	public sealed interface Stmt {}
	public record Block(List<Stmt> body) implements Stmt {}
	public record ExprStmt(Expr e, int pos) implements Stmt {}
	public record Local(Type type, String name, Expr init, List<Expr> list, int pos) implements Stmt {}
	public record LocalConst(String name, Expr value) implements Stmt {}
	public record LocalArray(Type type, String name, List<Expr> values) implements Stmt {}
	public record If(Expr c, Stmt a, Stmt b) implements Stmt {}
	public record While(Expr c, Stmt body, boolean until) implements Stmt {}
	public record DoWhile(Stmt body, Expr c, boolean until) implements Stmt {}
	public record For(Stmt init, Expr c, List<Expr> step, Stmt body) implements Stmt {}
	public record ForEach(String var, String var2, Expr of, Stmt body, int pos) implements Stmt {}
	public record Switch(Expr of, List<Stmt> body, int pos) implements Stmt {}
	/** Null value = default label. */
	public record Case(Expr value) implements Stmt {}
	public record Break() implements Stmt {}
	public record Continue() implements Stmt {}
	public record Return(List<Expr> values, int pos) implements Stmt {}
	/** [a, b] = call. With declare set the targets are new variables. */
	public record MultiAssign(List<Expr> to, Expr from, boolean declare, int pos) implements Stmt {}

	public record Param(Type type, String name, Expr def, boolean out) {}

	public static final class Method {
		public String name, file;
		public int pos;
		public List<Type> returns = new ArrayList<>();
		public List<Param> params = new ArrayList<>();
		public boolean isStatic, isNative, action, virtual, override, isAbstract, varargs;
		public Block body;
	}

	public record Field(Type type, String name, boolean isNative, boolean meta, boolean isStatic, int pos) {}
	public record Prop(String name, List<Expr> values, int pos, Lexer lexer) {}
	/** One entry of a States block. */
	public sealed interface StateItem {}
	public record Label(String name) implements StateItem {}
	/** goto X+n, loop, stop, wait, fail. */
	public record Flow(String kind, String target, int offset, int pos) implements StateItem {}
	public record Frames(String sprite, String frames, int tics, int ticsMax, boolean bright, boolean fast, boolean slow, boolean noDelay, boolean canRaise,
		int offX, int offY, List<String> lights, Block action, int pos) implements StateItem {}

	public static final class ClassDef {
		public String name, displayName, parent, replaces, file;
		public boolean isStruct, extend, mixin, isNative, isAbstract, decorate;
		public int edNum = -1, pos;
		public final List<Field> fields = new ArrayList<>();
		public final List<Method> methods = new ArrayList<>();
		public final List<Prop> defaults = new ArrayList<>();
		public final List<StateItem> states = new ArrayList<>();
		public final List<String> mixins = new ArrayList<>();
		/** property name: fields. */
		public final List<Prop> properties = new ArrayList<>();
		/** flag name, field, bit. */
		public final List<Prop> flagDefs = new ArrayList<>();
		public final List<LocalConst> constants = new ArrayList<>();
		public final List<LocalArray> arrays = new ArrayList<>();
		public Lexer lexer;
	}

	public record Unit(List<ClassDef> classes, List<LocalConst> constants, List<String> includes) {}
}

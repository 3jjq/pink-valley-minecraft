package pinkvalley.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import pinkvalley.loader.LoadException;
import pinkvalley.script.Ast.*;
import pinkvalley.script.Lexer.Kind;
import pinkvalley.script.Lexer.Token;

/** Parses ZScript and DECORATE into the same tree. */
public final class Parser {
	private static final Set<String> MODIFIERS = Set.of("native", "static", "private", "protected", "latent", "final", "meta", "action", "deprecated", "internal",
		"readonly", "virtual", "override", "abstract", "virtualscope", "play", "ui", "clearscope", "vararg", "version", "transient", "unsafe", "sealed");
	private static final String[][] LEVELS = {{"||"}, {"&&"}, {"==", "!=", "~=="}, {"<", ">", "<=", ">=", "<>=", "is"}, {".."}, {"|"}, {"^"}, {"&"}, {"<<", ">>", ">>>"}, {"+", "-"}, {"*", "/", "%", "cross", "dot"}, {"**"}};
	private static final Set<String> ASSIGN = Set.of("=", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<=", ">>=", ">>>=");
	private static final Set<String> RANDOM = Set.of("random", "frandom", "random2", "crandom", "cfrandom", "randompick", "frandompick");

	private final Lexer lx;
	private final boolean decorate;
	private final List<ClassDef> classes = new ArrayList<>();
	private final List<LocalConst> constants = new ArrayList<>();
	private final List<String> includes = new ArrayList<>();

	private Parser(String file, String src, boolean decorate) {
		lx = new Lexer(file, src);
		this.decorate = decorate;
	}

	public static Unit zscript(String file, String src) {
		Parser p = new Parser(file, src, false);
		p.topLevel();
		return new Unit(p.classes, p.constants, p.includes);
	}

	public static Unit decorate(String file, String src) {
		Parser p = new Parser(file, src, true);
		p.decorateTop();
		return new Unit(p.classes, p.constants, p.includes);
	}

	// ---- helpers ----

	private boolean isOp(String s) { return lx.peek().op(s); }
	private boolean isWord(String s) { return lx.peek().word(s); }

	private boolean op(String s) {
		if (!isOp(s)) return false;
		lx.next();
		return true;
	}

	private boolean word(String s) {
		if (!isWord(s)) return false;
		lx.next();
		return true;
	}

	private void need(String s) {
		// "a<b>>" ends two templates at once.
		if (s.equals(">") && isOp(">>")) {
			lx.at = lx.peek().start + 1;
			return;
		}
		if (!op(s)) throw lx.error("expected '" + s + "' but found " + lx.peek());
	}

	private String ident() {
		Token t = lx.next();
		if (t.kind != Kind.IDENT) throw lx.error("expected a name but found " + t);
		return t.text;
	}

	private String display() {
		Token t = lx.peek();
		ident();
		return lx.src.substring(t.start, t.end);
	}

	// ---- ZScript declarations ----

	private void topLevel() {
		while (lx.peek().kind != Kind.END) {
			if (op(";")) continue;
			if (op("#")) {
				ident();
				Token t = lx.next();
				includes.add(t.text);
				continue;
			}
			String w = lx.peek().kind == Kind.IDENT ? lx.peek().text : "";
			switch (w) {
				case "version" -> { lx.next(); lx.next(); }
				case "const" -> constants.add(constant());
				case "enum" -> enumeration(constants);
				case "class", "struct", "extend", "mixin" -> classDef(null);
				default -> throw lx.error("unexpected " + lx.peek());
			}
		}
	}

	private LocalConst constant() {
		lx.next();
		String n = ident();
		need("=");
		LocalConst c = new LocalConst(n, expr());
		need(";");
		return c;
	}

	private void enumeration(List<LocalConst> out) {
		lx.next();
		String name = lx.peek().kind == Kind.IDENT ? ident() : null;
		if (op(":")) ident();
		need("{");
		String last = null;
		while (!op("}")) {
			String n = ident();
			Expr v = op("=") ? expr() : last == null ? new IntLit(0) : new Binary("+", new Id(last, 0), new IntLit(1), 0);
			out.add(new LocalConst(n, v));
			last = n;
			if (!op(",") && !isOp("}")) throw lx.error("expected ',' in enum but found " + lx.peek());
		}
		op(";");
		if (name != null) enums.add(name);
	}

	/** Names of all enums seen so far; as types they are plain integers. */
	public static final Set<String> enums = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private void classDef(ClassDef outer) {
		ClassDef c = new ClassDef();
		c.lexer = lx;
		c.file = lx.file;
		c.pos = lx.peek().start;
		if (word("extend")) c.extend = true;
		if (word("mixin")) c.mixin = true;
		c.isStruct = isWord("struct");
		lx.next();
		c.displayName = display();
		c.name = c.displayName.toLowerCase(Locale.ROOT);
		if (op(":")) c.parent = ident();
		while (!isOp("{")) {
			String m = ident();
			switch (m) {
				case "replaces" -> c.replaces = ident();
				case "native" -> c.isNative = true;
				case "abstract" -> c.isAbstract = true;
				case "version", "sealed", "unsafe" -> parens();
				case "play", "ui", "clearscope", "final" -> { }
				default -> throw lx.error("unknown class modifier '" + m + "'");
			}
		}
		need("{");
		while (!op("}")) member(c);
		op(";");
		classes.add(c);
	}

	private void parens() {
		need("(");
		for (int d = 1; d > 0;) {
			Token t = lx.next();
			if (t.kind == Kind.END) throw lx.error("missing ')'");
			if (t.op("(")) d++;
			if (t.op(")")) d--;
		}
	}

	private void member(ClassDef c) {
		if (op(";")) return;
		String w = lx.peek().kind == Kind.IDENT ? lx.peek().text : "";
		switch (w) {
			case "default" -> {
				lx.next();
				need("{");
				while (!op("}")) if (!op(";")) defaultEntry(c);
				return;
			}
			case "states" -> { lx.next(); states(c); return; }
			case "const" -> { c.constants.add(constant()); return; }
			case "enum" -> { enumeration(c.constants); return; }
			case "struct", "class" -> {
				if (w.equals("struct") || !lx.peek2().op("<") && lx.peek2().kind == Kind.IDENT && isClassHeader()) { classDef(c); return; }
			}
			case "mixin" -> { lx.next(); c.mixins.add(ident()); need(";"); return; }
			case "property" -> {
				lx.next();
				int pos = lx.peek().start;
				String n = ident();
				need(":");
				List<Expr> f = new ArrayList<>();
				do f.add(new Id(ident(), pos)); while (op(","));
				need(";");
				c.properties.add(new Prop(n, f, pos, lx));
				return;
			}
			case "flagdef" -> {
				lx.next();
				int pos = lx.peek().start;
				String n = ident();
				need(":");
				String f = ident();
				need(",");
				Expr bit = expr();
				need(";");
				c.flagDefs.add(new Prop(n, List.of(new Id(f, pos), bit), pos, lx));
				return;
			}
			default -> { }
		}
		Method m = new Method();
		m.pos = lx.peek().start;
		m.file = lx.file;
		boolean meta = false;
		while (lx.peek().kind == Kind.IDENT && MODIFIERS.contains(lx.peek().text)) {
			String k = lx.next().text;
			switch (k) {
				case "native" -> m.isNative = true;
				case "static" -> m.isStatic = true;
				case "meta" -> meta = true;
				case "action" -> m.action = true;
				case "virtual" -> m.virtual = true;
				case "override" -> m.override = true;
				case "abstract" -> m.isAbstract = true;
				case "vararg" -> m.varargs = true;
				default -> { }
			}
			if (isOp("(")) parens();
		}
		if (m.isStatic && word("const")) {
			Type t = type();
			String n;
			if (op("[")) { need("]"); n = ident(); }
			else { n = ident(); need("["); need("]"); }
			need("=");
			c.arrays.add(new LocalArray(t, n, braces()));
			need(";");
			return;
		}
		do m.returns.add(type()); while (op(","));
		int pos = lx.peek().start;
		String name = ident();
		if (op("(")) {
			m.name = name;
			params(m);
			word("const");
			if (isOp("{")) m.body = block();
			else need(";");
			c.methods.add(m);
			return;
		}
		Type base = m.returns.getFirst();
		while (true) {
			c.fields.add(new Field(sized(base), name, m.isNative, meta, m.isStatic, pos));
			if (!op(",")) break;
			pos = lx.peek().start;
			name = ident();
		}
		need(";");
	}

	private boolean isClassHeader() {
		int save = lx.at;
		lx.next();
		lx.next();
		boolean r = isOp("{") || isOp(":");
		lx.at = save;
		return r;
	}

	/** Array brackets after a name. */
	private Type sized(Type t) {
		if (!isOp("[")) return t;
		List<Expr> s = new ArrayList<>(t.sizes());
		while (op("[")) {
			s.add(isOp("]") ? null : expr());
			need("]");
		}
		return new Type(t.name(), t.inner(), t.inner2(), s);
	}

	private Type type() {
		op("@");
		Token t = lx.peek();
		String n = ident();
		Type r;
		switch (n) {
			case "class", "readonly" -> {
				Type in = null;
				if (op("<")) { in = type(); need(">"); }
				r = n.equals("readonly") && in != null ? in : new Type(n, in, null, List.of());
			}
			case "array", "mapiterator", "map" -> {
				need("<");
				Type a = type(), b = null;
				if (op(",")) b = type();
				need(">");
				r = new Type(n, a, b, List.of());
			}
			case "function" -> {
				need("<");
				for (int d = 1; d > 0;) {
					Token q = lx.next();
					if (q.op("<")) d++;
					if (q.op(">")) d--;
				}
				r = Type.of(n);
			}
			default -> {
				while (isOp(".")) { lx.next(); n = ident(); }
				r = Type.of(n);
			}
		}
		return sized(r);
	}

	private void params(Method m) {
		if (op(")")) return;
		if (isWord("void") && lx.peek2().op(")")) { lx.next(); lx.next(); return; }
		do {
			if (op("...")) { m.varargs = true; break; }
			boolean out = false;
			while (isWord("out") || isWord("in") || isWord("ref") || isWord("optional")) out |= !lx.next().text.equals("in");
			Type t = type();
			String n = lx.peek().kind == Kind.IDENT ? ident() : "_" + m.params.size();
			t = sized(t);
			Expr d = op("=") ? expr() : null;
			m.params.add(new Param(t, n, d, out));
		} while (op(","));
		need(")");
	}

	private List<Expr> braces() {
		need("{");
		List<Expr> v = new ArrayList<>();
		while (!op("}")) {
			v.add(expr());
			if (!op(",") && !isOp("}")) throw lx.error("expected ',' but found " + lx.peek());
		}
		return v;
	}

	// ---- properties and flags ----

	private void defaultEntry(ClassDef c) {
		int pos = lx.peek().start;
		if (isOp("+") || isOp("-")) {
			String sign = lx.next().text;
			c.defaults.add(new Prop(sign + dotted(), List.of(), pos, lx));
			op(";");
			return;
		}
		String n = dotted();
		List<Expr> v = new ArrayList<>();
		if (decorate) {
			// Values belong to the property as long as they stay on its line or follow a comma.
			boolean comma = true;
			while (true) {
				Token t = lx.peek();
				if (t.newLine && !(comma && !v.isEmpty()) || t.kind == Kind.END || t.op("}") || t.op("+") || t.op(";")) break;
				if (t.op("-") && (lx.peek2().kind == Kind.IDENT || lx.peek2().start != t.end)) break;
				if (t.kind == Kind.IDENT && !comma) break;
				if (n.equals("damage") && t.op("(")) v.add(new Unary("formula", unary(), t.start));
				else if (t.kind == Kind.IDENT) { v.add(new StrLit(dotted())); }
				else v.add(unary());
				comma = op(",");
			}
			op(";");
		} else {
			if (!isOp(";") && !isOp("}")) do v.add(isWord("none") ? word() : expr()); while (op(",") || lx.peek().kind == Kind.STRING || lx.peek().kind == Kind.FLOAT || lx.peek().kind == Kind.INT);
			if (!isOp("}")) need(";");
		}
		c.defaults.add(new Prop(n, v, pos, lx));
	}

	private Expr word() { return new StrLit(ident()); }

	private String dotted() {
		StringBuilder b = new StringBuilder(ident());
		while (isOp(".")) {
			lx.next();
			b.append('.').append(ident());
		}
		return b.toString();
	}

	// ---- DECORATE ----

	private void decorateTop() {
		while (lx.peek().kind != Kind.END) {
			if (op(";")) continue;
			if (op("#")) {
				ident();
				includes.add(lx.next().text);
				continue;
			}
			if (isWord("const")) {
				lx.next();
				ident();
				String n = ident();
				need("=");
				constants.add(new LocalConst(n, expr()));
				need(";");
				continue;
			}
			if (isWord("enum")) { enumeration(constants); continue; }
			if (!isWord("actor")) throw lx.error("unexpected " + lx.peek());
			ClassDef c = new ClassDef();
			c.lexer = lx;
			c.file = lx.file;
			c.decorate = true;
			c.pos = lx.next().start;
			c.displayName = lx.raw(":{");
			c.name = c.displayName.toLowerCase(Locale.ROOT);
			c.parent = op(":") ? lx.raw(":{").toLowerCase(Locale.ROOT) : "actor";
			while (!isOp("{")) {
				if (word("replaces")) c.replaces = lx.raw("{").toLowerCase(Locale.ROOT);
				else if (word("native")) c.isNative = true;
				else if (lx.peek().kind == Kind.INT) c.edNum = (int) lx.next().number;
				else throw lx.error("unexpected " + lx.peek() + " in the header of " + c.displayName);
			}
			need("{");
			while (!op("}")) {
				if (op(";")) continue;
				if (lx.peek().kind == Kind.END) throw lx.error("missing '}' for " + c.displayName);
				if (isWord("states")) { lx.next(); states(c); }
				else if (isWord("var")) {
					lx.next();
					int pos = lx.peek().start;
					Type t = type();
					String n = ident();
					c.fields.add(new Field(sized(t), n, false, false, false, pos));
					need(";");
				} else if (isWord("const")) {
					lx.next();
					ident();
					String n = ident();
					need("=");
					c.constants.add(new LocalConst(n, expr()));
					need(";");
				} else defaultEntry(c);
			}
			classes.add(c);
		}
	}

	// ---- states ----

	private void states(ClassDef c) {
		if (isOp("(")) parens();
		need("{");
		while (true) {
			Token t = lx.peek();
			if (t.op("}")) { lx.next(); return; }
			if (t.op(";")) { lx.next(); continue; }
			if (t.kind == Kind.END) throw lx.error("missing '}' after the states of " + c.displayName);
			int pos = t.start;
			if (t.kind == Kind.IDENT) {
				// Labels may contain dots: "Death.Fire:".
				int save = lx.at;
				String l = dotted();
				if (isOp(":") ) {
					lx.next();
					c.states.add(new Label(l));
					continue;
				}
				lx.at = save;
				switch (t.text) {
					case "loop", "stop", "wait", "fail" -> {
						lx.next();
						c.states.add(new Flow(t.text, null, 0, pos));
						op(";");
						continue;
					}
					case "goto" -> {
						lx.next();
						StringBuilder b = new StringBuilder(ident());
						while (isOp(".") || isOp("::")) b.append(lx.next().text).append(ident());
						int off = 0;
						if (op("+")) off = (int) lx.next().number;
						c.states.add(new Flow("goto", b.toString(), off, pos));
						op(";");
						continue;
					}
					default -> { }
				}
			}
			if (t.kind == Kind.INT) {
				// Labels may start with a digit: "5AGES:".
				int save = lx.at;
				String l = lx.raw(";{}");
				if (l.endsWith(":")) {
					c.states.add(new Label(l.substring(0, l.length() - 1).toLowerCase(Locale.ROOT)));
					continue;
				}
				lx.at = save;
			}
			frames(c, pos);
		}
	}

	private void frames(ClassDef c, int pos) {
		String sprite = lx.raw(";{}").toUpperCase(Locale.ROOT);
		if (sprite.length() != 4) throw lx.error("sprite name '" + sprite + "' in " + c.displayName + " must have 4 letters");
		String frames = lx.raw(";{}").toUpperCase(Locale.ROOT);
		int tics, max = -1;
		if (word("random")) {
			need("(");
			tics = signed();
			need(",");
			max = signed();
			need(")");
		} else tics = signed();
		boolean bright = false, fast = false, slow = false, noDelay = false, raise = false;
		int ox = 0, oy = 0;
		List<String> lights = new ArrayList<>();
		Block action = null;
		while (true) {
			Token t = lx.peek();
			if (decorate && t.newLine && !t.op("{")) break;
			if (t.word("bright")) { bright = true; lx.next(); }
			else if (t.word("fast")) { fast = true; lx.next(); }
			else if (t.word("slow")) { slow = true; lx.next(); }
			else if (t.word("nodelay")) { noDelay = true; lx.next(); }
			else if (t.word("canraise")) { raise = true; lx.next(); }
			else if (t.word("offset")) {
				lx.next();
				need("(");
				ox = signed();
				need(",");
				oy = signed();
				need(")");
			} else if (t.word("light")) {
				lx.next();
				need("(");
				do lights.add(lx.next().text); while (op(","));
				need(")");
			} else if (t.op("{")) { action = block(); break; }
			else if (t.op(";")) { lx.next(); break; }
			else if (t.op("}")) break;
			else {
				int p = t.start;
				Expr e = decorateCallOrExpr();
				action = new Block(List.of(new Return(List.of(e), p)));
				if (!decorate) {
					// The original leaves out the semicolon before a line break in a few places.
					if (!op(";") && !isOp("}") && !lx.peek().newLine) throw lx.error("expected ';' but found " + lx.peek());
				} else op(";");
				break;
			}
		}
		c.states.add(new Frames(sprite, frames, tics, max, bright, fast, slow, noDelay, raise, ox, oy, lights, action, pos));
	}

	private Expr decorateCallOrExpr() {
		int p = lx.peek().start;
		Expr e = expr();
		return e instanceof Id i ? new Call(i, List.of(), p) : e;
	}

	private int signed() {
		boolean neg = op("-");
		Token t = lx.next();
		if (t.kind != Kind.INT && t.kind != Kind.FLOAT) throw lx.error("expected a number but found " + t);
		int v = t.kind == Kind.INT ? (int) t.number : (int) t.real;
		return neg ? -v : v;
	}

	// ---- statements ----

	private Block block() {
		need("{");
		List<Stmt> b = new ArrayList<>();
		while (!op("}")) {
			if (lx.peek().kind == Kind.END) throw lx.error("missing '}'");
			statement(b);
		}
		return new Block(b);
	}

	private Stmt single() {
		List<Stmt> b = new ArrayList<>();
		statement(b);
		return b.size() == 1 ? b.getFirst() : new Block(b);
	}

	private void statement(List<Stmt> out) {
		if (op(";")) return;
		Token t = lx.peek();
		int pos = t.start;
		if (t.op("{")) { out.add(block()); return; }
		if (t.op("[")) { multi(out, false); return; }
		if (t.kind == Kind.IDENT) switch (t.text) {
			case "if" -> {
				lx.next();
				need("(");
				Expr c = expr();
				need(")");
				Stmt a = single();
				out.add(new If(c, a, word("else") ? single() : null));
				return;
			}
			case "while", "until" -> {
				lx.next();
				need("(");
				Expr c = expr();
				need(")");
				out.add(new While(c, single(), t.text.equals("until")));
				return;
			}
			case "do" -> {
				lx.next();
				Stmt b = single();
				String k = ident();
				need("(");
				Expr c = expr();
				need(")");
				op(";");
				out.add(new DoWhile(b, c, k.equals("until")));
				return;
			}
			case "for" -> {
				lx.next();
				need("(");
				List<Stmt> init = new ArrayList<>();
				if (!op(";")) statement(init);
				Expr c = isOp(";") ? null : expr();
				need(";");
				List<Expr> step = new ArrayList<>();
				if (!isOp(")")) do step.add(expr()); while (op(","));
				need(")");
				out.add(new For(new Block(init), c, step, single()));
				return;
			}
			case "foreach" -> {
				lx.next();
				need("(");
				String a = ident(), b = op(",") ? ident() : null;
				need(":");
				Expr of = expr();
				need(")");
				out.add(new ForEach(a, b, of, single(), pos));
				return;
			}
			case "switch" -> {
				lx.next();
				need("(");
				Expr of = expr();
				need(")");
				out.add(new Switch(of, block().body(), pos));
				return;
			}
			case "case" -> { lx.next(); Expr v = expr(); need(":"); out.add(new Case(v)); return; }
			case "default" -> {
				if (lx.peek2().op(":")) { lx.next(); lx.next(); out.add(new Case(null)); return; }
			}
			case "break" -> { lx.next(); end(); out.add(new Break()); return; }
			case "continue" -> { lx.next(); end(); out.add(new Continue()); return; }
			case "return" -> {
				lx.next();
				List<Expr> v = new ArrayList<>();
				if (!isOp(";") && !isOp("}")) do v.add(decorate ? decorateCallOrExpr() : expr()); while (op(","));
				end();
				out.add(new Return(v, pos));
				return;
			}
			case "const" -> { out.add(constant()); return; }
			case "static" -> {
				lx.next();
				if (!word("const")) throw lx.error("expected 'const'");
				Type ty = type();
				String n = ident();
				if (op("[")) { if (!isOp("]")) expr(); need("]"); }
				need("=");
				out.add(new LocalArray(ty, n, braces()));
				need(";");
				return;
			}
			case "let" -> {
				if (lx.peek2().op("[")) { lx.next(); multi(out, true); return; }
			}
			default -> { }
		}
		if (declaration()) {
			Type ty = type();
			do {
				int p = lx.peek().start;
				String n = ident();
				Type full = sized(ty);
				Expr init = null;
				List<Expr> list = null;
				if (op("=")) {
					if (isOp("{")) list = braces();
					else init = expr();
				}
				out.add(new Local(full, n, init, list, p));
			} while (op(","));
			end();
			return;
		}
		Expr e = expr();
		// A bare function name is a call: the DECORATE style "A_Chase;" is also accepted inside ZScript blocks.
		if (e instanceof Id i) e = new Call(i, List.of(), i.pos());
		out.add(new ExprStmt(e, pos));
		if (isOp(",")) while (op(",")) out.add(new ExprStmt(expr(), pos));
		end();
	}

	private void end() {
		if (op(";") || isOp("}")) return;
		if (lx.peek().newLine && decorate) return;
		throw lx.error("expected ';' but found " + lx.peek());
	}

	private void multi(List<Stmt> out, boolean declare) {
		int pos = lx.peek().start;
		need("[");
		List<Expr> to = new ArrayList<>();
		do to.add(expr()); while (op(","));
		need("]");
		need("=");
		out.add(new MultiAssign(to, expr(), declare, pos));
		need(";");
	}

	/** Looks ahead: "Type name" starts a declaration. */
	private boolean declaration() {
		Token t = lx.peek();
		if (t.op("@")) return true;
		if (t.kind != Kind.IDENT || t.text.equals("is") || t.text.equals("super")) return false;
		int save = lx.at;
		try {
			lx.next();
			if (Set.of("class", "readonly", "array", "map", "mapiterator").contains(t.text) && isOp("<")) {
				lx.next();
				for (int d = 1; d > 0;) {
					Token q = lx.next();
					if (q.kind == Kind.END || q.op(";") || q.op("(")) return false;
					if (q.op("<")) d++;
					if (q.op(">")) d--;
					if (q.op(">>")) d -= 2;
				}
			} else {
				while (isOp(".") && lx.peek2().kind == Kind.IDENT) { lx.next(); lx.next(); }
				if (op("[")) {
					if (!isOp("]")) {
						if (lx.peek().kind != Kind.INT && lx.peek().kind != Kind.IDENT) return false;
						lx.next();
					}
					if (!op("]")) return false;
				}
			}
			Token n = lx.peek();
			if (n.kind != Kind.IDENT || Set.of("is", "cross", "dot").contains(n.text)) return false;
			Token a = lx.peek2();
			return a.op("=") || a.op(";") || a.op(",") || a.op("[") || a.op(":");
		} finally {
			lx.at = save;
		}
	}

	// ---- expressions ----

	private Expr expr() {
		Expr a = ternary();
		Token t = lx.peek();
		if (t.kind == Kind.OP && ASSIGN.contains(t.text)) {
			lx.next();
			return new Assign(t.text, a, expr(), t.start);
		}
		return a;
	}

	private Expr ternary() {
		Expr c = binary(0);
		int p = lx.peek().start;
		if (!op("?")) return c;
		Expr a = expr();
		need(":");
		return new Cond(c, a, expr(), p);
	}

	private Expr binary(int level) {
		if (level == LEVELS.length) return unary();
		Expr a = binary(level + 1);
		while (true) {
			Token t = lx.peek();
			String found = null;
			if (t.kind == Kind.OP || t.kind == Kind.IDENT) for (String o : LEVELS[level]) if (t.text.equals(o)) found = o;
			if (found == null || decorate && t.newLine && t.kind == Kind.IDENT) return a;
			lx.next();
			a = new Binary(found, a, binary(level + 1), t.start);
		}
	}

	private Expr unary() {
		Token t = lx.peek();
		if (t.kind == Kind.OP) switch (t.text) {
			case "-", "+", "!", "~", "++", "--" -> {
				lx.next();
				Expr e = unary();
				if (t.text.equals("-") && e instanceof IntLit i) return new IntLit(-i.v());
				if (t.text.equals("-") && e instanceof FloatLit f) return new FloatLit(-f.v());
				return t.text.equals("+") ? e : new Unary(t.text, e, t.start);
			}
			default -> { }
		}
		if (t.kind == Kind.IDENT && (t.text.equals("sizeof") || t.text.equals("alignof"))) {
			lx.next();
			return new Unary(t.text, unary(), t.start);
		}
		return postfix(primary());
	}

	private Expr postfix(Expr e) {
		while (true) {
			Token t = lx.peek();
			if (t.kind != Kind.OP) return e;
			switch (t.text) {
				case "." -> {
					lx.next();
					e = new Member(e, ident(), t.start);
				}
				case "[" -> {
					lx.next();
					if (e instanceof Id i && RANDOM.contains(i.name())) {
						String rng = ident();
						need("]");
						need("(");
						e = new Random(i.name(), rng, args(), t.start);
					} else {
						Expr x = expr();
						need("]");
						e = new Index(e, x, t.start);
					}
				}
				case "(" -> {
					lx.next();
					List<Expr> a = args();
					e = e instanceof Id i && RANDOM.contains(i.name()) ? new Random(i.name(), "", a, t.start) : new Call(e, a, t.start);
				}
				case "++", "--" -> {
					if (decorate && t.newLine) return e;
					lx.next();
					e = new PostInc(t.text, e, t.start);
				}
				default -> { return e; }
			}
		}
	}

	private List<Expr> args() {
		List<Expr> a = new ArrayList<>();
		if (op(")")) return a;
		do {
			// Skipped arguments "f(1,,2)" use the default value.
			if (isOp(",") || isOp(")")) { a.add(null); continue; }
			if (lx.peek().kind == Kind.IDENT && lx.peek2().op(":")) {
				String n = ident();
				lx.next();
				a.add(new NamedArg(n, expr()));
			} else a.add(expr());
		} while (op(","));
		need(")");
		return a;
	}

	private Expr primary() {
		Token t = lx.next();
		switch (t.kind) {
			case INT -> { return new IntLit((int) t.number); }
			case FLOAT -> { return new FloatLit(t.real); }
			case STRING -> {
				StringBuilder b = new StringBuilder(t.text);
				while (lx.peek().kind == Kind.STRING && !(decorate && lx.peek().newLine)) b.append(lx.next().text);
				return new StrLit(b.toString());
			}
			case NAME -> { return new NameLit(t.text); }
			case IDENT -> {
				switch (t.text) {
					case "true" -> { return new BoolLit(true); }
					case "false" -> { return new BoolLit(false); }
					case "null" -> { return new NullLit(); }
					case "class" -> {
						if (isOp("<")) {
							lx.next();
							Type in = type();
							need(">");
							need("(");
							Expr v = expr();
							need(")");
							return new ClassCast(in, v, t.start);
						}
					}
					default -> { }
				}
				return new Id(t.text, t.start);
			}
			case OP -> {
				if (t.text.equals("(")) {
					if (isWord("class") && lx.peek2().op("<")) {
						// C style: (class<Actor>)(value)
						Type c = type();
						need(")");
						need("(");
						Expr v = expr();
						need(")");
						return new ClassCast(c.inner(), v, t.start);
					}
					Expr e = expr();
					if (isOp(",")) {
						List<Expr> p = new ArrayList<>(List.of(e));
						while (op(",")) p.add(expr());
						need(")");
						return new Vec(p, t.start);
					}
					need(")");
					return e;
				}
			}
			default -> { }
		}
		lx.at = t.start;
		throw lx.error("unexpected " + t);
	}

	/** Position for messages from later stages. */
	public static LoadException error(Lexer lx, int pos, String m) {
		return new LoadException(lx.file + " line " + lx.line(pos) + ": " + m);
	}
}

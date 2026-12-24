package pinkvalley.script;

import pinkvalley.loader.LoadException;

/** Lexer shared by ZScript and DECORATE. State lines need raw words ("3DMD", "####"), so it never reads ahead on its own. */
public final class Lexer {
	enum Kind { IDENT, INT, FLOAT, STRING, NAME, OP, END }

	static final class Token {
		Kind kind;
		/** Lower case for identifiers; original text for strings and names. */
		String text;
		long number;
		double real;
		int start, end;
		/** True when a line break comes before the token. */
		boolean newLine;

		boolean op(String s) { return kind == Kind.OP && text.equals(s); }
		boolean word(String s) { return kind == Kind.IDENT && text.equals(s); }
		@Override public String toString() { return kind == Kind.END ? "end of file" : "'" + text + "'"; }
	}

	private static final String[] OPS = {">>>=", "<>=", ">>>", "<<=", ">>=", "...", "~==", "::", "->", "**", "++", "--", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<", ">>", "<=", ">=", "==", "!=", "&&", "||", ".."};

	final String file, src;
	int at;
	private Token cached;
	private int cachedAt = -1;

	Lexer(String file, String src) {
		this.file = file;
		this.src = src;
	}

	private int skipSpace(int p) {
		while (p < src.length()) {
			char c = src.charAt(p);
			if (c <= ' ' || c == 0xa0) p++;
			else if (c == '/' && src.startsWith("//", p)) { while (p < src.length() && src.charAt(p) != '\n') p++; }
			else if (c == '/' && src.startsWith("/*", p)) { int e = src.indexOf("*/", p + 2); p = e < 0 ? src.length() : e + 2; }
			else if (c == '#' && (src.regionMatches(true, p, "#region", 0, 7) || src.regionMatches(true, p, "#endregion", 0, 10))) { while (p < src.length() && src.charAt(p) != '\n') p++; }
			else break;
		}
		return p;
	}

	Token peek() {
		if (cachedAt == at) return cached;
		cached = read(at);
		cachedAt = at;
		return cached;
	}

	Token next() {
		Token t = peek();
		at = t.end;
		return t;
	}

	/** The token after the next one. */
	Token peek2() {
		return read(peek().end);
	}

	private Token read(int from) {
		Token t = new Token();
		int p = skipSpace(from);
		for (int i = from; i < p; i++) if (src.charAt(i) == '\n') { t.newLine = true; break; }
		t.start = p;
		if (p >= src.length()) {
			t.kind = Kind.END;
			t.text = "";
			t.end = p;
			t.newLine = true;
			return t;
		}
		char c = src.charAt(p);
		if (Character.isLetter(c) || c == '_') {
			int e = p + 1;
			while (e < src.length() && (Character.isLetterOrDigit(src.charAt(e)) || src.charAt(e) == '_')) e++;
			t.kind = Kind.IDENT;
			t.text = src.substring(p, e).toLowerCase(java.util.Locale.ROOT);
			t.end = e;
			return t;
		}
		if (Character.isDigit(c) || c == '.' && p + 1 < src.length() && Character.isDigit(src.charAt(p + 1))) return number(t, p);
		if (c == '"' || c == '\'') {
			StringBuilder b = new StringBuilder();
			int e = p + 1;
			for (; e < src.length() && src.charAt(e) != c; e++) {
				char q = src.charAt(e);
				if (q == '\\' && e + 1 < src.length()) {
					q = src.charAt(++e);
					switch (q) {
						case 'n' -> b.append('\n');
						case 't' -> b.append('\t');
						case 'c' -> b.append('\u001c');
						case 'r', '\n' -> { }
						case 'x' -> {
							int v = 0, n = 0;
							while (n < 2 && e + 1 < src.length() && Character.digit(src.charAt(e + 1), 16) >= 0) { v = v * 16 + Character.digit(src.charAt(++e), 16); n++; }
							b.append((char) v);
						}
						case '0', '1', '2', '3', '4', '5', '6', '7' -> {
							int v = q - '0', n = 1;
							while (n < 3 && e + 1 < src.length() && src.charAt(e + 1) >= '0' && src.charAt(e + 1) <= '7') { v = v * 8 + src.charAt(++e) - '0'; n++; }
							b.append((char) v);
						}
						default -> b.append(q);
					}
				} else b.append(q);
			}
			t.kind = c == '"' ? Kind.STRING : Kind.NAME;
			t.text = b.toString();
			t.end = Math.min(src.length(), e + 1);
			return t;
		}
		t.kind = Kind.OP;
		for (String o : OPS) if (src.startsWith(o, p)) {
			t.text = o;
			t.end = p + o.length();
			return t;
		}
		t.text = String.valueOf(c);
		t.end = p + 1;
		return t;
	}

	private Token number(Token t, int p) {
		int e = p;
		if (src.charAt(p) == '0' && p + 1 < src.length() && (src.charAt(p + 1) | 32) == 'x') {
			e = p + 2;
			while (e < src.length() && Character.digit(src.charAt(e), 16) >= 0) e++;
			t.kind = Kind.INT;
			t.number = (int) Long.parseLong(src.substring(p + 2, e), 16);
		} else {
			boolean real = false;
			while (e < src.length() && Character.isDigit(src.charAt(e))) e++;
			if (e < src.length() && src.charAt(e) == '.' && !src.startsWith("..", e)) {
				real = true;
				e++;
				while (e < src.length() && Character.isDigit(src.charAt(e))) e++;
			}
			if (e < src.length() && (src.charAt(e) | 32) == 'e') {
				int q = e + 1;
				if (q < src.length() && (src.charAt(q) == '+' || src.charAt(q) == '-')) q++;
				if (q < src.length() && Character.isDigit(src.charAt(q))) {
					real = true;
					while (q < src.length() && Character.isDigit(src.charAt(q))) q++;
					e = q;
				}
			}
			String s = src.substring(p, e);
			if (real) {
				t.kind = Kind.FLOAT;
				t.real = Double.parseDouble(s);
			} else {
				t.kind = Kind.INT;
				t.number = (int) (s.length() > 1 && s.charAt(0) == '0' && s.chars().allMatch(c -> c < '8') ? Long.parseLong(s, 8) : Long.parseLong(s));
			}
		}
		while (e < src.length() && "uUlLfF".indexOf(src.charAt(e)) >= 0 && (e + 1 >= src.length() || !Character.isLetterOrDigit(src.charAt(e + 1)))) e++;
		t.text = src.substring(p, e);
		t.end = e;
		return t;
	}

	/** Raw word up to white space or one of the stop characters. Used for sprite names and frames. Quotes are removed. */
	String raw(String stops) {
		at = skipSpace(at);
		if (at < src.length() && src.charAt(at) == '"') {
			int e = src.indexOf('"', at + 1);
			String r = src.substring(at + 1, e);
			at = e + 1;
			return r;
		}
		int s = at;
		while (at < src.length() && src.charAt(at) > ' ' && stops.indexOf(src.charAt(at)) < 0) at++;
		return src.substring(s, at);
	}

	int line(int pos) {
		int n = 1;
		for (int i = 0; i < pos && i < src.length(); i++) if (src.charAt(i) == '\n') n++;
		return n;
	}

	LoadException error(String m) {
		return new LoadException(file + " line " + line(peek().start) + ": " + m);
	}
}

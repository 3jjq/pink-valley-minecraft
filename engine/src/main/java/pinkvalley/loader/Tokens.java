package pinkvalley.loader;

import java.util.ArrayList;
import java.util.List;

/** Tokenizer for ZDoom's text lumps. Strings keep a flag so that "}" in quotes is not taken as a brace. */
public final class Tokens {
	public record Token(String text, boolean quoted, int line) {}

	private final List<Token> list = new ArrayList<>();
	private final String source;
	private int at;

	public Tokens(String source, String t) {
		this.source = source;
		int line = 1;
		for (int i = 0; i < t.length();) {
			char c = t.charAt(i);
			if (c == '\n') line++;
			if (c <= ' ') { i++; continue; }
			if (t.startsWith("//", i)) { while (i < t.length() && t.charAt(i) != '\n') i++; continue; }
			if (t.startsWith("/*", i)) {
				int e = t.indexOf("*/", i + 2);
				e = e < 0 ? t.length() : e + 2;
				for (; i < e; i++) if (t.charAt(i) == '\n') line++;
				continue;
			}
			int s = i;
			if (c == '"') {
				StringBuilder b = new StringBuilder();
				for (i++; i < t.length() && t.charAt(i) != '"'; i++) {
					if (t.charAt(i) == '\\' && i + 1 < t.length()) {
						i++;
						b.append(switch (t.charAt(i)) { case 'n' -> '\n'; case 'c' -> '\u001c'; default -> t.charAt(i); });
					} else b.append(t.charAt(i));
				}
				i++;
				list.add(new Token(b.toString(), true, line));
				continue;
			}
			if ("{}(),;=:|&".indexOf(c) >= 0) i++;
			else while (i < t.length() && t.charAt(i) > ' ' && "{}(),;=:|&\"".indexOf(t.charAt(i)) < 0 && !t.startsWith("//", i) && !t.startsWith("/*", i)) i++;
			list.add(new Token(t.substring(s, i), false, line));
		}
	}

	public boolean more() { return at < list.size(); }
	public Token peekToken() { return at < list.size() ? list.get(at) : new Token("", false, -1); }
	public String peek() { return peekToken().text; }

	public String next() {
		if (!more()) throw error("unexpected end of file");
		return list.get(at++).text;
	}

	public boolean accept(String s) {
		Token t = peekToken();
		if (t.quoted || !t.text.equalsIgnoreCase(s)) return false;
		at++;
		return true;
	}

	public void expect(String s) {
		if (!accept(s)) throw error("expected '" + s + "' but found '" + peek() + "'");
	}

	public int integer() { return (int) number(); }

	public double number() {
		String s = next();
		try {
			return s.startsWith("0x") || s.startsWith("0X") ? Long.parseLong(s.substring(2), 16) : Double.parseDouble(s);
		} catch (NumberFormatException e) {
			throw error("expected a number but found '" + s + "'");
		}
	}

	/** Whether the next token is on the same line as the previous one. */
	public boolean sameLine() { return at > 0 && more() && list.get(at).line == list.get(at - 1).line; }

	public void skipBlock() {
		expect("{");
		for (int depth = 1; depth > 0;) {
			if (accept("{")) depth++;
			else if (accept("}")) depth--;
			else next();
		}
	}

	public LoadException error(String m) {
		int line = list.isEmpty() ? 0 : list.get(Math.min(at, list.size() - 1)).line;
		return new LoadException(source + " line " + line + ": " + m);
	}
}

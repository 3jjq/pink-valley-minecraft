package pinkvalley.script;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import pinkvalley.Original;

class CompileTest {
	@Test
	void everyScriptBecomesJavaCode() {
		Scripts s = Scripts.load(Original.data());
		for (ZClass c : s.all()) {
			try {
				c.java();
				if (!c.struct && c.isA("actor")) c.defaults();
			} catch (RuntimeException | LinkageError e) {
				s.errors.add(c.displayName + ": " + e + (e.getCause() == null ? "" : " / " + e.getCause()));
			}
		}
		Set<String> needed = reachable(s);
		System.out.println("classes " + s.all().size() + ", errors " + s.errors.size() + ", duplicates " + s.duplicates);
		System.out.println("unknown classes " + s.unknownClasses);
		System.out.println("unknown flags " + s.unknownFlags);
		Map<String, Set<String>> m = new TreeMap<>();
		s.missing.forEach((k, v) -> { if (needed.contains(k)) m.put(k, new TreeSet<>(v)); });
		System.out.println("natives still missing that the mod can reach: " + m.size());
		m.forEach((k, v) -> System.out.println("  " + k + " <- " + v.stream().limit(3).toList()));
		s.missing.keySet().stream().filter(k -> k.startsWith("field")).forEach(k -> System.out.println("  " + k));
		s.errors.removeIf(e -> e.startsWith("  "));
		java.util.List<String> bad = s.errors.stream().filter(e -> !e.contains(": gzdoom/") || needed.contains(e.substring(0, e.indexOf(':')))).toList();
		System.out.println("ignored errors " + s.errors.stream().filter(e -> !bad.contains(e)).toList());
		assertEquals("", String.join("\n", bad));
	}

	/** Functions that classes of the mod or their parents can call, including overrides. */
	static Set<String> reachable(Scripts s) {
		Set<ZClass> live = new HashSet<>();
		for (ZClass c : s.all()) if (!c.parts.getFirst().file.startsWith("gzdoom/")) for (ZClass z = c; z != null; z = z.parent) live.add(z);
		Set<String> seen = new HashSet<>();
		Deque<String> todo = new ArrayDeque<>();
		for (ZClass c : live) for (int i = 0; i < c.actions.size(); i++) todo.add(c.displayName + " state action " + i);
		for (ZClass c : live) for (var m : c.methods.values()) if (m.m.virtual || m.m.override) todo.add(c.displayName + "." + m.m.name);
		while (!todo.isEmpty()) {
			String f = todo.pop();
			if (!seen.add(f)) continue;
			todo.addAll(s.calls.getOrDefault(f, Set.of()));
		}
		return seen;
	}
}

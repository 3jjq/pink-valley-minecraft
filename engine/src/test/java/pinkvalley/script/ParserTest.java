package pinkvalley.script;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import pinkvalley.Original;
import pinkvalley.loader.LoadException;
import pinkvalley.loader.Lump;

class ParserTest {
	@Test
	void engineScriptsParse() throws Exception {
		List<String> bad = new ArrayList<>();
		int classes = 0;
		String index = new String(getClass().getResourceAsStream("/gzdoom/index.txt").readAllBytes(), StandardCharsets.UTF_8);
		for (String f : index.strip().split("\\s+")) {
			try {
				classes += Parser.zscript(f, new String(getClass().getResourceAsStream("/gzdoom/zscript/" + f).readAllBytes(), StandardCharsets.UTF_8)).classes().size();
			} catch (LoadException e) {
				bad.add(e.getMessage());
			}
		}
		System.out.println("engine classes " + classes);
		assertEquals("", String.join("\n", bad));
	}

	@Test
	void modScriptsParse() {
		List<String> bad = new ArrayList<>();
		int classes = 0;
		for (String n : new String[] {"ZSCRIPT", "DECORATE"}) for (Lump l : Original.data().all(n)) {
			try {
				classes += (n.equals("ZSCRIPT") ? Parser.zscript(l.path(), l.text()) : Parser.decorate(l.path(), l.text())).classes().size();
			} catch (LoadException e) {
				bad.add(e.getMessage());
			}
		}
		System.out.println("mod classes " + classes);
		assertEquals("", String.join("\n", bad));
	}
}

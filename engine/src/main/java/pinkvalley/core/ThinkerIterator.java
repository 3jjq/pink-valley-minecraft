package pinkvalley.core;

import java.util.Iterator;
import java.util.List;
import pinkvalley.script.Scripts;
import pinkvalley.script.ZClass;

/** Goes through all thinkers of a class. */
public class ThinkerIterator extends ZObject {
	private ZClass type;
	private List<Thinker> all = List.of();
	private Iterator<Thinker> it = all.iterator();

	public static ThinkerIterator Create(ZClass type, int stat) {
		ThinkerIterator i = (ThinkerIterator) Scripts.current.get("thinkeriterator").create();
		i.type = type;
		i.all = Globals.level.all(stat);
		i.Reinit();
		return i;
	}

	public Thinker Next(boolean exact) {
		while (it.hasNext()) {
			Thinker t = it.next();
			if (t.bDestroyed || t.zclass == null) continue;
			if (exact ? t.zclass == type : type == null || t.zclass.isA(type)) return t;
		}
		return null;
	}

	public void Reinit() { it = all.iterator(); }
}

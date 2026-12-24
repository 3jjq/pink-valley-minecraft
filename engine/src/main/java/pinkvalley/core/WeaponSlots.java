package pinkvalley.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import pinkvalley.script.Scripts;
import pinkvalley.script.ZClass;

/** Which weapon is on which number key. */
public class WeaponSlots extends ZObject {
	private record Entry(ZClass type, int position) {}
	@SuppressWarnings("unchecked")
	private final List<Entry>[] slots = new List[10];

	WeaponSlots(ZClass player) {
		Map<String, List<String>> own = player.info("weaponslots");
		for (int i = 0; i < 10; i++) {
			slots[i] = new ArrayList<>();
			if (own == null) continue;
			List<ZClass> l = new ArrayList<>();
			for (String n : own.getOrDefault("" + i, List.of())) {
				ZClass c = Scripts.current.find(n.strip());
				if (c != null && c.isA("weapon") && !l.contains(c)) l.add(c);
			}
			for (int k = 0; k < l.size(); k++) slots[i].add(new Entry(l.get(k), l.size() == 1 ? 0x8000 : k * 0xff00 / (l.size() - 1) + 0x80));
		}
		// Everything else asks its own slot number.
		for (ZClass c : Scripts.current.all()) {
			if (!c.isA("weapon") || (boolean) LocateWeapon(c)[0]) continue;
			Object[] r = ((Actor) c.defaults()).CheckAddToSlots();
			int slot = (int) r[0];
			if (slot >= 0 && slot < 10) slots[slot].add(new Entry(c, (int) r[1]));
		}
		for (List<Entry> s : slots) s.sort(Comparator.comparingInt(Entry::position));
	}

	public Object[] LocateWeapon(ZClass type) {
		for (int i = 0; i < 10; i++) for (int k = 0; k < slots[i].size(); k++) if (slots[i].get(k).type == type) return new Object[] {true, i, k};
		return new Object[] {false, 0, 0};
	}
	public int SlotSize(int slot) { return slot < 0 || slot >= 10 ? 0 : slots[slot].size(); }
	public ZClass GetWeapon(int slot, int i) { return i < 0 || i >= SlotSize(slot) ? null : slots[slot].get(i).type; }
	public static void SetupWeaponSlots(Actor pawn) { if (pawn.player != null) pawn.player.weapons = new WeaponSlots(pawn.zclass); }
}

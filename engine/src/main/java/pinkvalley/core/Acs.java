package pinkvalley.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import pinkvalley.script.Rng;
import pinkvalley.script.Scripts;
import pinkvalley.script.State;
import pinkvalley.script.ZClass;

/** Runs the compiled scripts of a map. Ported from GZDoom's p_acs.cpp; only the instructions the maps use. */
final class Acs extends Thinker {
	static final int OPEN = 1, ENTER = 4;
	private static final Rng RANDOM = Rng.get("ACS");
	/** A script that runs longer than this without a pause hangs. */
	private static final int RUNAWAY = 2_000_000;

	private record Script(int number, int type, int args, int start) {}

	private enum Status { RUNNING, DELAYED, SUSPENDED, DONE }

	private static final class Run {
		Script script;
		Status status = Status.RUNNING;
		int pc, wait;
		Actor by;
		Line line;
		boolean back;
		String font = "smallfont";
		int width, height;
		final int[] vars = new int[256];

		Actor activator() { return by != null && by.bDestroyed ? null : by; }
	}

	private final ByteBuffer code;
	private final Map<Integer, Script> scripts = new HashMap<>();
	private final List<String> strings = new ArrayList<>();
	/** The newest first. */
	private List<Run> running = new ArrayList<>();

	Acs(Level level, byte[] lump) {
		statnum = 103;
		this.level = level;
		code = ByteBuffer.wrap(lump).order(ByteOrder.LITTLE_ENDIAN);
		int end = code.getInt(4);
		if (code.getInt(0) != 0x00534341 || code.getInt(end - 4) != 0x65534341) {
			level.problem("the map's scripts have an unknown format");
			return;
		}
		for (int at = code.getInt(end - 8); at < end - 8;) {
			String id = new String(lump, at, 4, StandardCharsets.ISO_8859_1);
			int size = code.getInt(at + 4), body = at + 8;
			if (id.equals("SPTR")) for (int i = body; i < body + size; i += 8) {
				Script s = new Script(code.getShort(i), lump[i + 2] & 255, lump[i + 3] & 255, code.getInt(i + 4));
				scripts.put(s.number, s);
			} else if (id.equals("STRL") || id.equals("STRE")) for (int i = 0, n = code.getInt(body + 4); i < n; i++) {
				int offset = code.getInt(body + 12 + 4 * i);
				StringBuilder b = new StringBuilder();
				for (int k = 0;; k++) {
					int c = lump[body + offset + k] & 255;
					if (id.equals("STRE")) c ^= offset * 157135 + (k >> 1) & 255;
					if (c == 0) break;
					b.append((char) c);
				}
				strings.add(b.toString());
			}
			at = body + size;
		}
	}

	void startAll(int type, Actor by) {
		for (Script s : scripts.values().stream().sorted((a, b) -> a.number - b.number).toList()) if (s.type == type) start(s.number, by, null, false, type != OPEN, 0, 0, 0);
	}

	/** "always" runs a script even while it is already running. */
	boolean start(int number, Actor by, Line line, boolean back, boolean always, int... args) {
		Script s = scripts.get(number);
		if (s == null) {
			level.problem("script " + number + " does not exist");
			return false;
		}
		if (!always) for (Run r : running) if (r.script == s && r.status != Status.DONE) {
			if (r.status != Status.SUSPENDED) return false;
			r.status = Status.RUNNING;
			return true;
		}
		Run r = new Run();
		r.script = s;
		r.pc = s.start;
		r.by = by;
		r.line = line;
		r.back = back;
		System.arraycopy(args, 0, r.vars, 0, Math.min(args.length, s.args));
		running.addFirst(r);
		return true;
	}

	void stop(int number, boolean forGood) {
		for (Run r : running) if (r.script.number == number && r.status != Status.DONE) r.status = forGood ? Status.DONE : Status.SUSPENDED;
	}

	@Override public void Tick() {
		for (Run r : List.copyOf(running)) {
			if (r.status == Status.DELAYED && --r.wait == 0) r.status = Status.RUNNING;
			if (r.status == Status.RUNNING) run(r);
		}
		running.removeIf(r -> r.status == Status.DONE);
	}

	private String text(int i) { return i >= 0 && i < strings.size() ? strings.get(i) : ""; }
	private String name(int i) { return text(i).toLowerCase(Locale.ROOT); }
	private static double fixed(int v) { return v / 65536.0; }
	private static int fixed(double v) { return (int) Math.floor(v * 65536 + 0.5); }

	private static final int[] CREATURES = {0, Line.BLOCKING, Line.BLOCKING | Line.BLOCK_EVERYTHING, Line.BLOCKING | Line.RAILING, Line.BLOCK_PLAYERS};

	private void run(Run r) {
		int[] st = new int[4096];
		int sp = 0, options = -1;
		StringBuilder text = new StringBuilder();
		for (int steps = 0; r.status == Status.RUNNING; steps++) {
			if (steps > RUNAWAY) {
				level.problem("script " + r.script.number + " never pauses");
				r.status = Status.DONE;
				return;
			}
			int op = code.get(r.pc++) & 255;
			if (op >= 240) op = 240 + (op - 240 << 8) + (code.get(r.pc++) & 255);
			Actor by = r.activator();
			switch (op) {
				case 0 -> {}
				case 1 -> r.status = Status.DONE;
				case 3 -> {
					st[sp++] = code.getInt(r.pc);
					r.pc += 4;
				}
				case 4, 5, 6, 7, 8 -> {
					int n = op - 3, special = code.get(r.pc++) & 255;
					sp -= n;
					int[] a = java.util.Arrays.copyOf(java.util.Arrays.copyOfRange(st, sp, sp + n), 5);
					Specials.run(special, r.line, by, r.back, a[0], a[1], a[2], a[3], a[4]);
				}
				case 168 -> {
					int special = code.get(r.pc++) & 255;
					Specials.run(special, r.line, by, r.back, code.get(r.pc++) & 255, 0, 0, 0, 0);
				}
				case 14 -> { sp--; st[sp - 1] += st[sp]; }
				case 19 -> { sp--; st[sp - 1] = st[sp - 1] == st[sp] ? 1 : 0; }
				case 21 -> { sp--; st[sp - 1] = st[sp - 1] < st[sp] ? 1 : 0; }
				case 22 -> { sp--; st[sp - 1] = st[sp - 1] > st[sp] ? 1 : 0; }
				case 23 -> { sp--; st[sp - 1] = st[sp - 1] <= st[sp] ? 1 : 0; }
				case 24 -> { sp--; st[sp - 1] = st[sp - 1] >= st[sp] ? 1 : 0; }
				case 71 -> { sp--; st[sp - 1] = st[sp - 1] != 0 || st[sp] != 0 ? 1 : 0; }
				case 76 -> { sp--; st[sp - 1] <<= st[sp]; }
				case 77 -> { sp--; st[sp - 1] >>= st[sp]; }
				case 78 -> st[sp - 1] = -st[sp - 1];
				case 25 -> r.vars[code.get(r.pc++) & 255] = st[--sp];
				case 28 -> st[sp++] = r.vars[code.get(r.pc++) & 255];
				case 52 -> r.pc = code.getInt(r.pc);
				case 79 -> r.pc = st[--sp] == 0 ? code.getInt(r.pc) : r.pc + 4;
				case 54 -> sp--;
				case 55 -> {
					r.wait = st[--sp];
					if (r.wait > 0) r.status = Status.DELAYED;
				}
				case 57 -> {
					int hi = st[--sp], lo = st[sp - 1];
					st[sp - 1] = Math.min(lo, hi) + RANDOM.below(Math.abs(hi - lo) + 1);
				}
				case 59 -> {
					int tid = st[--sp], type = st[sp - 1];
					ZClass c = type > 0 ? Scripts.current.spawnIds.get(type) : null;
					st[sp - 1] = type > 0 && c == null ? 0 : count(c, tid);
				}
				case 288 -> {
					int tid = st[--sp];
					ZClass c = Scripts.current.find(name(st[sp - 1]));
					st[sp - 1] = c == null ? 0 : count(c, tid);
				}
				case 65 -> {
					sp -= 2;
					for (Sector s : level.map.sectors) if (s.hasTag(st[sp])) s.surface[Sector.FLOOR].texture = text(st[sp + 1]);
				}
				case 69 -> r.pc = r.script.start;
				case 85 -> text.setLength(0);
				case 87 -> text.append(text(st[--sp]));
				case 86 -> { if (watching(by)) Messages.add(Messages.Place.CENTER, text.toString()); }
				case 159 -> options = -1;
				case 160 -> options = sp;
				case 161 -> {
					if (options < 0) options = sp;
					int b = options - 6;
					double[] extra = new double[sp - options];
					for (int i = 0; i < extra.length; i++) extra[i] = fixed(st[options + i]);
					if (watching(by)) Messages.add(new Messages.Hud(r.font, text.toString(), fixed(st[b + 3]), fixed(st[b + 4]), r.width, r.height, st[b] & 255, st[b + 1], st[b + 2], fixed(st[b + 5]), extra));
					sp = b;
				}
				case 165 -> r.font = name(st[--sp]);
				case 254 -> {
					sp -= 3;
					r.width = Math.abs(st[sp]);
					r.height = st[sp + 2] != 0 ? -Math.abs(st[sp + 1]) : Math.abs(st[sp + 1]);
				}
				case 94 -> {
					sp -= 2;
					Sounds.play(r.line == null ? null : r.line.front.sector, name(st[sp]), Sounds.AUTO, 0, st[sp + 1] / 127.0, Sounds.NORMAL, 0, 0);
				}
				case 95, 103 -> {
					sp -= 2;
					if (op == 95 || watching(by)) Sounds.play(null, name(st[sp]), Sounds.AUTO, 0, st[sp + 1] / 127.0, Sounds.NONE, 0, 0);
				}
				case 102 -> {
					sp -= 2;
					Sounds.play(by, name(st[sp]), Sounds.AUTO, 0, st[sp + 1] / 127.0, by == null ? Sounds.NONE : Sounds.NORMAL, 0, 0);
				}
				// The only sequence the maps ask for is the name of a sound, which GZDoom does not play.
				case 96 -> sp--;
				case 97 -> {
					sp -= 4;
					for (Line l : level.map.lines) if (l.hasId(st[sp])) {
						Side s = st[sp + 1] != 0 ? l.back : l.front;
						int part = st[sp + 2];
						if (s != null && part >= 0 && part < 3) s.texture[part] = text(st[sp + 3]);
					}
				}
				case 98 -> {
					sp -= 2;
					int how = st[sp + 1] < 0 || st[sp + 1] > 4 ? 1 : st[sp + 1];
					for (Line l : level.map.lines) if (l.hasId(st[sp])) l.flags = l.flags & ~(Line.BLOCKING | Line.BLOCK_EVERYTHING | Line.RAILING | Line.BLOCK_PLAYERS) | CREATURES[how];
				}
				case 99 -> {
					sp -= 7;
					for (Line l : level.map.lines) if (l.hasId(st[sp])) {
						l.special = st[sp + 1];
						System.arraycopy(st, sp + 2, l.args, 0, 5);
					}
				}
				case 180 -> {
					sp -= 7;
					int at = sp;
					each(st[sp], by, a -> {
						a.special = st[at + 1];
						System.arraycopy(st, at + 2, a.args, 0, 5);
					});
				}
				case 142 -> { for (Actor a : receivers(by)) a.ClearInventory(); }
				case 143, 145 -> {
					sp -= 2;
					for (Actor a : receivers(by)) item(a, name(st[sp]), st[sp + 1], op == 143);
				}
				case 285 -> {
					sp -= 3;
					String n = name(st[sp + 1]);
					int amount = st[sp + 2];
					// Without a number GZDoom gives to every player, whoever started the script.
					if (st[sp] == 0) for (Actor a : receivers(null)) item(a, n, amount, true);
					else for (Actor a : level.withTid(st[sp])) item(a, n, amount, true);
				}
				case 147 -> st[sp - 1] = has(by, name(st[sp - 1]));
				case 287 -> {
					sp--;
					st[sp - 1] = has(single(st[sp - 1], by), name(st[sp]));
				}
				case 151 -> {
					sp -= 3;
					st[sp - 1] = spawn(st[sp - 1], st[sp], st[sp + 1], st[sp + 2] * (360 / 256.0), by, false);
				}
				case 289 -> {
					sp -= 2;
					st[sp - 1] = spawn(st[sp - 1], st[sp], st[sp + 1], null, by, false);
				}
				case 153 -> {
					sp -= 3;
					Sounds.out.music(name(st[sp]), st[sp + 1]);
				}
				case 167 -> st[sp++] = code.get(r.pc++) & 255;
				case 175, 176, 177, 178, 179 -> {
					int n = op == 175 ? code.get(r.pc++) & 255 : op - 174;
					for (int i = 0; i < n; i++) st[sp++] = code.get(r.pc++) & 255;
				}
				case 190 -> {
					sp -= 5;
					double[] to = {Math.clamp(st[sp], 0, 255) / 255.0, Math.clamp(st[sp + 1], 0, 255) / 255.0, Math.clamp(st[sp + 2], 0, 255) / 255.0, Math.clamp(fixed(st[sp + 3]), 0, 1)};
					for (Actor a : receivers(by)) if (a.player != null) fade(a.player, to, fixed(st[sp + 4]));
				}
				case 192 -> { for (Thinker t : level.all(100)) if (t instanceof Fader f && (by == null || f.who == by)) f.cancel(); }
				case 224 -> st[sp - 1] = weapon(by, name(st[sp - 1]));
				case 245 -> {
					sp -= 3;
					int property = st[sp + 1], value = st[sp + 2];
					each(st[sp], by, a -> set(a, property, value, by));
				}
				case 246 -> {
					sp--;
					st[sp - 1] = get(single(st[sp - 1], by), st[sp]);
				}
				case 247 -> st[sp++] = by == null || by.player == null ? -1 : by.player.number;
				case 265 -> st[sp - 1] = switch (st[sp - 1]) {
					case 3 -> level.total_secrets;
					case 4 -> level.found_secrets;
					case 5 -> level.total_items;
					case 6 -> level.found_items;
					case 7 -> level.total_monsters;
					case 8 -> level.killed_monsters;
					default -> 0;
				};
				case 266 -> {
					sp -= 2;
					if (!text(st[sp]).isEmpty()) level.sky1 = text(st[sp]);
					if (!text(st[sp + 1]).isEmpty()) level.sky2 = text(st[sp + 1]);
				}
				case 334 -> {
					sp -= 2;
					int tid = st[sp - 1], n = 0;
					for (Actor a : tid != 0 ? level.withTid(tid) : by == null ? List.<Actor>of() : List.of(by)) {
						State s = a.bDestroyed ? null : a.zclass.findState(name(st[sp]), st[sp + 1] != 0);
						if (s == null) continue;
						a.SetState(s, false);
						n++;
					}
					st[sp - 1] = n;
				}
				case 351 -> {
					int n = code.get(r.pc++) & 255, f = code.getShort(r.pc);
					r.pc += 2;
					sp -= n;
					st[sp] = call(f, java.util.Arrays.copyOfRange(st, sp, sp + n), by);
					sp++;
				}
				default -> {
					level.problem("script " + r.script.number + " uses the unknown instruction " + op);
					r.status = Status.DONE;
				}
			}
		}
	}

	private int call(int f, int[] a, Actor by) {
		switch (f) {
			case 19: {
				PlayerInfo p = a[1] == 0 ? Globals.players[0] : null;
				Actor armor = p == null ? null : find(p.mo, "basicarmor");
				return armor != null && armor.armorType.equalsIgnoreCase(text(a[0])) ? armor.amount : 0;
			}
			case 20: return spawn(a[0], a[1], a[2], a[3] * (360 / 256.0), by, true);
			case 21: return spawn(a[0], a[1], a[2], null, by, true);
			case 22: {
				Actor t = single(a[0], by);
				return t != null && get(t, a[1]) == a[2] ? 1 : 0;
			}
			case 61: {
				int channel = a.length > 2 ? a[2] : Sounds.BODY, flags = channel & ~7 | (a.length > 4 && a[4] != 0 ? Sounds.LOOP | Sounds.NO_STOP : 0) | (a.length > 6 && a[6] != 0 ? Sounds.LOCAL : 0);
				double volume = a.length > 3 ? fixed(a[3]) : 1, fades = a.length > 5 ? fixed(a[5]) : Sounds.NORMAL;
				each(a[0], by, t -> Sounds.play(t, name(a[1]), channel & 7, flags, volume, fades, 0, 0));
				return 0;
			}
			case 62:
				each(a[0], by, t -> Sounds.out.stop(t, a.length > 1 ? a[1] : Sounds.BODY));
				return 0;
			case 70:
				each(a[0], by, t -> Sounds.out.volume(t, a[1], fixed(a[2])));
				return 0;
			case 94:
				for (Sector s : level.map.sectors) if (s.hasTag(a[0])) {
					s.damageamount = a[1];
					s.damagetype = a.length > 2 && !name(a[2]).isEmpty() ? name(a[2]) : "none";
					s.damageinterval = a.length > 3 ? Math.max(1, a[3]) : 32;
					s.leakydamage = a.length > 4 ? a[4] : 0;
				}
				return 0;
			case 97:
				Sounds.out.musicVolume(fixed(a[0]));
				return 0;
			case 401:
				for (Sector s : level.map.sectors) if (s.hasTag(a[0])) s.fogDensity = Math.clamp(a[1] / 2, 0, 255);
				return 0;
			default:
				level.problem("script function " + f + " is not supported");
				return 0;
		}
	}

	// ---- who is meant ----

	private static boolean watching(Actor by) {
		if (by != null && by.player == null && by.bMISSILE && by.target != null) by = by.target;
		return by == null || by.CheckLocalView(-1);
	}

	/** Without somebody who started the script, all players are meant. */
	private static List<Actor> receivers(Actor by) {
		return by != null ? List.of(by) : Globals.players[0] == null || Globals.players[0].mo == null ? List.of() : List.of(Globals.players[0].mo);
	}

	private void each(int tid, Actor by, Consumer<Actor> f) {
		if (tid == 0) {
			if (by != null) f.accept(by);
		} else for (Actor a : level.withTid(tid)) if (!a.bDestroyed) f.accept(a);
	}

	private Actor single(int tid, Actor by) {
		if (tid == 0) return by;
		List<Actor> l = level.withTid(tid);
		return l.isEmpty() ? null : l.getFirst();
	}

	private int count(ZClass c, int tid) {
		int n = 0;
		List<Actor> among = tid != 0 ? level.withTid(tid) : level.actors();
		ZClass other = c == null ? null : c.replacement();
		for (Actor a : among) {
			if (a.health <= 0 || a.owner != null) continue;
			if (c == null || a.zclass.isA(c)) n++;
			if (other != c && a.zclass.isA(other)) n++;
		}
		return n;
	}

	// ---- things and belongings ----

	private static Actor find(Actor a, String type) {
		ZClass c = Scripts.current.find(type);
		return a == null || c == null ? null : a.FindInventory(c, false);
	}

	private void item(Actor a, String type, int amount, boolean give) {
		if (amount <= 0 || type.equals("none") || a.bDestroyed) return;
		if (type.equals("armor")) type = give ? "basicarmorpickup" : "basicarmor";
		ZClass c = Scripts.current.find(type);
		if (c == null || !c.isA("inventory")) level.problem("a script gives or takes the unknown item " + type);
		else if (give) a.GiveInventory(c, amount, false);
		else a.TakeInventory(c, amount, false, false);
	}

	private static int has(Actor a, String type) {
		if (a == null) return 0;
		if (type.equals("health")) return a.health;
		Actor i = find(a, type.equals("armor") ? "basicarmor" : type);
		return i == null ? 0 : i.amount;
	}

	private static int weapon(Actor a, String type) {
		if (a == null || a.player == null) return 0;
		Actor w = find(a, type);
		if (w == null || !w.zclass.isA("weapon")) return 0;
		if (a.player.readyWeapon == w) a.player.pendingWeapon = Globals.WP_NOCHANGE;
		else if (w.CheckAmmo(2, false, false, -1)) a.player.pendingWeapon = w;
		else return 0;
		return 1;
	}

	/** "angle" null = the way the spot looks. */
	private int spawn(int type, int spot, int tid, Double angle, Actor by, boolean force) {
		ZClass c = Scripts.current.find(name(type));
		if (c == null) {
			level.problem("a script makes the unknown thing " + text(type));
			return 0;
		}
		int[] n = {0};
		each(spot, by, s -> n[0] += Specials.spawn(c, s.pos, angle == null ? s.angle : angle, tid, force) ? 1 : 0);
		return n[0];
	}

	private void set(Actor a, int property, int value, Actor by) {
		switch (property) {
			case 0 -> {
				if (a.health <= 0 || a.player != null && a.player.playerstate == Combat.DEAD) return;
				a.health = value;
				if (a.player != null) a.player.health = value;
				if (value <= 0) a.Die(by, by, 0, "none");
			}
			case 1 -> a.speed = fixed(value);
			case 10 -> a.bAMBUSH = value != 0;
			case 12 -> a.jumpZ = fixed(value);
			default -> level.problem("actor property " + property + " is not supported");
		}
	}

	private int get(Actor a, int property) {
		if (a == null) return 0;
		return switch (property) {
			case 0 -> a.health;
			case 1 -> fixed(a.speed);
			case 10 -> a.bAMBUSH ? 1 : 0;
			case 12 -> fixed(a.jumpZ);
			default -> {
				level.problem("actor property " + property + " is not supported");
				yield 0;
			}
		};
	}

	// ---- coloring the screen ----

	private void fade(PlayerInfo p, double[] to, double seconds) {
		if (seconds <= 0) {
			blend(p, to, to, 1);
			return;
		}
		double[] from = p.blendA <= 0 ? new double[] {to[0], to[1], to[2], 0} : new double[] {p.blendR, p.blendG, p.blendB, p.blendA};
		level.add(new Fader(p.mo, from, to, (int) (seconds * 35)));
	}

	private static void blend(PlayerInfo p, double[] a, double[] b, double t) {
		p.blendR = a[0] + (b[0] - a[0]) * t;
		p.blendG = a[1] + (b[1] - a[1]) * t;
		p.blendB = a[2] + (b[2] - a[2]) * t;
		p.blendA = a[3] + (b[3] - a[3]) * t;
	}

	private static final class Fader extends Thinker {
		final Actor who;
		private final double[] from, to;
		private final int total;
		private int left;

		Fader(Actor who, double[] from, double[] to, int tics) {
			this.who = who;
			this.from = from;
			this.to = to.clone();
			total = left = tics;
		}

		void cancel() {
			left = 0;
			to[3] = 0;
		}

		@Override public void Tick() {
			if (who.bDestroyed || who.player == null) {
				Destroy();
				return;
			}
			left--;
			blend(who.player, from, to, left <= 0 ? 1 : 1 - (double) left / total);
			if (left <= 0) Destroy();
		}
	}
}

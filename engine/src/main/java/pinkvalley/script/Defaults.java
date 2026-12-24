package pinkvalley.script;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import pinkvalley.core.Actor;
import pinkvalley.core.ActorData;
import pinkvalley.core.DropItem;
import pinkvalley.core.Translations;
import pinkvalley.core.Vec2;
import pinkvalley.core.Vec3;
import pinkvalley.core.ZObject;
import pinkvalley.loader.LoadException;
import pinkvalley.script.Ast.*;
import pinkvalley.script.ZClass.FieldInfo;

/** Runs the Default blocks. Properties without a "property" line in the scripts are handled here, as in GZDoom's thingdef_properties.cpp. */
public final class Defaults {
	private final ZClass cls;
	private final ZObject o;
	private final Actor a;
	private Prop p;

	private Defaults(ZClass cls, ZObject o) {
		this.cls = cls;
		this.o = o;
		a = o instanceof Actor x ? x : null;
	}

	static ZObject build(ZClass c) {
		ZObject o = (ZObject) c.create();
		if (c.parent != null) copy(c.parent.defaults(), o);
		o.zclass = c;
		Defaults d = new Defaults(c, o);
		for (ClassDef part : c.parts) for (Prop p : part.defaults) {
			d.p = p;
			try {
				d.apply(p.name());
			} catch (LoadException e) {
				throw e;
			} catch (RuntimeException | ReflectiveOperationException e) {
				throw new LoadException(Parser.error(p.lexer(), p.pos(), "bad value for " + p.name()).getMessage(), e);
			}
		}
		return o;
	}

	static void setFlag(pinkvalley.core.Actor a, String name, boolean on) {
		try {
			new Defaults(a.zclass, a).flag(name, on);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void copy(ZObject from, ZObject to) {
		try {
			for (Field f : ZObject.fields(from.getClass())) f.set(to, ZObject.copyValue(f.get(from)));
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}

	private Object val(int i, T t) { return new Compiler(cls.scripts, cls).value(p.values().get(i), t, p.lexer(), p.pos()); }
	private int n() { return p.values().size(); }
	private int i(int i) { return i < n() ? ((Number) val(i, T.INT)).intValue() : 0; }
	private double d(int i) { return ((Number) val(i, T.DOUBLE)).doubleValue(); }
	private String s(int i) { return String.valueOf(val(i, null)); }
	private String name(int i) { return Rt.name(s(i)); }

	private void apply(String n) throws ReflectiveOperationException {
		if (n.charAt(0) == '+' || n.charAt(0) == '-') { flag(n.substring(1), n.charAt(0) == '+'); return; }
		if (special(n)) return;
		for (ZClass z = cls; z != null; z = z.parent) for (ClassDef part : z.parts) {
			String prefix = z.name;
			for (Prop q : part.properties) {
				if (q.name().equals("prefix")) { prefix = ((Id) q.values().getFirst()).name(); continue; }
				if (!n.equals(prefix.equals("none") ? q.name() : prefix + "." + q.name())) continue;
				for (int i = 0; i < q.values().size() && i < n(); i++) set(((Id) q.values().get(i)).name(), i);
				return;
			}
		}
		if (cls.decorate() && cls.field(n) != null) { set(n, 0); return; }
		throw Parser.error(p.lexer(), p.pos(), "unknown property '" + n + "' in " + cls.displayName);
	}

	private void set(String field, int i) throws ReflectiveOperationException {
		switch (field) {
			case "scalex" -> { a.scale = a.scale.withX(d(i)); return; }
			case "scaley" -> { a.scale = a.scale.withY(d(i)); return; }
			case "velz" -> { a.vel = a.vel.withZ(d(i)); return; }
			default -> { }
		}
		FieldInfo f = cls.field(field);
		Object v = val(i, f.type());
		Class<?> c = f.ownerJava() != null ? f.ownerJava() : Class.forName(o.getClass().getName(), true, cls.scripts.loader);
		Field j = c.getField(f.jname());
		if (v instanceof Number x) v = j.getType() == boolean.class ? (Object) (x.intValue() != 0) : j.getType() == int.class ? (Object) x.intValue() : (Object) x.doubleValue();
		if (v == null && f.type().text()) v = "";
		j.set(o, v);
	}

	private void flag(String n, boolean on) throws ReflectiveOperationException {
		String s = n.substring(n.lastIndexOf('.') + 1);
		FieldInfo f = cls.field("b" + s);
		if (f != null && f.type().k() == T.K.BOOL) {
			Field j = (f.ownerJava() != null ? f.ownerJava() : o.getClass()).getField(f.jname());
			if (f.bit() == null) j.setBoolean(o, on);
			else j.setInt(o, on ? j.getInt(o) | 1 << f.bit() : j.getInt(o) & ~(1 << f.bit()));
			return;
		}
		switch (s) {
			case "firedamage" -> a.damageType = on ? "fire" : "none";
			case "icedamage" -> a.damageType = on ? "ice" : "none";
			case "lowgravity" -> a.gravity = on ? 1 / 8.0 : 1;
			case "quartergravity" -> a.gravity = on ? 1 / 4.0 : 1;
			case "shortmissilerange" -> a.maxtargetrange = on ? 896 : 0;
			case "longmeleerange" -> a.meleethreshold = on ? 196 : 0;
			case "missilemore" -> a.missileChanceMult = on ? 0.5 : 1;
			case "missileevenmore" -> a.missileChanceMult = on ? 0.125 : 1;
			case "highermprob" -> a.minMissileChance = on ? 160 : 200;
			case "fireresist" -> factor("damagefactors", "fire", on ? 0.5 : 1.0);
			case "hereticbounce" -> bounce(on ? "heretic" : "none");
			case "hexenbounce" -> bounce(on ? "hexen" : "none");
			case "doombounce" -> bounce(on ? "doom" : "none");
			case "donthurtspecies" -> a.bDONTHARMCLASS = on;
			case "faster", "fastmelee", "blueteam", "redteam", "basehealth", "superhealth", "basearmor", "superarmor", "scorepillar", "node", "usestbouncesound", "explodeondeath", "dontidentifytarget", "nonetid",
				"allowclientspawn", "clientsideonly", "serversideonly", "nogravityfall" -> { }
			// GZDoom only prints a warning for flags it does not know.
			default -> cls.scripts.unknownFlags.add(cls.displayName + " " + n);
		}
	}

	private void bounce(String type) {
		a.bBOUNCEONWALLS = a.bBOUNCEONFLOORS = a.bBOUNCEONCEILINGS = a.bALLOWBOUNCEONACTORS = a.bBOUNCEAUTOOFF = a.bBOUNCELIKEHERETIC = a.bBOUNCEONACTORS = a.bBOUNCEAUTOOFFFLOORONLY = a.bUSEBOUNCESTATE = a.bMBFBOUNCER = false;
		if (type.equals("none")) return;
		if (type.equals("grenade")) a.bMBFBOUNCER = true;
		a.bBOUNCEONWALLS = a.bBOUNCEONFLOORS = a.bBOUNCEONCEILINGS = !type.equals("grenade") || true;
		switch (type) {
			case "doom" -> a.bALLOWBOUNCEONACTORS = a.bBOUNCEAUTOOFF = true;
			case "doomcompat" -> a.bALLOWBOUNCEONACTORS = a.bBOUNCEAUTOOFF = true;
			case "heretic", "hereticcompat" -> { a.bBOUNCEONWALLS = a.bBOUNCEONFLOORS = a.bBOUNCEONCEILINGS = false; a.bBOUNCEONFLOORS = a.bBOUNCEONCEILINGS = a.bBOUNCELIKEHERETIC = true; }
			case "hexen", "hexencompat" -> a.bALLOWBOUNCEONACTORS = true;
			case "classic" -> { a.bBOUNCEONWALLS = false; a.bMBFBOUNCER = true; }
			case "grenade" -> { a.bMBFBOUNCER = true; }
			default -> throw new LoadException("unknown bounce type " + type);
		}
	}

	private <V> Map<String, V> own(String key) {
		Map<String, V> up = cls.parent == null ? null : cls.parent.info(key);
		@SuppressWarnings("unchecked") Map<String, V> m = (Map<String, V>) cls.info.computeIfAbsent(key, k -> up == null ? new HashMap<String, V>() : new HashMap<>(up));
		return m;
	}

	private void factor(String key, String type, Object v) { own(key).put(type, v); }

	private static final List<String> STYLES = List.of("none", "normal", "fuzzy", "soultrans", "optfuzzy", "stencil", "translucent", "add", "shaded", "translucentstencil", "shadow", "subtract", "addstencil", "addshaded", "colorblend", "source", "multiply", "colored");

	public static int style(String n) {
		int i = STYLES.indexOf(n.toLowerCase(Locale.ROOT).replace("style_", ""));
		if (i < 0) throw new LoadException("unknown render style " + n);
		// The numbers of GZDoom: STYLE_TranslucentStencil = 7, STYLE_Shadow = 9, STYLE_Subtract = 10, STYLE_Add = 7 ...
		return ((Number) new Compiler(Scripts.current, Scripts.current.get("object")).constant(new Id("style_" + STYLES.get(i), 0), Scripts.current.get("object").parts.getFirst().lexer, 0)).intValue();
	}

	private boolean special(String n) throws ReflectiveOperationException {
		switch (n) {
			case "skip_super" -> { Map<String, Object> none = Map.of(); copy(cls.scripts.get("actor").defaults(), o); o.zclass = cls; }
			case "monster" -> a.bSHOOTABLE = a.bCOUNTKILL = a.bSOLID = a.bCANPUSHWALLS = a.bACTIVATEMCROSS = a.bCANPASS = a.bISMONSTER = a.bCANUSEWALLS = true;
			case "projectile" -> a.bNOBLOCKMAP = a.bNOGRAVITY = a.bDROPOFF = a.bMISSILE = a.bACTIVATEIMPACT = a.bACTIVATEPCROSS = a.bNOTELEPORT = true;
			case "clearflags" -> { for (Field f : ActorData.class.getFields()) if (f.getType() == boolean.class && f.getDeclaringClass() == ActorData.class && !f.getName().equals("bARGSDEFINED")) f.setBoolean(o, false); }
			case "defaultstateusage", "designatedteam", "infightinggroup", "projectilegroup", "splashgroup", "visibletoteam", "visibletoplayerclass", "distancecheck", "activation", "conversationid" -> {
				if (n.equals("activation")) a.activationtype = i(0);
				if (n.equals("designatedteam")) a.designatedTeam = i(0);
				if (n.endsWith("group")) cls.info.put(n, i(0));
			}
			case "spawnid" -> { if (i(0) > 0) cls.scripts.spawnIds.put(i(0), cls); }
			case "tag" -> cls.info.put("tag", s(0));
			case "painchance" -> {
				if (n() == 1) a.painChance = i(0);
				else factor("painchances", name(0), i(1));
			}
			case "defthreshold" -> a.defThreshold = Math.max(0, i(0));
			case "threshold" -> a.threshold = Math.max(0, i(0));
			case "damage" -> {
				if (p.values().getFirst() instanceof Unary u && u.op().equals("formula")) { cls.damageExpr = u.of(); cls.info.put("damageclass", cls); a.damage = -1; }
				else { a.damage = i(0); cls.info.put("damageclass", null); }
			}
			case "damagefunction" -> { cls.damageExpr = p.values().getFirst(); cls.info.put("damageclass", cls); a.damage = -1; }
			case "scale" -> a.scale = new Vec2(d(0), d(0));
			case "floatbobphase" -> a.floatBobPhase = i(0);
			case "floatbobstrength" -> a.floatBobStrength = d(0);
			case "floatbobfactor" -> a.floatBobFactor = d(0);
			case "args" -> { for (int i = 0; i < 5; i++) a.args[i] = i(i); a.bARGSDEFINED = true; }
			case "dropitem" -> {
				if (!cls.info.containsKey("ownDrops")) { cls.info.put("ownDrops", true); cls.info.put("drops", null); }
				DropItem di = new DropItem();
				di.name = name(0);
				di.probability = n() > 1 ? i(1) : 255;
				di.amount = n() > 2 ? i(2) : -1;
				if (di.name.equals("none")) return true;
				DropItem first = (DropItem) cls.info.get("drops");
				if (first == null) cls.info.put("drops", di);
				else { while (first.next != null) first = first.next; first.next = di; }
			}
			case "renderstyle" -> a.renderStyle = style(s(0));
			case "defaultalpha" -> a.alpha = 0.6;
			case "translation" -> {
				List<String> parts = new ArrayList<>();
				for (int i = 0; i < n(); i++) parts.add(s(i));
				a.translation = n() == 1 && parts.getFirst().equalsIgnoreCase("none") ? 0 : Translations.id(String.join(";", parts));
			}
			case "stencilcolor" -> a.fillcolor = color(0);
			case "bloodcolor" -> { a.bloodColor = color(0); a.bloodTranslation = Translations.id("blood:" + a.bloodColor); }
			case "bloodtype" -> { for (int i = 0; i < 3; i++) setName("bloodtype" + (i == 0 ? "" : String.valueOf(i + 1)), i < n() ? name(i) : i == 0 ? "none" : name(0)); }
			case "bouncetype" -> bounce(name(0));
			case "bouncefactor" -> a.bouncefactor = Math.clamp(d(0), 0, 1);
			case "wallbouncefactor" -> a.wallbouncefactor = Math.clamp(d(0), 0, 1);
			case "damagetype" -> a.damageType = name(0).equals("normal") ? "none" : name(0);
			case "paintype" -> a.painType = name(0).equals("normal") ? "none" : name(0);
			case "deathtype" -> a.deathType = name(0).equals("normal") ? "none" : name(0);
			case "damagefactor" -> {
				if (n() == 1) a.damageFactor = d(0);
				else factor("damagefactors", name(0).equals("normal") ? "none" : name(0), d(1));
			}
			case "decal" -> cls.info.put("decal", s(0));
			case "poisondamage" -> { a.poisonDamage = i(0); a.poisonDuration = n() > 1 ? i(1) : Integer.MIN_VALUE; a.poisonPeriod = n() > 2 ? i(2) : 0; }
			case "gravity" -> a.gravity = d(0);
			case "spriteangle" -> a.spriteAngle = d(0);
			case "friction" -> a.friction = d(0);
			case "inventory.icon", "inventory.althudicon" -> set(n.substring(10), 0);
			case "inventory.defmaxamount" -> setInt("maxamount", 25);
			case "inventory.restrictedto", "inventory.forbiddento", "inventory.pickupannouncerentry" -> { }
			case "weapon.defaultkickback" -> setInt("kickback", 100);
			case "weapon.bobstyle" -> setInt("bobstyle", List.of("normal", "inverse", "alpha", "inversealpha", "smooth", "inversesmooth").indexOf(name(0)));
			case "weapon.preferredskin" -> { }
			case "powerup.color" -> {
				String c = name(0);
				if (c.equals("inversemap") || c.equals("goldmap") || c.equals("redmap") || c.equals("greenmap") || c.equals("bluemap")) { cls.info.put("specialcolormap", c); setInt("blendcolor", 0); }
				else { int rgb = color(0); setInt("blendcolor", (n() > 1 ? (int) (255 * d(1)) & 255 : 85) << 24 | rgb & 0xffffff); }
			}
			case "powerup.colormap" -> {
				double[] m = new double[n()];
				for (int i = 0; i < m.length; i++) m[i] = d(i);
				cls.info.put("colormap", m);
				setInt("blendcolor", 0);
			}
			case "powerup.duration" -> setInt("effecttics", i(0) >= 0 ? i(0) : -i(0) * 35);
			case "powerup.type" -> {
				ZClass c = cls.scripts.find(s(0));
				if (c == null || !c.isA("powerup")) c = cls.scripts.find("power" + s(0));
				if (c == null) throw Parser.error(p.lexer(), p.pos(), "unknown powerup " + s(0));
				o.getClass().getField(cls.field("poweruptype").jname()).set(o, c);
			}
			case "player.displayname", "player.soundclass", "player.face", "player.scoreicon", "player.crouchsprite", "player.colorsetfile", "player.colorset", "player.clearcolorset", "player.colorrange", "player.spawnclass",
				"player.preferredskin" -> cls.info.put(n, s(0));
			case "player.forwardmove" -> { setDouble("forwardmove1", d(0)); setDouble("forwardmove2", d(n() > 1 ? 1 : 0)); }
			case "player.sidemove" -> { setDouble("sidemove1", d(0)); setDouble("sidemove2", d(n() > 1 ? 1 : 0)); }
			case "player.damagescreencolor" -> cls.info.put("damagecolor", color(0));
			case "player.hexenarmor" -> { }
			case "player.startitem" -> {
				if (!cls.info.containsKey("startitems")) cls.info.put("startitems", new ArrayList<DropItem>());
				DropItem di = new DropItem();
				di.name = name(0);
				di.amount = n() > 1 ? i(1) : 1;
				@SuppressWarnings("unchecked") List<DropItem> l = (List<DropItem>) cls.info.get("startitems");
				l.add(di);
			}
			case "player.weaponslot" -> {
				List<String> l = new ArrayList<>();
				for (int i = 1; i < n(); i++) l.add(name(i));
				this.<List<String>>own("weaponslots").put(String.valueOf(i(0)), l);
			}
			case "morphprojectile.playerclass", "morphprojectile.monsterclass", "morphprojectile.duration", "morphprojectile.morphstyle", "morphprojectile.morphflash", "morphprojectile.unmorphflash", "powermorph.playerclass",
				"powermorph.monsterclass", "powermorph.morphstyle", "powermorph.morphflash", "powermorph.unmorphflash", "dynamiclight.type" -> { }
			default -> { return false; }
		}
		return true;
	}

	private int color(int i) {
		if (n() - i >= 3 && val(i, null) instanceof Number) return i(i) << 16 | i(i + 1) << 8 | i(i + 2);
		Object v = val(i, null);
		return v instanceof Number x ? x.intValue() : Rt.color((String) v);
	}

	private void setInt(String f, int v) throws ReflectiveOperationException { o.getClass().getField(cls.field(f).jname()).setInt(o, v); }
	private void setDouble(String f, double v) throws ReflectiveOperationException { o.getClass().getField(cls.field(f).jname()).setDouble(o, v); }
	private void setName(String f, String v) throws ReflectiveOperationException { o.getClass().getField(cls.field(f).jname()).set(o, v); }
}

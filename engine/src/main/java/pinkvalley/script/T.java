package pinkvalley.script;

import java.lang.constant.ClassDesc;
import java.lang.classfile.TypeKind;
import pinkvalley.core.Vec2;
import pinkvalley.core.Vec3;

/** A static type in the scripts. */
public record T(K k, ZClass c, T elem, int size) {
	public enum K { VOID, BOOL, INT, UINT, DOUBLE, STRING, NAME, SOUND, COLOR, TEXTURE, SPRITE, TRANSLATION, VEC2, VEC3, STATE, LABEL, NULL, OBJ, STRUCT, CLASS, ARRAY, LIST, MAP, OTHER }

	static T of(K k) { return new T(k, null, null, 0); }
	public static final T VOID = of(K.VOID), BOOL = of(K.BOOL), INT = of(K.INT), UINT = of(K.UINT), DOUBLE = of(K.DOUBLE), STRING = of(K.STRING), NAME = of(K.NAME),
		SOUND = of(K.SOUND), COLOR = of(K.COLOR), TEXTURE = of(K.TEXTURE), VEC2 = of(K.VEC2), VEC3 = of(K.VEC3), STATE = of(K.STATE), LABEL = of(K.LABEL), NULL = of(K.NULL), OTHER = of(K.OTHER);

	boolean ints() {
		return switch (k) { case BOOL, INT, UINT, COLOR, SPRITE, TRANSLATION -> true; default -> false; };
	}

	boolean number() { return ints() || k == K.DOUBLE; }
	boolean text() { return k == K.STRING || k == K.NAME || k == K.SOUND || k == K.TEXTURE; }
	boolean ref() { return !number() && k != K.VOID; }

	TypeKind kind() { return k == K.VOID ? TypeKind.VOID : k == K.DOUBLE ? TypeKind.DOUBLE : ints() ? TypeKind.INT : TypeKind.REFERENCE; }

	/** Java class of a value in fields, locals and signatures. Script classes are erased to their nearest Java ancestor. */
	Class<?> java() {
		return switch (k) {
			case VOID -> void.class;
			case BOOL -> boolean.class;
			case INT, UINT, COLOR, SPRITE, TRANSLATION -> int.class;
			case DOUBLE -> double.class;
			case STRING, NAME, SOUND, TEXTURE -> String.class;
			case VEC2 -> Vec2.class;
			case VEC3 -> Vec3.class;
			case STATE -> State.class;
			case CLASS -> ZClass.class;
			case OBJ, STRUCT -> c.javaBase();
			case ARRAY -> elem.java().arrayType();
			case LIST -> ZList.class;
			case MAP -> java.util.HashMap.class;
			default -> Object.class;
		};
	}

	static ClassDesc desc(Class<?> c) { return c.describeConstable().orElseThrow(); }

	@Override public String toString() { return k.name().toLowerCase() + (c != null ? " " + c.displayName : elem != null ? " of " + elem : ""); }
	@Override public boolean equals(Object o) { return o instanceof T t && t.k == k && t.c == c && t.size == size && java.util.Objects.equals(t.elem, elem); }
	@Override public int hashCode() { return k.hashCode() + 31 * System.identityHashCode(c); }
}

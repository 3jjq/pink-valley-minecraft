package pinkvalley.client.render;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.platform.BlendOp;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import pinkvalley.core.Line;
import pinkvalley.core.Sector;
import pinkvalley.view.Looks;
import pinkvalley.view.Mesh;
import pinkvalley.view.Scene;
import pinkvalley.view.Skin;
import pinkvalley.view.Sky;
import pinkvalley.view.Things;
import pinkvalley.view.View;

/** Draws a Scene into its own picture, with nothing but Minecraft's graphics interface. */
public final class Painter implements AutoCloseable {
	private static final VertexFormat FORMAT = VertexFormat.builder(0).addAttribute("Position", GpuFormat.RGB32_FLOAT).addAttribute("UV", GpuFormat.RG32_FLOAT)
		.addAttribute("Color", GpuFormat.RGBA8_UNORM).addAttribute("Fog", GpuFormat.RGBA8_UNORM).addAttribute("Light", GpuFormat.RG32_FLOAT)
		.addAttribute("GlowTop", GpuFormat.RGBA8_UNORM).addAttribute("GlowBottom", GpuFormat.RGBA8_UNORM).addAttribute("GlowDist", GpuFormat.RG32_FLOAT).build();
	private static final int CAMERA_SIZE = 112;
	/** One step of GZDoom's 24 bit depth buffer times its bias of 128. */
	private static final float NEARER = 128f / (1 << 24);

	private static final Map<Skin.Style, RenderPipeline> PIPELINES = new HashMap<>();
	private static final RenderPipeline DOME, FLAT, WINDOW, MIRROR;
	static {
		BlendFunction clear = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ZERO, BlendFactor.ONE);
		BlendFunction add = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE);
		BlendFunction subtract = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendOp.REVERSE_SUBTRACT, BlendFactor.ZERO, BlendFactor.ONE, BlendOp.ADD);
		BlendFunction multiply = new BlendFunction(BlendFactor.ZERO, BlendFactor.SRC_COLOR, BlendFactor.ZERO, BlendFactor.ONE);
		for (Skin.Style s : Skin.Style.values()) {
			String name = s.name().toLowerCase(java.util.Locale.ROOT);
			BlendFunction blend = switch (s) {
				case CLEAR, DECAL -> clear;
				case ADD, DECAL_ADD -> add;
				case SUBTRACT -> subtract;
				case MULTIPLY -> multiply;
				default -> null;
			};
			boolean near = s == Skin.Style.NEAR || s == Skin.Style.THING_NEAR || s == Skin.Style.DECAL || s == Skin.Style.DECAL_ADD, onesided = s == Skin.Style.SOLID || s == Skin.Style.NEAR || s == Skin.Style.SKY;
			PIPELINES.put(s, pipeline(name, "scene", blend, blend == null, s == Skin.Style.SKY ? ColorTargetState.WRITE_NONE : ColorTargetState.WRITE_ALL, onesided, true, near ? "NEAR" : null, blend == null ? "SOLID" : null));
		}
		DOME = pipeline("dome", "scene", clear, false, ColorTargetState.WRITE_ALL, false, false);
		FLAT = pipeline("flat", "scene", clear, false, ColorTargetState.WRITE_ALL, false, false);
		WINDOW = pipeline("window", "window", null, true, ColorTargetState.WRITE_ALL, true, true);
		MIRROR = pipeline("mirror", "window", null, true, ColorTargetState.WRITE_ALL, true, true, "MIRROR");
	}

	private static RenderPipeline pipeline(String name, String fragment, BlendFunction blend, boolean writeDepth, int mask, boolean cull, boolean test, String... defines) {
		var b = RenderPipeline.builder().withLocation(id("pipeline/" + name)).withVertexShader(id("core/scene")).withFragmentShader(id("core/" + fragment));
		for (String d : defines) if (d != null) b.withShaderDefine(d);
		var layout = BindGroupLayout.builder().withUniform("Camera", UniformType.UNIFORM_BUFFER).withSampler("Picture");
		if (fragment.equals("scene")) layout.withSampler("Bright");
		b.withBindGroupLayout(layout.build()).withVertexBinding(0, FORMAT).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(cull)
			.withColorTargetState(new ColorTargetState(Optional.ofNullable(blend), GpuFormat.RGBA8_UNORM, mask))
			.withDepthStencilState(new DepthStencilState(test ? CompareOp.GREATER_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS, writeDepth));
		return b.build();
	}

	private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("pinkvalley", path); }

	private static final class Stored {
		GpuBuffer buffer;
		int version = -1, size;
	}

	private record Piece(Skin skin, GpuBufferSlice buffer, int first, int count) {}

	private final Looks looks;
	private final Pictures pictures;
	private final Map<Mesh, Stored> stored = new java.util.IdentityHashMap<>();
	private final GpuSampler[] samplers = new GpuSampler[4];
	/** One picture per depth of mirrors in mirrors, more when several are seen at once. */
	private final List<RenderTarget> spare = new ArrayList<>();
	private RenderTarget target, before;
	private double tics;

	public Painter(Looks looks) {
		this.looks = looks;
		pictures = new Pictures(looks);
		for (int i = 0; i < 4; i++) samplers[i] = RenderSystem.getDevice().createSampler((i & 1) != 0 ? AddressMode.CLAMP_TO_EDGE : AddressMode.REPEAT, (i & 2) != 0 ? AddressMode.CLAMP_TO_EDGE : AddressMode.REPEAT, FilterMode.NEAREST, FilterMode.NEAREST, 1, OptionalDouble.empty());
	}

	public GpuSampler sampler() { return samplers[3]; }

	/** The finished picture. */
	public GpuTextureView picture() { return target.getColorTextureView(); }

	/** Keeps the last picture and draws the next ones into another. */
	public void keep() {
		forget();
		before = target;
		target = null;
	}
	/** The kept picture, or null. */
	public GpuTextureView kept() { return before == null ? null : before.getColorTextureView(); }
	public void forget() {
		if (before != null) before.destroyBuffers();
		before = null;
	}

	private RenderTarget borrow(int width, int height) {
		if (!spare.isEmpty()) return spare.removeLast();
		return new TextureTarget("Pink Valley", width, height, true, GpuFormat.RGBA8_UNORM);
	}

	/** Draws the level at "t" between two tics. */
	public void draw(Scene scene, View view, List<Things.Hand> hands, int width, int height, double t) {
		if (target == null || target.width != width || target.height != height) {
			closeTargets();
			target = borrow(width, height);
		}
		tics = scene.level.maptime + t;
		stored.keySet().removeIf(m -> {
			if (scene.world.fixed.containsValue(m)) return false;
			stored.get(m).buffer.close();
			return true;
		});
		scene(scene, view, target, width, height, hands);
	}

	/** View and projection of GZDoom's hardware renderer: x and y of the map lie flat, heights are stretched by 1.2. */
	private static Matrix4f matrix(View v, int width, int height, boolean turnOnly) {
		double aspect = (double) width / height, ratio = Math.max(aspect, 4 / 3.0) > 1.3 ? 4 / 3.0 : 1;
		double pitch = Math.toRadians(v.pitch()), up = Math.sin(pitch) * 1.2;
		float fovy = (float) (2 * Math.atan(Math.tan(Math.toRadians(v.fov()) / 2) / ratio));
		// Near and far are swapped, as everywhere in Minecraft.
		Matrix4f m = new Matrix4f().setPerspective(fovy, (float) aspect, 65536, 5, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne());
		m.rotateZ((float) Math.toRadians(v.roll())).rotateX((float) Math.asin(up / Math.hypot(Math.cos(pitch), up))).rotateY((float) Math.toRadians(270 - v.yaw()));
		if (!turnOnly) m.translate((float) v.x(), (float) (-v.z() * 1.2), (float) -v.y());
		return m.scale(-1, 1.2f, 1);
	}

	private GpuBufferSlice camera(Matrix4f m, View v, int width, int height) {
		ByteBuffer b = ByteBuffer.allocateDirect(CAMERA_SIZE).order(ByteOrder.nativeOrder());
		m.get(0, b);
		b.position(64);
		b.putFloat((float) v.x()).putFloat((float) v.z()).putFloat((float) v.y()).putFloat(40);
		Line l = v.clip();
		if (l == null) b.putFloat(0).putFloat(0).putFloat(1);
		else b.putFloat((float) l.dy).putFloat((float) -l.dx).putFloat((float) (l.v1.y * l.dx - l.v1.x * l.dy));
		b.putFloat(v.extraLight() / 255f);
		b.putFloat((float) (tics / 35 % 8)).putFloat(width).putFloat(height).putFloat(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? NEARER : 2 * NEARER);
		b.flip();
		return encoder().transientMemory().uploadGpu(b, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment(), GpuBuffer.USAGE_UNIFORM);
	}

	private static CommandEncoder encoder() { return RenderSystem.getDevice().createCommandEncoder(); }

	private static ByteBuffer bytes(Mesh m) {
		ByteBuffer b = MemoryUtil.memAlloc(m.size * Mesh.BYTES);
		b.asIntBuffer().put(m.data, 0, m.size * Mesh.INTS);
		return b;
	}

	/** Sends a mesh for this frame only. */
	private static GpuBufferSlice once(Mesh m) {
		ByteBuffer b = bytes(m);
		try {
			return encoder().transientMemory().uploadGpu(b, 4, GpuBuffer.USAGE_VERTEX);
		} finally {
			MemoryUtil.memFree(b);
		}
	}

	/** Keeps a mesh on the card and sends it again only when it changed. */
	private GpuBufferSlice keep(Mesh m) {
		Stored s = stored.computeIfAbsent(m, k -> new Stored());
		if (s.version != m.version) {
			ByteBuffer b = bytes(m);
			try {
				if (s.buffer != null && s.size != m.size) {
					s.buffer.close();
					s.buffer = null;
				}
				if (s.buffer == null) s.buffer = RenderSystem.getDevice().createBuffer(() -> "Pink Valley rooms", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, b);
				else encoder().writeToBuffer(s.buffer.slice(), b);
			} finally {
				MemoryUtil.memFree(b);
			}
			s.version = m.version;
			s.size = m.size;
		}
		return s.buffer.slice();
	}

	private void scene(Scene scene, View view, RenderTarget to, int width, int height, List<Things.Hand> hands) {
		Scene.Shot shot = scene.shot(view);
		// What mirrors show comes first, because only one picture can be painted at a time.
		Map<Scene.Window, RenderTarget> behind = new LinkedHashMap<>();
		for (Scene.Window w : shot.windows) {
			RenderTarget r = borrow(width, height);
			scene(scene, w.view(), r, width, height, null);
			behind.put(w, r);
		}
		List<Piece> solid = new ArrayList<>(), marks = new ArrayList<>(), clear = new ArrayList<>(), sky = new ArrayList<>();
		scene.world.fixed.forEach((k, m) -> { if (m.size > 0) (k.style() == Skin.Style.SKY ? sky : solid).add(new Piece(k, keep(m), 0, m.size)); });
		scene.world.moving.forEach((k, m) -> { if (m.size > 0) (k.style() == Skin.Style.SKY ? sky : solid).add(new Piece(k, once(m), 0, m.size)); });
		shot.solid.forEach((k, m) -> { if (m.size > 0) (k.style() == Skin.Style.DECAL || k.style() == Skin.Style.DECAL_ADD ? marks : solid).add(new Piece(k, once(m), 0, m.size)); });
		if (!shot.runs.isEmpty()) {
			GpuBufferSlice b = once(shot.sorted);
			for (Scene.Run r : shot.runs) clear.add(new Piece(r.skin(), b, r.first(), r.count()));
		}
		solid.sort((a, b) -> a.skin.style().compareTo(b.skin.style()));
		Map<Scene.Window, GpuBufferSlice> holes = new HashMap<>();
		for (Scene.Window w : shot.windows) holes.put(w, once(w.hole()));
		Sector around = scene.level.sectorAt(view.x(), view.y());
		Sky dome = Sky.of(looks.now(looks.wall(scene.level.sky1), tics));
		GpuBufferSlice caps = keepSky(dome.caps), ring = keepSky(dome.dome);
		GpuBufferSlice camera = camera(matrix(view, width, height, false), view, width, height), still = camera(matrix(view, width, height, true), new View(0, 0, 0, 0, 0, 0, 90, null, null, 0, 0), width, height);
		GpuBufferSlice skyFog = null;
		if (scene.level.skyFog > 0 && around.fadeColor != 0) skyFog = once(cover(scene.level.skyFog, around.fadeColor));
		GpuBufferSlice screen = camera(new Matrix4f(), new View(0, 0, 0, 0, 0, 0, 90, null, null, 0, 0), width, height);
		List<Piece> weapon = new ArrayList<>();
		if (hands != null) for (Things.Hand h : hands) weapon.add(new Piece(h.skin(), once(hand(h, width, height)), 0, 6));
		// Pictures must reach the card before painting starts.
		for (List<Piece> l : List.of(solid, marks, clear, weapon)) for (Piece p : l) pictures.get(looks.now(p.skin.texture(), tics), p.skin.translation());
		pictures.get(dome.skin.texture(), 0);

		try (RenderPass p = encoder().createRenderPass(() -> "Pink Valley", to.getColorTextureView(), Optional.of(new Vector4f(0, 0, 0, 1)), to.getDepthTextureView(), OptionalDouble.of(0))) {
			begin(p, DOME, still);
			part(p, new Piece(new Skin(null, 0, Skin.Style.CLEAR, 0), caps, 0, dome.caps.size));
			part(p, new Piece(dome.skin, ring, 0, dome.dome.size));
			if (skyFog != null) {
				begin(p, FLAT, screen);
				part(p, new Piece(new Skin(null, 0, Skin.Style.CLEAR, 0), skyFog, 0, 6));
			}
			paint(p, sky, camera);
			for (var e : behind.entrySet()) {
				begin(p, e.getKey().flip() ? MIRROR : WINDOW, camera);
				p.bindTexture("Picture", e.getValue().getColorTextureView(), samplers[3]);
				p.setVertexBuffer(0, holes.get(e.getKey()));
				p.draw(e.getKey().hole().size, 1, 0, 0);
			}
			paint(p, solid, camera);
			paint(p, marks, camera);
			paint(p, clear, camera);
			if (!weapon.isEmpty()) {
				begin(p, FLAT, screen);
				for (Piece w : weapon) part(p, w);
			}
		}
		spare.addAll(behind.values());
	}

	private final Map<Mesh, GpuBuffer> skies = new java.util.IdentityHashMap<>();

	private GpuBufferSlice keepSky(Mesh m) {
		return skies.computeIfAbsent(m, k -> {
			ByteBuffer b = bytes(k);
			try {
				return RenderSystem.getDevice().createBuffer(() -> "Pink Valley sky", GpuBuffer.USAGE_VERTEX, b);
			} finally {
				MemoryUtil.memFree(b);
			}
		}).slice();
	}

	private static void begin(RenderPass p, RenderPipeline line, GpuBufferSlice camera) {
		p.setPipeline(line);
		p.setUniform("Camera", camera);
	}

	private void paint(RenderPass p, List<Piece> pieces, GpuBufferSlice camera) {
		Skin.Style last = null;
		for (Piece i : pieces) {
			if (i.skin.style() != last) begin(p, PIPELINES.get(last = i.skin.style()), camera);
			part(p, i);
		}
	}

	private void part(RenderPass p, Piece i) {
		var t = looks.now(i.skin.texture(), tics);
		p.bindTexture("Picture", pictures.get(t, i.skin.translation()), samplers[i.skin.clamp()]);
		p.bindTexture("Bright", i.skin.style().sorted() && i.skin.style() != Skin.Style.ADD ? pictures.black() : pictures.bright(t), samplers[i.skin.clamp()]);
		p.setVertexBuffer(0, i.buffer);
		p.draw(i.count, 1, i.first, 0);
	}

	/** Two triangles in screen coordinates from -1 to 1. */
	private static Mesh rectangle(double[] xy, double u1, double u2, int color) { return Things.screen(xy, u1, u2, color); }

	private static Mesh cover(int alpha, int color) { return rectangle(new double[] {-1, -1, 1, -1, 1, 1, -1, 1}, 0, 1, alpha << 24 | color); }

	private static Mesh hand(Things.Hand h, int width, int height) {
		double[] xy = new double[8];
		for (int i = 0; i < 8; i += 2) {
			xy[i] = 2 * h.xy()[i] / width - 1;
			xy[i + 1] = 1 - 2 * h.xy()[i + 1] / height;
		}
		return rectangle(xy, h.u1(), h.u2(), h.color());
	}

	private void closeTargets() {
		if (target != null) target.destroyBuffers();
		target = null;
		spare.forEach(RenderTarget::destroyBuffers);
		spare.clear();
	}

	@Override public void close() {
		closeTargets();
		forget();
		stored.values().forEach(s -> s.buffer.close());
		skies.values().forEach(GpuBuffer::close);
		for (GpuSampler s : samplers) s.close();
		pictures.close();
	}
}

package pinkvalley.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import pinkvalley.client.render.Painter;
import pinkvalley.core.Flash;
import pinkvalley.core.Globals;

/** The game fills the whole window. Escape pauses it. */
public final class PlayScreen extends Screen {
	/** Client game tests set this: no real time, no real mouse, tics only on demand. */
	public static boolean byHand;
	private static final int NORMAL = 212993, HIDDEN = 212995;

	private enum Key {
		FORWARD(0), BACK(0), LEFT(0), RIGHT(0), RUN(0), ATTACK(1), ALT_ATTACK(1 << 5), USE(1 << 1), JUMP(1 << 2), CROUCH(1 << 3);
		final int bit;
		Key(int bit) { this.bit = bit; }
	}

	private final Screen back;
	private final String map;
	private final CompletableFuture<Game.Original> loading;
	private final Map<Key, Integer> held = new EnumMap<>(Key.class);
	/** Keys that went down and up again before a tic saw them. */
	private final Set<Key> tapped = EnumSet.noneOf(Key.class);
	private Game game;
	private boolean paused, alwaysRun, crouch, grabbed;
	private double mouseX, mouseY;
	private long last;

	PlayScreen(Screen back, String map, CompletableFuture<Game.Original> loading) {
		super(Component.translatable("pinkvalley.title"));
		this.back = back;
		this.map = map;
		this.loading = loading;
	}

	/** Null while loading. */
	public Game game() { return game; }

	@Override protected void init() {
		if (!paused) return;
		addRenderableWidget(Button.builder(Component.translatable("menu.returnToGame"), b -> pause(false)).bounds(width / 2 - 102, height / 2 - 24, 204, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("pinkvalley.leave"), b -> onClose()).bounds(width / 2 - 102, height / 2 + 4, 204, 20).build());
	}

	private void pause(boolean on) {
		paused = on;
		held.clear();
		tapped.clear();
		grab(!on);
		rebuildWidgets();
	}

	private void grab(boolean on) {
		if (byHand || on == grabbed || on && !minecraft.isWindowActive()) return;
		grabbed = on;
		mouseX = minecraft.mouseHandler.xpos();
		mouseY = minecraft.mouseHandler.ypos();
		InputConstants.grabOrReleaseMouse(minecraft.getWindow(), on ? HIDDEN : NORMAL, mouseX, mouseY);
	}

	/** Minecraft's own music waits until the game is over. */
	@Override public void tick() { minecraft.getMusicManager().stopPlaying(); }

	@Override public boolean shouldCloseOnEsc() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g, int x, int y, float a) {}

	@Override public void extractRenderState(GuiGraphicsExtractor g, int x, int y, float a) {
		g.fill(0, 0, width, height, 0xff000000);
		if (game == null) {
			if (!loading.isDone()) {
				g.centeredText(font, Component.translatable("pinkvalley.loading"), width / 2, height / 2 - 4, 0xff808080);
				return;
			}
			game = new Game(loading.join(), map);
			last = System.nanoTime();
			grab(true);
		}
		if (!byHand && !paused && !minecraft.isWindowActive()) pause(true);
		look();
		long now = System.nanoTime();
		double passed = (now - last) / 1e9;
		last = now;
		if (!byHand && !paused) {
			send();
			if (game.melt != null) game.melt(passed);
			else if (game.advance(passed)) tapped.clear();
			// The time it took to load a level must not cut the melting short.
			if (game.melt != null && System.nanoTime() - now > 100_000_000) last = System.nanoTime();
		}
		if (game.over != null) {
			finish(new AlertScreen(() -> minecraft.gui.setScreen(back), Component.translatable("pinkvalley.title"), Component.translatable("pinkvalley.unfinished")));
			return;
		}
		game.hear(minecraft.options.getFinalSoundSourceVolume(SoundSource.MASTER), minecraft.options.getFinalSoundSourceVolume(SoundSource.MUSIC), paused || game.melt != null, !byHand && !minecraft.isWindowActive());
		var window = minecraft.getWindow();
		Painter p = game.draw(window.getWidth(), window.getHeight());
		// The rows of a render target start at the bottom.
		g.blit(p.picture(), p.sampler(), 0, 0, width, height, 0, 1, 1, 0);
		g.fill(0, 0, width, height, Flash.of(Globals.players[0]));
		if (game.melt != null && p.kept() != null) melting(g, p, window.getWidth(), window.getHeight());
		if (paused) {
			g.fill(0, 0, width, height, 0x90000000);
			super.extractRenderState(g, x, y, a);
		}
	}

	private void melting(GuiGraphicsExtractor g, Painter p, int w, int h) {
		g.pose().pushMatrix();
		// Strips of whole pixels, whatever size Minecraft's menus have.
		g.pose().scale((float) width / w, (float) height / h);
		int n = game.melt.length;
		for (int i = 0; i < n; i++) {
			int left = i * w / n, right = (i + 1) * w / n, top = (int) (Math.max(0, game.melt[i]) * h / 200);
			if (top < h && right > left) g.blit(p.kept(), p.sampler(), left, top, right, h, (float) left / w, (float) right / w, 1, (float) top / h);
		}
		g.pose().popMatrix();
	}

	/** Every frame, so that looking around has no delay. */
	private void look() {
		if (!grabbed) return;
		double x = minecraft.mouseHandler.xpos(), y = minecraft.mouseHandler.ypos();
		Options o = minecraft.options;
		// The strength of Minecraft's own mouse setting, without any acceleration.
		double s = o.sensitivity().get() * 0.6 + 0.2, by = s * s * s * 8 * 0.15;
		game.turn -= (x - mouseX) * by * (o.invertMouseX().get() ? -1 : 1);
		game.tilt += (y - mouseY) * by * (o.invertMouseY().get() ? -1 : 1);
		mouseX = x;
		mouseY = y;
	}

	private boolean down(Key k) { return held.containsKey(k) || tapped.contains(k); }

	/** Hands the keys to the simulation. */
	private void send() {
		boolean run = down(Key.RUN) != alwaysRun;
		game.forward = ((down(Key.FORWARD) ? 1 : 0) - (down(Key.BACK) ? 1 : 0)) * (run ? 0x3200 : 0x1900);
		game.side = ((down(Key.RIGHT) ? 1 : 0) - (down(Key.LEFT) ? 1 : 0)) * (run ? 0x2800 : 0x1800);
		game.buttons = run ? 1 << 25 : 0;
		for (Key k : new Key[] {Key.ATTACK, Key.ALT_ATTACK, Key.USE, Key.JUMP}) if (down(k)) game.buttons |= k.bit;
		if (crouch) game.buttons |= Key.CROUCH.bit;
		if (down(Key.JUMP)) crouch = false;
	}

	/** A tic with the keys that are held now, for tests. */
	public void step() {
		send();
		game.tick();
		tapped.clear();
	}

	private Key key(KeyEvent e) {
		Options o = minecraft.options;
		if (o.keyUp.matches(e)) return Key.FORWARD;
		if (o.keyDown.matches(e)) return Key.BACK;
		if (o.keyLeft.matches(e)) return Key.LEFT;
		if (o.keyRight.matches(e)) return Key.RIGHT;
		if (o.keyJump.matches(e)) return Key.JUMP;
		if (o.keyShift.matches(e)) return Key.RUN;
		return e.key() == InputConstants.KEY_E ? Key.USE : null;
	}

	@Override public boolean keyPressed(KeyEvent e) {
		if (game == null) return true;
		if (e.key() == InputConstants.KEY_ESCAPE) {
			pause(!paused);
			return true;
		}
		if (paused) return super.keyPressed(e);
		Key k = key(e);
		// Holding a key repeats the event.
		if (k != null && held.put(k, e.key()) == null) tapped.add(k);
		else if (e.key() == InputConstants.KEY_X) crouch = !crouch;
		else if (e.key() == InputConstants.KEY_CAPSLOCK) alwaysRun = !alwaysRun;
		else if (e.key() >= InputConstants.KEY_0 && e.key() <= InputConstants.KEY_9) game.slot = e.key() - InputConstants.KEY_0;
		return true;
	}

	@Override public boolean keyReleased(KeyEvent e) {
		held.values().removeIf(k -> k == e.key());
		return true;
	}

	@Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		if (paused || game == null) return super.mouseClicked(e, twice);
		grab(true);
		Key k = e.button() == 0 ? Key.ATTACK : e.button() == 1 ? Key.ALT_ATTACK : null;
		if (k != null && held.put(k, -1 - e.button()) == null) tapped.add(k);
		return true;
	}

	@Override public boolean mouseReleased(MouseButtonEvent e) {
		held.values().removeIf(k -> k == -1 - e.button());
		return paused && super.mouseReleased(e);
	}

	@Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
		if (game != null && !paused && dy != 0) game.slot = dy > 0 ? 11 : 10;
		return true;
	}

	private void finish(Screen next) {
		grab(false);
		minecraft.gui.setScreen(next);
	}

	@Override public void onClose() { finish(back); }

	@Override public void removed() {
		grab(false);
		if (game != null) game.close();
		game = null;
	}

	static void open(Minecraft mc, Screen back, String map, CompletableFuture<Game.Original> loading) { mc.gui.setScreen(new PlayScreen(back, map, loading)); }
}

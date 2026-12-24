package pinkvalley.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import pinkvalley.client.PlayScreen;

/** Notice, missing files, damaged file and good files, all through the real title screen. */
public final class MenuTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext c) {
		String real = System.getProperty("pinkvalley.dir");
		Path empty = FabricLoader.getInstance().getGameDir().resolve("empty");
		try {
			Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve("pinkvalley-notice-read"));
			Files.createDirectories(empty);
			for (String n : new String[] {"THE_PINK_VALLEY_ENG.pk3", "freedoom2.wad"}) Files.deleteIfExists(empty.resolve(n));
			System.setProperty("pinkvalley.dir", empty.toString());
			c.waitForScreen(TitleScreen.class);
			c.takeScreenshot("1-title");
			c.clickScreenButton("pinkvalley.title");
			c.waitForScreen(AlertScreen.class);
			c.takeScreenshot("2-notice");
			c.clickScreenButton("pinkvalley.notice.ok");
			c.waitForScreen(AlertScreen.class);
			expect(c, "pinkvalley.files.title");
			c.takeScreenshot("3-missing");
			c.clickScreenButton("gui.back");
			c.waitForScreen(TitleScreen.class);
			Files.writeString(empty.resolve("THE_PINK_VALLEY_ENG.pk3"), "not a zip");
			Files.writeString(empty.resolve("freedoom2.wad"), "not a wad file at all");
			c.clickScreenButton("pinkvalley.title");
			expect(c, "pinkvalley.files.title");
			c.takeScreenshot("4-damaged-wad");
			c.clickScreenButton("gui.back");
			c.waitForScreen(TitleScreen.class);
			Files.copy(Path.of(real, "freedoom2.wad"), empty.resolve("freedoom2.wad"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			c.clickScreenButton("pinkvalley.title");
			expect(c, "pinkvalley.files.title");
			c.takeScreenshot("5-damaged-pk3");
			c.clickScreenButton("gui.back");
			System.setProperty("pinkvalley.dir", real);
			c.waitForScreen(TitleScreen.class);
			PlayScreen.byHand = true;
			c.clickScreenButton("pinkvalley.title");
			c.waitForScreen(PlayScreen.class);
			c.setScreen(TitleScreen::new);
		} catch (IOException e) {
			throw new AssertionError(e);
		} finally {
			System.setProperty("pinkvalley.dir", real);
		}
	}

	private static void expect(ClientGameTestContext c, String key) {
		c.waitForScreen(AlertScreen.class);
		String title = c.computeOnClient(mc -> mc.gui.screen().getTitle().getString()), wanted = net.minecraft.network.chat.Component.translatable(key).getString();
		if (!title.equals(wanted)) throw new AssertionError("Expected '" + wanted + "' but the screen says '" + title + "'");
	}
}

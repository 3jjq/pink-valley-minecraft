package pinkvalley.client;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pinkvalley.loader.GameData;
import pinkvalley.loader.LoadException;

public final class PinkValleyClient implements ClientModInitializer {
	static final Logger LOG = LoggerFactory.getLogger("pinkvalley");

	private static CompletableFuture<Game.Original> original;

	@Override
	public void onInitializeClient() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof TitleScreen) Screens.getWidgets(screen).add(Button.builder(Component.translatable("pinkvalley.title"), b -> enter(mc)).bounds(6, 6, 110, 20).build());
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("pinkvalley").executes(c -> {
			Minecraft mc = c.getSource().getClient();
			// The chat closes after the command, so open our screen one step later.
			mc.schedule(() -> enter(mc));
			return 1;
		})));
	}

	static void enter(Minecraft mc) {
		Screen back = mc.gui.screen();
		Path seen = FabricLoader.getInstance().getConfigDir().resolve("pinkvalley-notice-read");
		if (!java.nio.file.Files.exists(seen)) {
			mc.gui.setScreen(new AlertScreen(() -> {
				try {
					java.nio.file.Files.writeString(seen, "");
				} catch (IOException e) {
					LOG.warn("The notice will be shown again next time", e);
				}
				mc.gui.setScreen(back);
				enter(mc);
			}, Component.translatable("pinkvalley.notice.title"), Component.translatable("pinkvalley.notice.text"), Component.translatable("pinkvalley.notice.ok"), true));
			return;
		}
		GameData data;
		try {
			data = Files.open();
		} catch (LoadException e) {
			LOG.warn("The original files can't be used: {}", e.getMessage());
			mc.gui.setScreen(new AlertScreen(() -> mc.gui.setScreen(back), Component.translatable("pinkvalley.files.title"), Component.literal(e.getMessage())));
			return;
		}
		// Reading the scripts and pictures takes seconds, so Minecraft goes on meanwhile.
		if (original == null || original.isCompletedExceptionally()) original = CompletableFuture.supplyAsync(() -> Game.Original.load(data));
		PlayScreen.open(mc, back, "a_new_day", original);
	}
}

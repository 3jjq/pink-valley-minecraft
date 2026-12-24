package pinkvalley.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import pinkvalley.client.PlayScreen;

/** /pinkvalley from inside a world: the world waits and is exactly as before afterwards. */
public final class WorldTest implements FabricClientGameTest {
	/** Everything about the player that a game could change. */
	private static String state(TestSingleplayerContext w) {
		return w.getServer().computeOnServer(s -> {
			var p = s.getPlayerList().getPlayers().getFirst();
			StringBuilder b = new StringBuilder(p.level().dimension() + " " + p.position() + " " + p.getYRot() + " " + p.getXRot() + " " + p.getHealth() + " " + p.getFoodData().getFoodLevel() + " " + p.gameMode());
			for (int i = 0; i < p.getInventory().getContainerSize(); i++) b.append(' ').append(p.getInventory().getItem(i));
			return b.toString();
		});
	}

	private static long time(ClientGameTestContext c) { return c.computeOnClient(mc -> mc.getSingleplayerServer().overworld().getGameTime()); }

	@Override public void runTest(ClientGameTestContext c) {
		PlayScreen.byHand = true;
		try (TestSingleplayerContext w = c.worldBuilder().create()) {
			w.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getInventory().setItem(4, new ItemStack(Items.DIAMOND, 7)));
			c.waitTicks(20);
			String before = state(w);
			c.getInput().pressKey(o -> o.keyChat);
			c.waitTick();
			c.getInput().typeChars("/pinkvalley");
			c.getInput().pressKey(InputConstants.KEY_RETURN);
			c.waitFor(mc -> mc.gui.screen() instanceof PlayScreen s && s.game() != null, 1200);
			c.waitTicks(2);
			long time = time(c);
			// Walks and shoots about; the same keys mean something in Minecraft too.
			for (int i = 0; i < 100; i++) c.runOnClient(mc -> ((PlayScreen) mc.gui.screen()).game().tick(0x3200, 0, 1));
			c.getInput().holdKeyFor(o -> o.keyUp, 10);
			c.getInput().holdKeyFor(o -> o.keyDrop, 5);
			c.takeScreenshot("world-inside");
			if (time(c) != time) throw new AssertionError("The world went on meanwhile");
			c.runOnClient(mc -> mc.gui.screen().onClose());
			c.waitFor(mc -> mc.gui.screen() == null);
			c.waitTicks(10);
			c.takeScreenshot("world-after");
			String after = state(w);
			if (!after.equals(before)) throw new AssertionError("The world changed\nbefore " + before + "\nafter  " + after);
			if (time(c) == time) throw new AssertionError("The world doesn't go on");
		}
	}
}

# Bugs

| No. | Status | Where | What |
|---|---|---|---|
| B-1 | fixed | node builder | Overlapping lines named different sectors. The stored nodes are read now; only maps without them are built here. |
| B-2 | fixed | hands | No weapon could move or fire: hand sprites were never marked ready at the start of a tic (`DPSprite::NewTick`). Found by `StoryTest`. |
| B-3 | fixed | scripts | Weapon functions that use up ammunition stopped with a cast error (`stateinfo`). Found by `StoryTest`. |
| B-4 | fixed | portals | Linked portals (type 3) were ignored, so nobody could get into the pink house. Found by `StoryTest`. |
| B-5 | open | sound | `misc/secret` is only in GZDoom's own archive, so finding a secret is silent. |
| B-6 | open | picture 06 of `monono` | 23% of the pixels differ. The camera is in a tiny room nobody can reach. |
| B-7 | fixed | speed | 87 frames per second at 1440p on the street of `a_new_day`. Things out of view were built and every surface was checked on one core. Now over 160 (`SpeedTest`). |
| B-8 | fixed | speed | Minecraft holds menus outside a world at 60 frames per second (`FramerateLimitTrackerMixin`). |
| B-9 | open | menus | Minecraft's own pop-ups (recipes, advancements) that are still up when `/pinkvalley` starts show over the game for some seconds. |
| B-10 | open | `monono` | The statistics screen after the level is missing. |
| - | not ours | Vulkan | Resizing the window inside a game test kills the device, without this mod too. The tests keep Minecraft's window size, `PV_SIZE` sets another at the start. |

# Progress

**Milestone 1 (project, loader, audit): done.** See the checks below.

| Check | Result |
|---|---|
| All 21 maps load, every property known, every texture found | passed (`MapsTest`) |
| All 11,242 pictures decode | passed (`MapsTest`) |
| All sounds and music decode (3 Ogg files are left for the client) | passed (`DefinitionsTest`) |
| All 47 models with skins load | passed (`DefinitionsTest`) |
| All DECORATE and ZScript of the mod (579 classes) and of GZDoom (713) parse | passed (`ParserTest`) |
| Title button, notice, missing files, damaged files | passed (`MenuTest`) |

**Milestone 2 (`A_NEW_DAY` and `MONONO` playable): done, waiting for the user to play it.**

| Check | Result |
|---|---|
| Scripts of GZDoom and the mod compile to Java classes | passed (`CompileTest`) |
| Every map runs 20 seconds with a player who walks, shoots and uses things | passed (`PlayTest`) |
| Running 16.67, walking 8.33, strafing 13.33, diagonal 21.34, eyes at 41, jump 36 high | passed (`MoveTest`) |
| 40 views against GZDoom, 4 of them with hands and through the player's eyes | 39 within 1.7% of the pixels on OpenGL and Vulkan (`PictureTest`, `tools/compare/run.sh`), one open (B-6) |
| Both maps from waking up to the end, with the keys only | passed (`StoryTest`, `StoryRunTest`, `docs/STORY_CHECK.md`) |
| Real time, mouse, keys, pause, leaving | passed (`ControlsTest`) |
| `/pinkvalley` in a world, which is unchanged afterwards | passed (`WorldTest`) |
| Panning, distance, songs, Ogg files | passed (`SoundTest`) |
| 144 frames per second at 1440p on an RTX 5070 | passed on both (`SpeedTest`) |

Both backends: `PV_BACKEND=vulkan ./gradlew runClientGameTest`, with `PV_SIZE=2560x1440` for the speed test.

## Next step
1. The user plays milestone 2
2. Milestone 3: HUD, messages, items, all weapons in `PP`

## Known limits
- Mirror shine, marks that ride along with moving doors, see-through walls sorted by their middle.
- `HAPPY` must not be playable before the changes of section 10 of the mission are in (`Game.READY`).

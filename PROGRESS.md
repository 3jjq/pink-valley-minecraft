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

**Milestone 2 (`A_NEW_DAY` and `MONONO` playable): in progress.** The simulation runs, nothing is drawn yet.

| Check | Result |
|---|---|
| Scripts of GZDoom and the mod compile to Java classes | passed (`CompileTest`) |
| Every map runs 20 seconds with a player who walks, shoots and uses things, without errors or unknown specials | passed (`PlayTest`), 0.9 ms per tic at most |
| Running 16.67, walking 8.33, strafing 13.33, diagonal 21.34, eyes at 41, jump 36 high | passed (`MoveTest`) |

## Next step
1. Renderer (Blaze3D), sound, input
2. Compare `A_NEW_DAY` and `MONONO` with GZDoom, then stop so the user can play

## Renderer (milestone 2, in progress)
- Done and tested on all 21 maps (`SceneTest`): `engine` package `view` turns a level into triangles (rooms, sky, sprites, models, wall marks, weapon, mirrors and portals).
- Written, compiles, **never run yet**: `src/client/.../render/Painter.java`, `Pictures.java` and the shaders in `assets/pinkvalley/shaders/core`. No picture has been looked at.
- Next: a full-screen play screen (35 tics per second, mouse every frame) that calls `Scene.tick/begin/view/shot/finish` and `Painter.draw`, then a client game test with screenshots of `a_new_day` and `monono` on OpenGL and Vulkan, then GZDoom reference pictures.
- Still missing in the renderer: mirror shine (GZDoom's own mirror texture), marks that ride along with moving doors, sorting see-through walls by planes.
- After that: sound, input, HUD and messages, empty dimension. `HAPPY` must not be playable before the changes of section 10 of the mission are in.

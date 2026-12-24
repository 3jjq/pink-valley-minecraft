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

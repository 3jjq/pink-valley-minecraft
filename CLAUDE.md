# The Pink Valley for Minecraft

Unofficial Fabric port of the GZDoom mod The Pink Valley (Vamvilodon). Goal: a player of the original can't tell the difference.

## Rules
- The PK3 is the truth. Log every place where it differs from the brief in `docs/DIFFERENCES.md`.
- Never guess: check Minecraft in the decompiled 26.2 source (`./gradlew genSources`), engine behaviour in the GZDoom 4.14.2 source or by running GZDoom.
- No original files in the repo or the jar, not even converted. They are read at runtime from the player's folder.
- No raw OpenGL, only Blaze3D. Both backends must work.
- `docs/BUGS.md` lists every bug. Done means the check passed and somebody looked at the result.
- GPLv3, because parts are ported from GZDoom, and its actor scripts are bundled in `engine/src/main/resources/gzdoom`.

## Architecture
- `engine/`: plain Java, never imports Minecraft. Packages `core` (simulation, 35 tics per second), `loader` (files), `script` (ACS, ZScript, DECORATE), `view` (level to triangles).
- `src/client/`: Fabric mod. Rendering, input, sound, menus.
- `src/gametest/`: client game tests, run in a real Minecraft.
- The engine loads GZDoom's own `.zs` actor scripts first and the mod's scripts on top, through one parser and interpreter. Functions marked `native` there have to exist in Java.

## Commands
- `./gradlew :engine:test`: headless tests, need the original files (default folder `~/Desktop/The Pink Valley`, or `PINKVALLEY_DIR`)
- `./gradlew runClientGameTest`: menu and picture tests, screenshots in `build/run/clientGameTest/screenshots`
- `./gradlew runClient`, `./gradlew build`

<div align="center">

# The Pink Valley for Minecraft

**A GZDoom horror story, running inside Minecraft.**

![Minecraft 26.2](https://img.shields.io/badge/Minecraft-26.2-ff69b4) ![Fabric](https://img.shields.io/badge/Loader-Fabric-ff69b4) ![Java 25](https://img.shields.io/badge/Java-25-ff69b4) ![GPLv3](https://img.shields.io/badge/License-GPLv3-ff69b4)

[**Download**](https://github.com/3jjq/pink-valley-minecraft/releases/tag/v0.1.0) · [Installation](#installation) · [Controls](#controls-and-settings) · [What was tested](#what-was-tested) · [Credits](#license-and-credits)

<img src="docs/pictures/street.png" width="49%" alt="The street, with the bus ticket in hand"> <img src="docs/pictures/bus-stop.png" width="49%" alt="The bus stop">

</div>

An unofficial Fabric port of [The Pink Valley](https://www.moddb.com/mods/the-pink-valley), the GZDoom horror mod by **Vamvilodon**. It runs the original's levels and scripts inside Minecraft with their own movement, graphics and sound, so that it plays like the original and not like Minecraft.

> [!IMPORTANT]
> **This is the first version (0.1.0). Only the first two levels can be played.** You need your own copy of the original; no original game files are included.

## Content warning
> [!WARNING]
> A horror story for adults: strong violence and blood, depression, loss and psychosis. Some scenes have flashing lights that can trigger seizures in people with photosensitive epilepsy, and some sounds are sudden and loud. The game shows this notice before the first start.

## What works
- **Levels:** `A_NEW_DAY` and `MONONO`, from waking up to the end, run by the original's own scripts. After that a message says the next level isn't finished.
- **Movement:** GZDoom's rules at 35 steps per second, with smooth pictures in between and mouse look without delay
- **Graphics:** the original's sprites, models, light, sky and portals, pixel for pixel, on OpenGL and Vulkan
- **Sound:** the original's sounds and music with distance and direction
- **Your worlds:** a world you start it from waits and is unchanged afterwards

Not in this version: the other levels, routes and endings, the HUD, the choice of difficulty, and finished weapons and enemies.

## Requirements
| | Version |
|---|---|
| Minecraft | 26.2 (Java Edition) |
| Java | 25 or newer |
| Fabric Loader | 0.19.3 or newer, tested with 0.20.1 |
| Fabric API | 0.161.2+26.2 |
| The Pink Valley | English version, `THE_PINK_VALLEY_ENG.pk3` |
| Doom II data | `doom2.wad` or the free `freedoom2.wad` |

## Installation
1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for Minecraft 26.2.
2. Download these two files and put them into `.minecraft/mods`:
   - [`pinkvalley-0.1.0.jar`](https://github.com/3jjq/pink-valley-minecraft/releases/download/v0.1.0/pinkvalley-0.1.0.jar)
   - [`fabric-api-0.161.2+26.2.jar`](https://github.com/3jjq/pink-valley-minecraft/releases/download/v0.1.0/fabric-api-0.161.2%2B26.2.jar)
3. Create the folder `.minecraft/pinkvalley`.
4. Get the [English version of The Pink Valley](https://www.moddb.com/mods/the-pink-valley/downloads/the-pink-valley-11-english-version) and put `THE_PINK_VALLEY_ENG.pk3` into that folder.
5. Put `doom2.wad` from your copy of Doom II, or `freedoom2.wad` from [Freedoom](https://freedoom.github.io), into the same folder.
6. Start the game and click **The Pink Valley** at the top left of the title screen, or type `/pinkvalley` in a world.

```
.minecraft
├── mods
│   ├── pinkvalley-0.1.0.jar
│   └── fabric-api-0.161.2+26.2.jar
└── pinkvalley
    ├── THE_PINK_VALLEY_ENG.pk3
    └── freedoom2.wad   (or doom2.wad)
```

If a file is missing or damaged, the game says which one and where it belongs.

## Controls and settings
| Key | |
|---|---|
| Mouse | look around |
| Left / right click | attack / second attack |
| Shift | run |
| Caps Lock | always run, on and off |
| E | use |
| X | crouch, on and off |
| Mouse wheel, 0 to 9 | weapons |
| Escape | pause |

Walking (W A S D), jumping (Space) and running follow Minecraft's key settings (running is its sneak key); the others are fixed. Mouse speed, volume and frame limit are Minecraft's too. Walking very slowly and not being able to jump at the start is part of the story.

## Differences from the original
In this version:
- The statistics screen after `MONONO` is missing.
- Finding a secret makes no sound.
- Leaving and pausing use a menu of their own.

Planned for the later levels: a school level without enemies or victims, no harm to children, no parents with children as targets, a neutral death of the player, and original non-sexual designs in place of sexual imagery. Details are in [docs/DIFFERENCES.md](docs/DIFFERENCES.md).

## What was tested
- Both levels played from start to end by an automatic player, with a check of every story moment ([docs/STORY_CHECK.md](docs/STORY_CHECK.md))
- 40 views compared with GZDoom 4.14.2 on OpenGL and Vulkan: in 39 at most 1.7% of the pixels differ. The other one is in a corner nobody can reach.
- Movement speeds, sound, mouse, keys, pause, and that a world stays unchanged
- More than 144 frames per second at 2560 x 1440 on an RTX 5070
- The finished jar with nothing but Fabric API beside it

**Not tested yet:** a full playthrough by a person, other operating systems, weaker computers and other mods. Known problems are in [docs/BUGS.md](docs/BUGS.md).

## Building it
You need Java 25.

- `./gradlew build -x test` makes the jar in `build/libs`
- `./gradlew :engine:test` runs the tests without Minecraft
- `./gradlew runClientGameTest` runs the tests in Minecraft
- `./gradlew runClient` starts the game

The tests and `runClient` need the original files in `~/Desktop/The Pink Valley` or in the folder named by `PINKVALLEY_DIR`.

| Folder | |
|---|---|
| `engine` | plain Java without Minecraft: `core` (simulation), `loader` (files), `script` (ACS, ZScript, DECORATE), `view` (levels to triangles) |
| `src/client` | the Fabric mod: drawing, sound, input, menus |
| `src/gametest` | tests that run in a real Minecraft |
| `tools/compare` | compares pictures with GZDoom |

## License and credits
- Minecraft port by **neko aka 3jjq**
- Original mod by **Vamvilodon**: [The Pink Valley on ModDB](https://www.moddb.com/mods/the-pink-valley)
- Parts are ported from [GZDoom](https://github.com/ZDoom/gzdoom), whose actor scripts are included. MP3 decoding by JLayer. The release also carries an unchanged copy of [Fabric API](https://github.com/FabricMC/fabric) (Apache License 2.0).

Licensed under the [GPLv3](LICENSE). This is an unofficial fan project, not connected with or approved by Vamvilodon, id Software, ZDoom or Mojang. It contains no files of The Pink Valley or Doom II; the two pictures above show the port running with them.

## Changelog
### 0.1.0
First version: `A_NEW_DAY` and `MONONO`.

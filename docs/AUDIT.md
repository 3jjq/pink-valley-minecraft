# Audit of THE_PINK_VALLEY_ENG.pk3

7,310 files, 264 MiB unpacked. Works with Freedoom 2 or Doom II as the base.

## Maps
21 maps. `A_NEW_DAY`, `no_home` and `pp` (test map) are Hexen format, the other 18 are UDMF (namespace `zdoom`).
Largest: `fuck_you_dumbass` with 27,865 lines and 4,743 sectors. `my_name`, `_` and the Hexen maps have no usable GL nodes, so we build our own for all maps.

| Feature | Where |
|---|---|
| 3D floors (line special 160) | 691 lines in the UDMF maps, 140 in the two Hexen maps |
| Slopes (special 181, plane equations, vertex heights) | 76 + 20 lines, 34 plane equations (`fuck_you_dumbass`, `home`), 299 vertex heights |
| Line portals (156) | 32 lines: `monono`, `show`, `happy`, `i_want_my_monono`, `home`, `skin`, `thewayaheadfeelslonely`, `dinoclowns` |
| Real mirrors (182) | 12 lines |
| Coloured light, fog, glow | from `super` on, mostly Act 3 |
| Swimmable water | 2 sectors |
| Camera textures, own shaders, sector portals | none |

Line specials on lines: 160, 80 (run script), 181, 156, 121, 8 (sliding polyobject), 24, 101, 100, 182, 21, 238, 243, 66, 23, 1, 25, 15.

## Scripts
- **ACS:** compiled and source in every map but `pp`. Format ACSe, no functions, no arrays, no global variables. 489 scripts (19 ENTER, 1 OPEN).
  About 70 opcodes and 10 extra functions: PlaySound, SoundVolume, SetMusicVolume, SpawnSpotForced, SpawnSpotFacingForced, SetFogDensity, CheckActorProperty, SetSectorDamage, StopSound, GetArmorType.
  Most used: Delay 660, SetMusicVolume 210, Teleport_NoFog 168, SpawnSpotFacing 160, SetLineSpecial 159, SetActorProperty 141, SetMusic 124.
- **DECORATE:** 507 classes in three files (`DECORATE`, a second one with a space at the end of its name, `decorate.txt`).
  Most used: A_CustomMissile 268, A_PlaySound 274, A_SpawnItemEx 187, A_ChangeFlag 152, A_Jump 88, A_Chase 72.
- **ZScript:** 4.10.0, 4,268 lines, 72 classes. Four event handlers (`WorldThingDamaged`, `WorldThingDied`) and seven `Tick` overrides.
- **Player:** class `TILIN`, based on `DoomPlayer`. Speed 1, height 56, radius 16, use range 45. No movement values are overridden, so Doom's defaults apply.

## Other lumps
| Lump | Content |
|---|---|
| ZMAPINFO | 18 story maps in one chain, 6 difficulties, all without infighting |
| SBARINFO | full screen HUD, shown only with the item `IsPlaying` |
| MODELDEF | 47 models from 55 OBJ files, one frame each |
| GLDEFS | 36 brightmaps for Love Machine and other sprites, 6 more entries point to missing pictures |
| ANIMDEFS | 1 warp texture, blood, TVs |
| SNDINFO | 9 random groups. MP3 (216 sounds, 42 music tracks), WAV (PCM, float, ADPCM), 3 Ogg. No MIDI |
| Fonts | own `SMALLFNT` and `DBIGFONT` |
| LANGUAGE | none |

## Classes affected by the intended changes (section 10)
From the class names. The sprites still have to be looked through one by one before milestone 5.
- Children: `NINA`, `NINAR`, `NINO`, `NINOR`, `NINAJ`, `NINOJ`, `BBE`. Parents with children: `PEATONMBE`.
- Player death: states `Death` and `XDeath` of `TILIN` (sprites `SUIC`, `SUIX`). `Death.MindBoom` stays.
- New designs: `MATRIARCA`, `MATRIARCAace`, `LOVEM` and parts, `SEXUALASSA` and parts, `FLUID`, `IDOLA`, `DIVA`, `FETUS`, `TERATOMA`, `PLACENTA`, `BIPEDA`, `CABEZAG`, prop `COJINDICK`.

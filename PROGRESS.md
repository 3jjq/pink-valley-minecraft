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

Scripts are only parsed so far, not run. ACS is analysed (see the audit) but has no interpreter yet.

## Next step
Milestone 2, in this order:
1. Class builder and interpreter for ZScript/DECORATE (`script`)
2. ACS interpreter (70 opcodes, 10 functions, about 45 line specials)
3. Movement and collision (`core`) with the movement tests from section 11
4. Renderer, sound, input
5. `A_NEW_DAY` and `MONONO`, compare with GZDoom, then stop so the user can play

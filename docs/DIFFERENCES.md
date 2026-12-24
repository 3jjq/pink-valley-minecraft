# Differences

## The PK3 differs from the brief (the PK3 wins)
| What | Brief | PK3 |
|---|---|---|
| Use range | 64 | 45 (`Player.UseRange` in class `TILIN`) |
| Monono's ending | After three hits he lowers the hammer | He only does so once the player walks on through the doorway (line 13457, script 3). The first two figures don't count as kills |
| After `MONONO` | Not mentioned | The map has no `NoIntermission`, so GZDoom shows its statistics screen |

## Intended changes
See section 10 of the brief. Not built yet.

Checked and left as in the original: the hammer scene in `MONONO`. Ella is as tall as the adults (height 56, children have 20) and lives in her own house.

## The port differs from the brief
| What | Brief | Port | Why |
|---|---|---|---|
| Where it runs | An empty dimension `pinkvalley:valley` | A screen of its own that fills the window | No world has to be made to play from the title screen, and an open world just waits. `WorldTest` proves it is unchanged afterwards |

# Bugs

| No. | Status | Where | What |
|---|---|---|---|
| B-1 | fixed | node builder | Overlapping lines named different sectors. The stored nodes are read now; only maps without them are built here. |
| B-2 | fixed | hands | No weapon could move or fire: hand sprites were never marked ready at the start of a tic (`DPSprite::NewTick`). Found by `StoryTest`. |
| B-3 | fixed | scripts | Weapon functions that use up ammunition stopped with a cast error (`stateinfo`). Found by `StoryTest`. |
| B-4 | fixed | portals | Linked portals (type 3) were ignored, so nobody could get into the pink house. Found by `StoryTest`. |
| B-5 | open | sound | `misc/secret` is only in GZDoom's own archive, so finding a secret is silent. |
| B-6 | open | picture 06 of `monono` | 23% of the pixels differ. The camera is in a tiny room nobody can reach. |

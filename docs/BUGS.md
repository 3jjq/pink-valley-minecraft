# Bugs

| No. | Status | Where | What |
|---|---|---|---|
| B-1 | open | node builder | Some original maps have overlapping lines whose sides name different sectors (most in `fuck_you_dumbass`, 379 lines, and `show`, 99). Our builder picks the longest wall's sector, GZDoom takes it from the ZNODES lump. Compare these spots in the picture check and read ZNODES if they differ. |

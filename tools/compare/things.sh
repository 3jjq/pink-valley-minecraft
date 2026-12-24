#!/bin/sh
# Writes down where the original puts every thing on every map. ThingsTest of the engine compares its own with that.
cd "$(dirname "$0")/../.." || exit 1
rm -rf reference/things
mkdir -p reference/things
for m in a_new_day monono my_name show happy super no_home _a_new_day_ i_want_my_monono fuck_you_dumbass home _ pink skin __ pp melancolia a_day dinoclowns thewayaheadfeelslonely; do echo 0:0:0:0:0 > "reference/things/$m.txt"; done
python -I tools/compare/take.py "${PINKVALLEY_DIR:-$HOME/Desktop/The Pink Valley}" "$PWD/reference/things"
grep -c pvthing reference/things/*.log

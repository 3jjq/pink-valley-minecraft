#!/bin/sh
# Pictures of the port, then of the original at the same points, then the comparison. PV_AGAIN=1 keeps the old pictures of the original. Usage: tools/compare/run.sh [maps]
cd "$(dirname "$0")/../.." || exit 1
PV_MAPS="${1:-a_new_day,monono}" ./gradlew runClientGameTest > build/gametest.log 2>&1 || { grep -nE 'rror:|What went|at pinkv' -A3 build/gametest.log | head -40; exit 1; }
[ -n "$PV_AGAIN" ] || python -I tools/compare/take.py "${PINKVALLEY_DIR:-$HOME/Desktop/The Pink Valley}" "$PWD/reference"
python -I tools/compare/compare.py "$PWD/reference"

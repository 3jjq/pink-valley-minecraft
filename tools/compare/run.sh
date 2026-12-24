#!/bin/sh
# Pictures of the port, then of the original at the same points, then of the port at the same moments, then the comparison. Usage: tools/compare/run.sh [maps]
cd "$(dirname "$0")/../.." || exit 1
port() { PV_MAPS="${1:-a_new_day,monono}" ./gradlew runClientGameTest > build/gametest.log 2>&1 || { grep -nE 'rror:|What went|at pinkv' -A3 build/gametest.log | head -40; exit 1; }; }
[ -n "$PV_AGAIN" ] || { port "$1"
python -I tools/compare/take.py "${PINKVALLEY_DIR:-$HOME/Desktop/The Pink Valley}" "$PWD/reference"; }
port "$1"
python -I tools/compare/compare.py "$PWD/reference"

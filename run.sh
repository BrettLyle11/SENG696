#!/bin/sh
# Starts the game. Builds it first if it has not been built yet.
# Options are passed on, for example:  ./run.sh --jade-gui
cd "$(dirname "$0")" || exit 1
if [ ! -f target/diplomacy-game-1.0.0.jar ]; then
    echo "Building the game for the first time. This downloads Maven and the libraries once."
    ./mvnw -q -B -DskipTests package || { echo "The build failed."; exit 1; }
fi
exec java -jar target/diplomacy-game-1.0.0.jar "$@"

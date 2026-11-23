#!/bin/sh
# Compiles shaders + Java and runs Main.
# Usage: ./run.sh [scene] [radius]     e.g. ./run.sh 3 350
#        ./run.sh game | bench | gpubench | render [name]
cd "$(dirname "$0")" || exit 1
JDK="${JDK:-$HOME/.jdks/openjdk-27}"
for f in shaders/*.comp; do glslc -O "$f" -o "${f%.comp}.spv" || exit 1; done
rm -rf bin && mkdir bin
"$JDK/bin/javac" -cp "lib/*" -d bin $(find . -name '*.java' -not -path './bin/*') || exit 1
FLAGS="--enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow"
case "$1" in
    bench)    exec "$JDK/bin/java" $FLAGS -cp "bin:lib/*" Bench ;;
    gpubench) exec "$JDK/bin/java" $FLAGS -cp "bin:lib/*" GpuBench ;;
    game)     exec "$JDK/bin/java" $FLAGS -cp "bin:lib/*" Game.SpaceGame ;;
    render)   shift; exec "$JDK/bin/java" $FLAGS -Djava.awt.headless=true -cp "bin:lib/*" Render "$@" ;;
    *)        exec "$JDK/bin/java" $FLAGS -cp "bin:lib/*" Main "$@" ;;
esac

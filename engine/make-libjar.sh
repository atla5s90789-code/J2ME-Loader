#!/bin/bash
# Compiles the engine's Java library (java.*, javax.microedition.*, jvm.Boot) into the app asset engine-lib.jar.
set -e
cd "$(dirname "$0")"
B=$(mktemp -d)
mkdir -p $B/classes
javac -nowarn -XDstringConcat=inline --patch-module java.base=lib -d $B/classes $(find lib -name '*.java') 2>&1 | grep -v "^Note\|Picked up" || true
javac --release 8 -nowarn -d $B/classes -cp $B/classes $(find midp -name '*.java') 2>&1 | grep -v "^Note\|Picked up\|warning" || true
mkdir -p ../app/src/main/assets
# fixed timestamps so the jar is reproducible
find $B/classes -exec touch -d '2020-01-01 00:00:00' {} +
(cd $B/classes && jar --create --no-compress --date 2020-01-01T00:00:00Z --file ../engine-lib.jar .)
cp $B/engine-lib.jar ../app/src/main/assets/engine-lib.jar
ls -la ../app/src/main/assets/engine-lib.jar

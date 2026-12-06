#!/bin/bash
# Builds the engine library classes, the C++ test runner and the Hello test.
set -e
cd "$(dirname "$0")"
B=${BUILD:-/tmp/j2me-engine-build}
mkdir -p $B/lib $B/test
javac -nowarn -XDstringConcat=inline --patch-module java.base=lib -d $B/lib $(find lib -name '*.java') 2>&1 | grep -v "^Note\|Picked up" || true
javac --release 8 -nowarn -d $B/lib -cp $B/lib $(find midp -name '*.java') 2>&1 | grep -v "^Note\|Picked up\|warning" || true
javac --release 8 -nowarn -cp $B/lib -d $B/test test/java/*.java 2>&1 | grep -v "^Note\|Picked up\|warning" || true
g++ -std=c++17 -O2 -Iinclude src/*.cpp test/main.cpp -lz -o $B/runner
echo built $B

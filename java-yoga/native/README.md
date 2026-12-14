# Historical Yoga-only build input

The active cross-platform build is now [native/](../../native/README.md), invoked
by `./gradlew buildNative`. It compiles pinned Yoga and HarfBuzz together and
packages per-platform runtime resources. The CMake/source pin files here remain
historical provenance; production Java loading and CI use the root native build.

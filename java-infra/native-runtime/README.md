# Precompiled native runtime

JDK-only Java 22 helper for five explicit native ABIs: `linux-x64`,
`linux-arm64`, `windows-x64`, `macos-x64`, `macos-arm64`. Linux packages are
**glibc** artifacts; musl/Alpine and Android are not covered by this classifier.
See the native build manifest for each artifact's actual runtime baseline.

`NativeLibraries.resolve(engine, explicitProperty)` resolves Yoga or HarfBuzz:

1. An explicitly configured readable library path is an intentional caller
   override. Existing `cn.lihongjie.pdf.yoga.library` and
   `cn.lihongjie.pdf.harfbuzz.library` properties remain supported.
2. Otherwise load `META-INF/native/<classifier>/manifest.properties` and the
   exact platform basename from the application/classifier JAR. Verify platform,
   pinned engine version and SHA-256, then extract to an owner-private,
   hash-addressed cache under `java.io.tmpdir/dsl-pdf-java-natives-<user-name-hash>` (separate caches per user).
3. Serialize extraction with in-process and OS file locks, write a temporary
   file and rename it before returning its absolute path. Existing extracted
   files are rechecked; corrupt files are rejected. There is no system-library
   search and no compilation or dependency download during runtime.

Use `-Dcn.lihongjie.pdf.native.cache=/writable/executable/cache` for a controlled
location, including hosts with a `noexec` temporary mount. Java FFM still needs
`--enable-native-access=ALL-UNNAMED` for unnamed-module applications. Native
loader errors include the expected classifier and override property.

The manifest is Java Properties, so the runtime requires no JSON dependency:

```properties
schema.version=1
platform=linux-x64
yoga.version=3.2.1
yoga.file=libyoga.so
yoga.sha256=<64 lowercase hex characters>
harfbuzz.version=8.3.0
harfbuzz.file=libharfbuzz.so
harfbuzz.sha256=<64 lowercase hex characters>
```

Only expected engine basenames are allowed; manifest paths cannot traverse
outside the cache. SHA-256 validates the packaged bytes against their manifest;
it is an integrity check, not a signature or a trust guarantee for arbitrary
third-party native JARs. Windows uses the filesystem's user-temp ACLs; POSIX
cache directories are restricted to `0700` and files to `0600`.

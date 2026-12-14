# Precompiled native engine packages

This directory builds the **unmodified official engine sources** used by the
Java FFM layer: Yoga 3.2.1 and HarfBuzz 8.3.0. Builds happen in development/CI;
applications consume the resulting precompiled `.so`, `.dll` or `.dylib` from a
native resource JAR and need no compiler or CMake at runtime.

## Targets and runtime baselines

| Classifier | Native filenames | Build contract |
|---|---|---|
| `linux-x64` | `libyoga.so`, `libharfbuzz.so` | glibc Linux x86_64 |
| `linux-arm64` | `libyoga.so`, `libharfbuzz.so` | glibc Linux AArch64 |
| `windows-x64` | `yoga.dll`, `harfbuzz.dll` | Windows x64, MSVC static `/MT` runtime |
| `macos-x64` | `libyoga.dylib`, `libharfbuzz.dylib` | Intel, deployment target macOS 11.0 |
| `macos-arm64` | `libyoga.dylib`, `libharfbuzz.dylib` | Apple Silicon, deployment target macOS 11.0 |

Only Linux x64 has been built and executed in the local WSL environment. The
other targets require their own CI runner and Java/native tests. Changing a
classifier string never cross-compiles: `--platform` asserts the actual host.
Windows ARM64, 32-bit systems and Linux musl/Alpine are outside these classifiers.

The local Ubuntu 24 build requires **GLIBC 2.38**, as measured from the actual
ELF symbol versions; this is not a generic old-Linux binary. Release CI should
build on a chosen older glibc baseline, such as a manylinux_2_28 container, and
use `--max-glibc 2.28` to reject any artifact that accidentally imports newer
symbols. Linux dependencies and the highest required GLIBC symbol version are
recorded per library in `manifest.json`. Building against a newer host does not
make that artifact compatible with older glibc.

Yoga statically links GCC's C++ runtime on GNU/Linux to avoid an extra
`libstdc++`/`libgcc_s` deployment dependency. HarfBuzz uses its upstream CMake
build with optional FreeType, ICU, GLib/GObject, Graphite, CoreText and Windows
platform backends disabled. OpenType shaping and built-in Unicode support remain
enabled. macOS still depends on system libraries; Linux still depends on glibc
and libm. These are native packages, not fully static executables.

## Build and verification

Requirements for building: Python 3.9+, CMake 3.20+, a C++20 compiler and native
platform build tools. Linux auditing also requires `ldd` and `readelf` (binutils);
macOS auditing uses `otool`. Windows release CI should expose `dumpbin` through a
Visual Studio developer environment so the static-runtime dependency check runs.

```sh
python3 native/build_native.py --output build/native/linux-x64 --jobs 3
python3 -m unittest discover -s native/tests -v
# On a matching release builder with an older glibc baseline:
python3 native/build_native.py --output build/native/linux-x64 --max-glibc 2.28
```

The builder downloads immutable source archives from the official repositories,
verifies SHA-256 on every run, safely refreshes regular source files and reuses a
CMake cache when the toolchain/configuration fingerprint is unchanged. Editing
cached sources cannot silently survive the next verified extraction. Source
hashes and source commits are fixed in `source-pins.json`; HarfBuzz's annotated
8.3.0 tag object and peeled commit are both recorded.

CMake builds shared libraries from upstream source, runs a C ABI smoke test
(including Yoga's measure callback struct return), checks required exported
symbols and verifies `hb_version_string()`. Linux dependency auditing rejects
unexpected FreeType/ICU/GLib/Graphite and shared C++ runtime dependencies. The
package manifest is written only after these checks pass. A failed build removes
a previous manifest so a stale package cannot look newly validated.

## Package layout

The output directory can be copied verbatim to
`META-INF/native/<classifier>/` in the platform resource JAR:

```text
manifest.properties        # authoritative runtime checksum/version manifest
manifest.json              # source and runtime-baseline provenance
libyoga.so                 # platform-specific names on Windows/macOS
libharfbuzz.so
licenses/
  yoga-LICENSE.txt
  harfbuzz-LICENSE.txt
  harfbuzz-source-notices.txt
  harfbuzz-ms-use-COPYING.txt
  GCC-COPYING3.txt           # Linux static GCC runtime license
  GCC-COPYING.RUNTIME.txt    # GCC Runtime Library Exception 3.1
```

`manifest.properties` uses `schema.version=1`, `platform`, and the
`yoga.version/file/sha256` and `harfbuzz.version/file/sha256` keys, plus source
commit metadata. The JDK-only loader verifies the platform and file checksums
before extraction/loading. SHA-256 detects corruption; artifact provenance also
depends on distributing the bundle through a trusted channel.

The smoke executable, CMake files, download archives, source trees and import
libraries are build-time material and are not needed in a runtime JAR. Native
binary hashes can vary between compilers/toolchains: source pinning is not a
claim of byte-identical builds across different environments.

Upstream licenses and source copyright notices travel with the binary package.
Linux bundles also retain GPLv3 and the GCC Runtime Library Exception 3.1 texts
for statically linked GCC runtime components; their official source URLs and
checksums are recorded under `third-party/`.
The wrapper/build code follows the parent repository license. The compatibility
harness and release workflow live outside this directory and are maintained by
the Java build layer.

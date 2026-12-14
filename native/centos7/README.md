# CentOS 7 / glibc 2.17 native release build

The Linux x64 native package can be built on a genuine CentOS 7.9.2009 userland
without changing upstream Yoga or HarfBuzz code. This directory combines:

- A digest-pinned official `manylinux2014_x86_64` image (glibc 2.17).
- Official CentOS vault **devtoolset-11 GCC 11.2.1** RPMs, pinned by SHA-256 from
  the official repository metadata. The complete compiler set is about 55 MiB.
- A C++20 compile/run probe covering concepts, `std::bit_cast` and `std::bit_width`.
- The general native builder, with `--max-glibc 2.17` mandatory.

The image's original GCC 10.2.1 cannot provide all standard-library facilities
required by Yoga 3.2.1. The newer toolchain is built for CentOS 7; copying a
compiler built for a modern glibc host into CentOS 7 is not a valid substitute.
No Yoga compatibility shim or algorithm patch is applied.

## Build

From the repository root on a Linux x64 host with Docker and Python 3.9+:

```sh
python3 native/centos7/build.py --output build/native-centos7/linux-x64
```

The helper downloads and verifies the small compiler RPM set, builds the local
builder image, preloads the pinned engine source archives, then runs the actual
compile with Docker networking disabled. Repository source is mounted read-only;
only the explicit source/build cache and output directories are writable.
The host does not need GCC or CMake. Docker can download the pinned base image
and the host downloader needs HTTPS access for the first build.

Arguments:

- `--output`: default `build/native-centos7/linux-x64`, separate from normal host
  builds. Release CI can explicitly use `--output build/native/linux-x64`.
- `--cache`: default `build/native-centos7-cache`; kept separate from newer-host
  build objects. Cached archives are verified before use.
- `--jobs`: native build parallelism, default 3.
- `--image-name`: local Docker builder tag.
- `--skip-image-build`: use an already prepared trusted local builder image.
- `--repository`: checkout containing the native engine build code.

The helper targets **Linux x64 only**. Linux ARM64 remains a separate release
baseline and must not be relabeled as CentOS 7 verified from this x64 result.

## Actual local verification

The pinned image was executed locally and reported CentOS 7.9.2009, glibc 2.17
and the original GCC 10.2.1. All five GCC 11 RPM hashes matched and normal
`rpm -Uvh` dependency checks passed; no `--nodeps` was used. The C++20 probe
compiled and ran with GCC 11.2.1.

The official Yoga 3.2.1 and HarfBuzz 8.3.0 source build completed with CTest and
`--max-glibc 2.17`. ELF auditing of **both** resulting libraries reports a highest
required GLIBC symbol version of **2.14**, below the CentOS 7 ceiling. The binary
package still targets a glibc 2.17 deployment contract; the symbol inspection
alone is not a promise of complete support for older systems.

The initial proof output was kept separately at
`build/centos7-proof-native/linux-x64`, with log
`/tmp/dsl-pdf-centos7-actual-build.log`. Output manifests retain the compiler,
source commits, binary hashes and audited dependency floor. The helper adds the
base-image digest and RPM provenance to `manifest.json`. Runtime applications
consume the precompiled package and do not install this compiler toolchain.

The complete `build.py` helper was also executed end-to-end with a separate
output `build/native-centos7-helper/linux-x64`, including normal image preparation,
offline compilation, CTest and the 2.17 ceiling audit. Both libraries again required
GLIBC 2.14. Its log is `/tmp/react-pdf-centos7-helper-e2e.log`; the output JSON
includes the helper's base-image and RPM provenance.

JDK and JAR-only runtime checks are documented separately in
`JDK-COMPATIBILITY.md` and the `runtime-*` helpers. A successful native compile
alone does not establish Java/PDF runtime compatibility.

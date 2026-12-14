# CentOS 7 / glibc 2.17 toolchain evidence

A modern compiler must itself be usable with the old glibc/sysroot. Building with
Ubuntu's GCC and then applying a `--max-glibc 2.17` label cannot lower a library's
actual symbol requirements. Yoga 3.2.1 requires C++20 facilities including
`std::bit_cast`; use a real compatible toolchain rather than modifying Yoga or
adding definitions to namespace `std`.

## Selected practical route: CentOS 7 Developer Toolset 11

All five packages below were downloaded from the official CentOS vault and their
actual bytes matched SHA-256 values from the repository's primary metadata. The
compressed primary metadata itself matched the checksum from HTTPS repomd:

- Repository: <https://vault.centos.org/7.9.2009/sclo/x86_64/rh/>
- Primary metadata: `repodata/b807ee6c843d44855f32da15d56ca5409911d5860204de63f2dd1e402ac64ab2-primary.xml.gz`
- Metadata SHA-256: `b807ee6c843d44855f32da15d56ca5409911d5860204de63f2dd1e402ac64ab2`
- Total package size: 57,316,136 bytes (about 57 MB), much smaller than the devkit archives.
- No RPM GPG signature verification is claimed. The recorded evidence is HTTPS
  repository provenance plus metadata/content hashes; an RPM inspection reported
  the expected `NOKEY` warning before its key was imported.

| Official package | SHA-256 |
|---|---|
| [devtoolset-11-binutils-2.36.1-1.el7.2.x86_64.rpm](https://vault.centos.org/7.9.2009/sclo/x86_64/rh/Packages/d/devtoolset-11-binutils-2.36.1-1.el7.2.x86_64.rpm) | `dde2f4b967e4a379caf1c38f756029799d610d8911f0c13b1f4f94a5d7a93561` |
| [devtoolset-11-gcc-11.2.1-9.1.el7.x86_64.rpm](https://vault.centos.org/7.9.2009/sclo/x86_64/rh/Packages/d/devtoolset-11-gcc-11.2.1-9.1.el7.x86_64.rpm) | `7049c0fdcee4412cf0e2570e2ed90e4879019aa58b9c7d1112e85260ead0ec30` |
| [devtoolset-11-gcc-c++-11.2.1-9.1.el7.x86_64.rpm](https://vault.centos.org/7.9.2009/sclo/x86_64/rh/Packages/d/devtoolset-11-gcc-c++-11.2.1-9.1.el7.x86_64.rpm) | `adbf4b0743fa1227da7d93ef8236e20aa7ea5bda67965baadf782095bfee540f` |
| [devtoolset-11-libstdc++-devel-11.2.1-9.1.el7.x86_64.rpm](https://vault.centos.org/7.9.2009/sclo/x86_64/rh/Packages/d/devtoolset-11-libstdc++-devel-11.2.1-9.1.el7.x86_64.rpm) | `b42d3c7ff9f4da0f7fedd354051b002fe68dbb56dc59c713c61bdf92773b3d9c` |
| [devtoolset-11-runtime-11.1-2.el7.x86_64.rpm](https://vault.centos.org/7.9.2009/sclo/x86_64/rh/Packages/d/devtoolset-11-runtime-11.1-2.el7.x86_64.rpm) | `ac350205a9316c777f842fa3451dc786ba9b058ca997776b73e4aa221908c84e` |

The devel RPM includes a **full**
`/opt/rh/devtoolset-11/root/usr/lib/gcc/x86_64-redhat-linux/11/libstdc++.a`, as well
as `libstdc++_nonshared.a`; its contents were inspected using CentOS 7 `rpm -qpl`.
The compiler package also requires the usual base glibc-devel, make, libgmp.so.10,
libmpfr.so.4, libmpc.so.3, zlib, libgcc, libgomp and libstdc++ dependencies.
The native builder validates the complete RPM install transaction.

### Independent probe actually executed

- Container image: `quay.io/pypa/manylinux2014_x86_64@sha256:87d00d62fe5a878c2ac82a1b6dd025b930ff665db6204298eff11f5d13cd0c35`.
- Runtime printed `ldd (GNU libc) 2.17`.
- Compiler printed `g++ (GCC) 11.2.1 20220127 (Red Hat 11.2.1-9)`.
- The known RPM files were installed for this small isolated probe with RPM
  scriptlets disabled; this did not replace the builder's separate dependency
  transaction check.
- A C++20 program containing
  `static_assert(std::bit_cast<std::uint32_t>(1.0f) == 0x3f800000u)` compiled and
  ran successfully with `-std=c++20 -static-libstdc++ -static-libgcc`.
- The same source compiled into a PIC shared library. `readelf --version-info`
  reported only `GLIBC_2.2.5` for **that probe library**.
- Temporary evidence: `/tmp/react-pdf-centos7-probe/{probe.cpp,probe,libprobe.so}`.

This proves the compiler works in the old runtime and provides the required
C++20 feature. It does **not** substitute for checking the complete Yoga and
HarfBuzz libraries and the Java application; the native builder owns those final
build and runtime checks. Only x64 was exercised in this probe.

## Alternate official Adoptium devkits

The Adoptium [Temurin build FAQ](https://github.com/adoptium/temurin-build/blob/master/FAQ.md)
identifies CentOS 7/glibc 2.17 build environments and GCC 14.2 devkits for JDK25+.
The following release assets and SHA-256 values were independently cross-checked
against the official release API, checksum sidecars (x64), and the pinned
[infrastructure checksums](https://github.com/adoptium/infrastructure/blob/9909c5a7b9d04e5fe7c9538de83ba1273f6ec1f3/ansible/playbooks/AdoptOpenJDK_Unix_Playbook/roles/devkit/vars/main.yml).
These are published checksums, not a claim that both archives were locally built
or that their resulting Yoga/HarfBuzz libraries have already passed runtime tests.

### Linux x64

- Release: `gcc-14.2.0-Centos7.9.2009-b01`
- Archive: [devkit-gcc-14.2.0-Centos7.9.2009-b01-x86_64-linux-gnu.tar.xz](https://github.com/adoptium/devkit-binaries/releases/download/gcc-14.2.0-Centos7.9.2009-b01/devkit-gcc-14.2.0-Centos7.9.2009-b01-x86_64-linux-gnu.tar.xz)
- SHA-256: `e497fdfa04cf02a606b724b5b8dd5a198be2d79ca22f2f90fada89d31656a491`
- Published size: 502,602,168 bytes.

### Linux ARM64

- Release: `gcc-14.2.0-Centos7.6.1810-b01`
- Archive: [devkit-gcc-14.2.0-Centos7.6.1810-b01-aarch64-linux-gnu.tar.xz](https://github.com/adoptium/devkit-binaries/releases/download/gcc-14.2.0-Centos7.6.1810-b01/devkit-gcc-14.2.0-Centos7.6.1810-b01-aarch64-linux-gnu.tar.xz)
- SHA-256: `9ea46a844332375bef62517f000b6319cb39611b9319a6787c26d5a137d3729f`

The devkits contain compiler/binutils/sysroot components. After verifying the
archive, inspect its `devkit.info`, the compiler's `-print-sysroot`, and
`-print-search-dirs`; configure CMake to use the intended CentOS 7 sysroot. Do not
let host Ubuntu headers, startup objects or libc silently enter the link.

## Required acceptance before claiming CentOS 7 support

1. Run the compiler and a `std::bit_cast` C++20 probe in the old-glibc build image,
   or explicitly compile against its verified old sysroot.
2. Build the unchanged official Yoga/HarfBuzz sources with the chosen compiler.
3. Inspect **both** resulting ELF objects using `readelf --version-info` and
   reject any required `GLIBC_*` version newer than `2.17`. Inspect `NEEDED`
   dependencies as well; statically linking libstdc++ does not remove glibc needs.
4. Load both shared libraries on an actual CentOS 7/glibc 2.17 runtime and run Yoga
   layout and HarfBuzz shaping. Inspecting the file on Ubuntu is insufficient.
5. Load the packaged classifier JAR with the real supported JDK in that runtime,
   then generate and read a representative PDF. The JVM's own glibc requirement
   must independently fit the target, too.

The x64 and ARM64 artifacts require separate native-runtime evidence. A checksum,
release name, compiler version, successful compilation, or CI configuration alone
is not proof that the final program runs on CentOS 7.

# dsl-pdf-java

Java 命名空间为 **`cn.lihongjie.pdf`**，Gradle group 为 **`cn.lihongjie`**。
Java 22+ 正式 FFM，使用已验证的官方 Yoga 3.2.1 和 HarfBuzz 8.3.0。

## 构建和验证

仓库包含 Gradle 9.2.1 Wrapper，发行包 SHA-256 已固定。无需安装 Maven 或系统 Gradle。

```sh
export JAVA_HOME=/path/to/jdk22-or-newer
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew check nativeJar
./gradlew :renderer-java:generateInvoice
./gradlew :renderer-java:packagedSmoke
```

Windows 使用 `gradlew.bat`。开发者从源码构建原生库需要 Python 3.9+、CMake 3.20+、
C/C++20 编译器；普通应用消费预编译 JAR 时不需要这些工具。

已准备经过校验的 `build/native/<platform>/` 时，可跳过源码编译：

```sh
./gradlew -Pnative.skipBuild=true check nativeJar
# 多次调用验证脚本时，也可设置 DSL_PDF_NATIVE_PREBUILT=true。
```

`clean` 会清理 build 下的预编译输入；该模式先 clean，再恢复预编译包，再运行验证。
省略 skipBuild 时由固定源码重新构建，不从系统里碰运气寻找 Yoga/HarfBuzz。

## 程序中嵌入预编译库

构建产物包括各模块的 Java JAR，及
`build/libs/dsl-pdf-java-<version>-natives-<platform>.jar`。Java 基础 JAR 不暗藏开发机
原生库；将匹配平台的 native JAR 加入应用 runtime classpath 即可。也可以同时包含五个
不同平台 JAR，由 JVM 所在平台自动选择。应用仍需正常配置 PDFBox/ICU 等 Java 依赖。

```kotlin
// 同一 Gradle 多模块工程内：
implementation(project(":renderer-java"))
runtimeOnly(files(rootProject.file("build/libs/dsl-pdf-java-0.1.0-natives-linux-x64.jar")))
```

原生资源位于 `META-INF/native/<platform>/`，包含版本/校验清单、动态库和许可。
首次调用时，`cn.lihongjie.pdf.infra.nativeio.NativeLibraries` 会验证版本及 SHA-256，
按用户与内容 hash 解压到私有缓存，再由 FFM 加载绝对路径。使用文件锁和原子移动，
不在运行时执行 CMake、编译器或联网下载。

默认缓存位于 JVM 临时目录，可用
`-Dcn.lihongjie.pdf.native.cache=/writable/exec-enabled/cache` 调整。
特殊部署可显式设置 `cn.lihongjie.pdf.yoga.library`、`cn.lihongjie.pdf.harfbuzz.library`；
显式路径是调用方提供的覆盖，不适用 JAR 清单校验。
运行 JVM 添加 `--enable-native-access=ALL-UNNAMED`，命名模块按实际模块授予 native access。
打 fat JAR 时保留每个平台的资源目录及许可文件。

`packagedSmoke` 仅以 Java JAR + native classifier JAR 为 classpath，并清空运行时 PATH，
生成三页 PDF，以验证运行阶段不依赖开发目录、外部编译器或手工库路径。

## 平台与运行库边界

| 平台 classifier | 原生文件 | CI runner |
|---|---|---|
| linux-x64 | libyoga.so、libharfbuzz.so | ubuntu-24.04 / CentOS 7、GCC 11 容器构建 |
| linux-arm64 | libyoga.so、libharfbuzz.so | ubuntu-24.04-arm / manylinux 2.28 容器构建 |
| windows-x64 | yoga.dll、harfbuzz.dll | windows-2025 |
| macos-x64 | libyoga.dylib、libharfbuzz.dylib | macos-15-intel |
| macos-arm64 | libyoga.dylib、libharfbuzz.dylib | macos-15 |

各平台在对应主机上编译并执行测试，不能把 Linux `.so` 改名为 Windows `.dll`。
WSL 中的 Linux JVM 选择 Linux 原生库，与宿主机 Windows 的 DLL 不互通。
Linux 为 glibc ABI，不包含 Alpine/musl。GNU C++ 运行库静态链接，HarfBuzz 关闭可选的
FreeType/ICU/GLib 等原生依赖；Java ICU4J 不受此影响。Windows 使用静态 MSVC runtime，
macOS 设置部署目标并记录实际依赖。ABI、版本及库 hash 均在清单中审计。

本机实际构建/运行只覆盖 **Linux x64**：CentOS 7 专用构建的两库最高要求 GLIBC **2.14**，
已在 glibc 2.17 容器内通过完整 FFM/PDF 验收。Linux x64 CI 强制 `--max-glibc 2.17`；
ARM64 当前使用 manylinux 2.28，不能沿用 x64 的 CentOS 7 结论。
五个平台已在独立仓库的 GitHub CI 中实际通过，详见 [CI 验收](CI-VALIDATION.md)。
以每份包的 `manifest.json` 实际运行库
审计为准，不能仅凭 classifier 宣称适合所有 Linux 发行版。

CI 上传每个平台的预编译 native JAR、Java JAR、许可和测试证据；本仓库独立维护，不关联上游 Git 历史；[v0.1.0 Release](https://github.com/lihongjie0209/dsl-pdf-java/releases/tag/v0.1.0) 已公开。

## CentOS 7 验证

CentOS 7 的目标是 glibc **2.17**。当前 Ubuntu 开发机生成的 2.38 原生包不能用于它。
专用构建需要在 CentOS 7 用户空间中使用支持 C++20 的编译器，静态链接 GNU C++
运行库，并将两个引擎的符号上限锁定为 2.17。

已实测 Temurin **25.0.3+9** 在 CentOS 7.9 容器内以空 PATH、断网方式启动，
其全部 72 个 ELF 的 GLIBC 需求不超过 2.17。Java API 基线仍为 **22+**。
完整 PDF 验收已通过：断网、空 PATH、全新缓存、仅 JAR，三页 PDF 的 70 条记录完整。
专用构建使用 `python3 native/centos7/build.py --output build/native/linux-x64`，
再以 `./gradlew -Pnative.skipBuild=true check nativeJar` 打包。可复现验收命令见
[JDK 与 CentOS 7 验证](native/centos7/JDK-COMPATIBILITY.md)。
容器验证覆盖 CentOS 7 用户空间，不代表已认证裸机的旧 3.10 内核。

## 兼容性与示例

- [Java API 与首版功能](java-renderer/README.md)
- [47 组原版对照及复杂场景](java-renderer/compatibility/README.md)
- [生成式分页验证](java-renderer/compatibility/PROPERTY-CASES.md)
- [原生源码、版本与审计](native/README.md)

```sh
bash java-infra/scripts/verify-capabilities.sh
bash java-renderer/scripts/verify-parity.sh
```

对照另需 Node/npm、Python3 与 Poppler。样例输出位于 `java-renderer/build/java-invoice.pdf`，
打包运行验证输出位于 `java-renderer/build/packaged-smoke.pdf`。

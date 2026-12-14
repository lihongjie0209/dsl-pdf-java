# CentOS 7：JDK 与运行时验证

本记录只报告已经执行的检查。已使用 **Temurin 25.0.3+9 Linux x64**，在
CentOS 7.9 / glibc 2.17 用户空间完成 **Java 22 FFM + Yoga 3.2.1 + HarfBuzz 8.3.0
+ PDF 生成**的实际运行验收。运行仅依赖 JAR，容器断网、PATH 为空，原生库由 JAR
解压到全新缓存；不需要运行时编译器。

## 已验证 JDK

使用本机 `/root/.sdkman/candidates/java/25.0.3-tem`，发行标识
`Temurin-25.0.3+9`，Java runtime `25.0.3+9-LTS`，x86_64。项目编译目标仍为 Java 22，
不需要 `--enable-preview`；该 JDK 是本次实际测试的运行时，而非要求所有用户使用同一
本机路径。

| 实际 ELF 文件 | 最大所需 GLIBC |
|---|---|
| `bin/java` | 2.2.5 |
| `lib/server/libjvm.so` | 2.17 |
| `lib/libjava.so` | 2.15 |
| `lib/libawt_headless.so` | 2.2.5 |
| `lib/libfontmanager.so` | 2.17 |
| `lib/libfreetype.so` | 2.14 |

已递归检查整个 JDK 的 **72 个 ELF 文件**，没有文件要求高于 GLIBC 2.17 的符号。
不是仅检查 launcher：`libjvm.so`、字体管理器等实际 native 部件也已覆盖。
`libjvm.so` 的 `DT_NEEDED` 为 libc、libm、libdl、libpthread、librt 与 ELF loader，
不依赖系统动态 libstdc++。

此 JDK 的两个校验值：

```text
bin/java
ac3505f0c58282f00a6585591324a86b038c89cd171105fe42a1a0cf2f13b517
lib/server/libjvm.so
5dffa2b4bcdff59ab3499b1a7039d338461d0ba1fb66154a22f5640861e64456
```

官方 Adoptium 构建 FAQ 也将现代 Linux x64 构建基线列为 CentOS 7 / glibc 2.17，
JDK 25 使用 GCC 14 系列 devkit；这解释了为何现代 JDK 版本本身不必要求新 glibc。
但其他供应商或自行在新发行版构建的 JDK 不应自动沿用此结论。
来源：[Adoptium temurin-build FAQ](https://github.com/adoptium/temurin-build/blob/master/FAQ.md)、
[Temurin 25 发布说明](https://adoptium.net/news/2025/09/eclipse-temurin-25-available/)。

## 实际 CentOS 7 用户空间启动

已执行 Docker 镜像 `quay.io/centos/centos:7`，本地实际标识：

```text
sha256:e4ca2ed0202e76be184e75fb26d14bf974193579039d5573fb2348664deef76e
CentOS Linux release 7.9.2009 (Core)
glibc 2.17
openjdk version "25.0.3" 2026-04-21 LTS
OpenJDK Runtime Environment Temurin-25.0.3+9
```

JDK 以只读 bind mount 放入容器，没有安装或复制宿主机 glibc。
`runtime-verify.py --jdk-only` 已以 **`--network none`、空 PATH** 成功执行普通和
headless `java -version`，并输出完整机器可读审计结果。
本次临时证据：`/tmp/dsl-pdf-java-centos7-jdk-proof/runtime-report.json`。

Docker 容器共享宿主机 Linux/WSL 内核；这证明的是 CentOS 7 用户空间与 glibc ABI，
不是 CentOS 7 原生 3.10 内核、所有老 CPU 或 GUI/X11 环境认证。ARM64 需要自己的
JDK、镜像和原生 bundle，不能把本次 x64 结果外推过去。

## 完整 PDF 验收结果

已在上述 CentOS 7 镜像中运行 `cn.lihongjie.pdf.examples.GenerateInvoice`。
独立验证目录只包含 14 个 Java/第三方 JAR 和单独打包的 CentOS 7 native JAR；
classpath 不含 classes/resource 目录，也没有裸原生库路径覆盖。
Yoga 和 HarfBuzz 均通过 GLIBC 2.17 上限审核，两个 SO 实际解压并加载。
Java 22 FFM 独立探针直接调用容器 libc 的 `getpid()` 与 `strlen()`，结果为
`getpid=1, strlen=11`，验证正式版 FFM API 在该环境运行。

生成 PDF 经宿主机 Poppler 独立验收：**3 页 A4，70 条记录完整、顺序正确且无重复**；
中文标题“采购合同”和合计 `14,000.00` 可提取。PDF 为 25,618 字节，SHA-256：

```text
37ccfd5c4df4396f94988dc8144a3ce93f2145a11cd34018055af41ef97cae21
```

本次临时机器证据：

- `/tmp/dsl-pdf-java-centos7-full-runtime-proof/evidence/runtime-report.json`，`success: true`。
- `/tmp/dsl-pdf-java-centos7-full-runtime-proof/evidence/runtime-93pvjmxo/output/poppler-report.json`。
- 同目录 `runtime-smoke.pdf` 与 `runtime-smoke.txt`。

反向门禁也已验证：旧 Ubuntu 原生库要求 GLIBC 2.38，脚本在容器运行前正确拒绝；
证据 `/tmp/dsl-pdf-java-centos7-negative-proof/runtime-report.json`，`success: false`。
这些临时文件用于本次运行证据；后续 CI 应保存每次运行产生的报告和 PDF。

## 可重复执行的 gate

宿主机要求 Python 3、Docker、GNU readelf，以及已在本地的 CentOS 7 镜像。
脚本不会下载镜像、安装容器软件或编译原生代码。

```sh
python3 native/centos7/runtime-verify.py \
  --jdk /path/to/temurin-25 \
  --jdk-only \
  --output build/centos7-jdk-proof
```

原生 bundle 构建完成后，先生成当前 Java runtime classpath，再使用 **JAR-only** 模式：

```sh
./gradlew :renderer-java:jar :renderer-java:writeRuntimeClasspath
python3 native/centos7/runtime-verify.py \
  --jdk /path/to/temurin-25 \
  --app-jar java-renderer/build/libs/renderer-java-0.1.0-SNAPSHOT.jar \
  --runtime-classpath-file java-renderer/build/runtime-classpath.txt \
  --native-jar /path/to/verified-centos7-natives-linux-x64.jar \
  --repository "$PWD" \
  --output build/centos7-runtime-proof
```

完整模式会：

1. 审核 JDK 全部 ELF 和两个原生库的 GLIBC 符号上限为 2.17。
2. 校验原生 classifier、固定引擎版本和 manifest SHA-256。
3. 将 Java 及依赖 JAR 复制到独立目录，忽略并记录 classpath 中的 classes/resource
   目录；拒绝其他 JAR 隐藏的 Linux host 原生库，避免误用 Ubuntu 版本。
4. 在实际 CentOS 7 中以空 PATH、断网、全新提取缓存运行
   `cn.lihongjie.pdf.examples.GenerateInvoice`，不给任何裸原生库路径覆盖。
5. 要求 PDF 文件头正确、实际生成文件，并确认两个 SO 已从 JAR 解压到全新缓存。
6. 输出 `runtime-report.json`，记录镜像 ID、JDK/原生 ELF、JAR hash、运行日志、
   PDF hash 和实际解压文件。失败返回非零；必须 `success: true` 才能宣布整体验收通过。

Java assets/repository 与 JDK 均只读挂载，只有独立验证目录可写；验证不会覆盖当前
`build/native/linux-x64` 的宿主机 bundle。生成的 PDF 可再由 Poppler 检查页数及文本。

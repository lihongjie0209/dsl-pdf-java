# dsl-pdf-java

基于 Java DSL 的 PDF 排版与生成库。Java 包前缀 `cn.lihongjie.pdf`，Gradle group `cn.lihongjie`。
本仓库独立维护，使用全新 Git 历史；不是 React PDF 的 fork，不包含 React 应用或上游源码树。
Java 运行时无需 Node.js。

- **Java 22+**：正式 FFM API；本地使用 Temurin 25 验证。
- **布局**：官方 Yoga 3.2.1 C ABI，Java 管理节点和测量回调。
- **文本**：HarfBuzz 8.3.0、FontBox、ICU4J；字体注册、断行、分页。
- **输出**：PDFBox；文本、Flexbox 容器、PNG/JPEG、字体子集、元数据。
- **部署**：按平台打包原生库 JAR，校验 SHA-256 后自动提取加载。

## 构建

```sh
./gradlew check nativeJar
./gradlew :renderer-java:generateInvoice
```

从源码构建原生库还需 Python 3、CMake、C++20 编译器；消费预编译包不需要编译工具。
Windows 使用 `gradlew.bat`。首版 [v0.1.0](https://github.com/lihongjie0209/dsl-pdf-java/releases/tag/v0.1.0) 已公开，Maven Central 已发布：`cn.lihongjie:dsl-pdf-java:0.1.0`，见[发布验证记录](RELEASE-0.1.0.md)。

```kotlin
dependencies {
    implementation("cn.lihongjie:dsl-pdf-java:0.1.0")
    runtimeOnly("cn.lihongjie:dsl-pdf-java:0.1.0:natives-linux-x64")
}
```

按运行平台选择对应 native classifier，运行 JVM 需 `--enable-native-access=ALL-UNNAMED`。

## CentOS 7 / Linux x64

宿主机安装 Docker 后，在固定 CentOS 7 构建环境中编译：

```sh
python3 native/centos7/build.py --output build/native/linux-x64
./gradlew -Pnative.skipBuild=true check nativeJar :renderer-java:packagedSmoke
```

构建强制 GLIBC ≤2.17；本地两个 SO 实测最高要求2.14。
完整 CentOS 7 容器验收已通过：Temurin25、断网、空 PATH、仅JAR、全新缓存，生成三页PDF。
这是用户空间验证；不等于裸机3.10内核或ARM64已认证。Java基线仍为22+。

## GitHub Actions

[构建与验证](https://github.com/lihongjie0209/dsl-pdf-java/actions/workflows/java-infrastructure.yml)覆盖 Linux x64/ARM64、Windows x64、macOS x64/ARM64。
Linux x64 额外在独立 CentOS 7 容器中执行完整 FFM/PDF 验收。
每个平台上传 Java JAR、native classifier JAR、许可和测试报告。
五个平台及Java22/25对照已全部通过：[实际成功运行](https://github.com/lihongjie0209/dsl-pdf-java/actions/runs/49248043537)。
验收范围、Windows条件跳过及产物说明见 [CI验收记录](CI-VALIDATION.md)。

## 能力和兼容范围

[Java API](java-renderer/README.md) · [构建与部署](JAVA.md) · [CentOS 7](native/centos7/README.md) · [验收](java-renderer/VALIDATION.md)

现有114项Java测试；47组固定文档与独立npm发布版对照，43组一致、4组精确归档的差异；
20组独立PDF检查为19组一致、1组归档差异。另含192个生成式文档和100页压力样例。
目前以LTR Latin/CJK为主，尚不支持完整复杂文字、RTL或原版所有断词/分页行为。
Node.js仅用于开发时的可选兼容性对照。

## 许可

MIT。第三方引擎、字体、对照基线分别遵循其自身许可，详见 [第三方说明](THIRD_PARTY_NOTICES.md)。

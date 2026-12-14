# Java PDF capability infrastructure

先独立验证基础能力，再建设段落、分页和文档 API。此目录是选型验证工作区，
不是可以直接替代 React PDF 的 SDK。一次测试通过只证明对应的验收范围。

完整的模块清单、替代方案与上层准入门槛见 [CAPABILITIES.md](CAPABILITIES.md)，
实际执行结果见 [VALIDATION.md](VALIDATION.md)。

## 模块与依赖

| 模块 | 实现路线 | 输出契约 | 上层依赖前的验收门槛 |
|---|---|---|---|
| [`layout-yoga`](../java-yoga/README.md) | 官方 Yoga C++ + Java 22 FFM | 盒子尺寸、相对坐标、测量约束 | 同版本官方 WASM 对照、回调 ABI、生命周期、失败恢复 |
| [`font`](font/README.md) | FontBox | 字体单位、GID、advance、字体子集及 GID 映射 | 固定字体数据验证、缺字处理、子集重开与嵌入测试 |
| [`shaping`](shaping/README.md) | 官方 HarfBuzz C ABI + FFM | GID、UTF-16 cluster、advance、offset | 连字、kerning、复杂文字、资源释放、实际版本与 fontkit 差异 |
| [`unicode`](unicode/README.md) | ICU4J | UTF-16 边界与方向 runs | 组合字符、emoji、CJK 换行、双向文本及逻辑文本保留 |
| [`pdf-output`](pdf-output/README.md) | PDFBox + 显式字形映射 | PDF 字节、可检索的源文本 | 正确 GID/坐标、字体嵌入、提取及栅格化；复杂簇与子集另设门槛 |
| [`font-registry`](font-registry/README.md) | 不可变 Java 字体匹配与回退 | 真实 FontProgram 与整字素覆盖 | 字重、缺字、回退、并发隔离 |
| [`paragraph`](paragraph/README.md) | ICU 机会 + 贪心选行 + 逐行 shaping | 来源区间、文本行、baseline、字形 runs | LTR 拉丁文/中文；最优断行差异明确保留 |

```mermaid
flowchart TD
  Font[font] --> Shaping[shaping]
  Unicode[unicode] --> Paragraph[paragraph：LTR 首版]
  Shaping --> Paragraph
  Paragraph --> Yoga[layout-yoga 测量回调]
  Font --> Pdf[pdf-output]
  Shaping --> Pdf
  Yoga --> Pagination[Java 文档组件与分页：首版]
  Paragraph --> Pagination
  Pagination --> Pdf
```

图中的依赖表示能力关系，不要求模块之间都通过构建配置互相依赖。例如 shaping
可直接读取同一份字体字节；font 负责字体选择和解析契约。

## 验收规则

1. 每个模块固定依赖版本，声明输入输出的单位、索引、所有权和线程规则。
2. 库适配、FFM、Java 移植均可采用；没有验证证据时只记为候选。
3. 记录“通过的能力”与“剩余门槛”，不能将基础用例通过等同于完整替代。
4. 跨模块验证必须使用同一字体字节、同一源文本、同一语言/方向/feature 设置。
5. 行宽必须来自最终绘制的字形与 advance，不能分别测量和输出两套字形。
6. GID 在字体子集化后可能改变，输出端必须消费映射；Unicode cluster 不能丢失。
7. 版本不同或算法不同引起的差异要归档并决定接受策略，不能放宽阈值掩盖。
8. 未通过生产所需门槛的模块禁止作为上层开发的已完成依赖。

## 构建与验证

要求 JDK 22+、Gradle Wrapper 9.2.1；从源码构建原生库还需 Python、CMake 和 C++20
编译器。Yoga 与 HarfBuzz 均固定官方源码和 SHA，按平台构建并嵌入 native classifier
JAR；运行时校验并解压加载。预编译部署无需编译器，平台实测边界见 [JAVA.md](../JAVA.md)。

```sh
# 当前本机已安装的 JDK；可替换为自己的 JDK 22+ 路径。
export JAVA_HOME=/root/.sdkman/candidates/java/25.0.3-tem
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew check nativeJar
java-yoga/scripts/verify-parity.sh
java-yoga/scripts/test-build-pin.sh
```

包含 JS 原版对照的完整验收入口：

```sh
bash java-infra/scripts/verify-capabilities.sh
```

不使用 `--enable-preview`。FFM 运行时通过 `--enable-native-access=ALL-UNNAMED`
授权（测试配置已包含）。本机验证平台为 Linux x86_64；CI 配置为 Ubuntu 24.04
的 JDK 22/25，但在实际运行前不能将 CI 配置视为远端测试已通过。

## 后续开发门槛

当前已在验证通过的中文/拉丁文路径上建设 [Java renderer](../java-renderer/README.md)，
包括段落、页面拆分和 `Document/Page/View/Text/Image` API。RTL、最优断行、动态页码、
SVG 和 Spring Boot 集成继续按各自验收范围推进。旧 PDF 原型保留在独立 worktree，
新 API 以实际 Gradle 测试、React PDF 快照和独立 Poppler 验证为依据。

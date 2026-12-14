# 验证记录

最新上层验收见 [java-renderer/VALIDATION.md](../java-renderer/VALIDATION.md)：
当前完整 Java 测试合计 114 项通过。以下表格保留基础设施首批验收的范围与记录；
其中“尚未实现”的历史项目，以最新 renderer 文档和能力清单为准。

本机：Linux x86_64 / WSL，Temurin JDK 25.0.3，编译目标 Java 22，Gradle 9.2.1。
这是本地验收记录，不是远端 CI 已运行的证明。

统一入口 `JAVA_HOME=/path/to/jdk22+ bash java-infra/scripts/verify-capabilities.sh`
已在上述环境完整执行，退出码为 0。原始本地日志位于
`/tmp/react-pdf-capabilities-verification.log`；该临时日志不作为长期版本化证据，
可执行脚本、固定输入、JS 基线及测试源码才是可重新生成的依据。

| 检查 | 结果 | 证据/复现方式 |
|---|---|---|
| Java 多模块构建 | 通过 | `./gradlew check nativeJar` |
| Yoga Java 生命周期与 FFM | 16 测试通过 | `java-yoga/build/surefire-reports` |
| 官方 Yoga 原生 C ABI | 1 CTest 通过 | 构建时自动执行，含 struct-return measure ABI |
| Yoga 官方 WASM 对照 | 14/14 通过 | `java-yoga/scripts/verify-parity.sh`，容差 0.0001 输入单位 |
| Yoga 比较器失败检测 | 4 测试通过 | 缺节点/文件、无效数字、次序与尺寸差异、空集合 |
| 源码归档损坏拒绝 | 通过 | `java-yoga/scripts/test-build-pin.sh` |
| 错误 Java 版本 | 通过 | JDK21 下 `./gradlew help` 非零退出，明确要求 JDK22+ |
| 字体 FontBox 能力 | 8 测试通过 | 字体 hash、fontkit 数值、子集 GID/轮廓/宽度、嵌入与限制 |
| HarfBuzz shaping | 9 测试通过 | 实际 runtime 8.3.0，包含仓库 Arabic 字体，无系统字体跳过 |
| ICU Unicode 能力 | 9 测试通过 | ICU76.1 / Unicode16、grapheme/换行机会/bidi/非法 UTF-16 |
| fontkit 与 HarfBuzz 对照 | 8/8 一致 | 同字体 hash、GID 与全部 advance/offset 精确对照；不宣称 cluster 对照 |
| bidi-js 与 ICU 对照 | 4/4 一致 | 同输入的逻辑方向 runs 起止位置与 level 精确对照 |
| PDF 字形输出 | 5 测试通过 | GID、原始 cluster 提取、渲染、子集 GID 映射、输入拒绝 |
| 独立 PDF 阅读路径 | 通过当前两份样例 | Poppler `pdftotext` 提取 `office affinity` 和 `ffi`；`pdftoppm` 渲染并检查 |

首批 Java 专项合计 **47 个测试，0 失败、0 跳过**。测试数量不代表覆盖所有字体或
排版能力。字体、shaping 与 Unicode 的更广泛 JS 对照由 compatibility 模块另行记录。

输出样例（构建生成，不提交二进制）：

- `pdf-output/build/shaped-ligatures.pdf`：真实 HarfBuzz 连字、全字体嵌入和 ToUnicode。
- `pdf-output/build/subset-ligature.pdf`：原始 `ffi` GID → FontBox 子集 GID → PDF。

## 已发现并修复的边界

- 测量回调失败后，Yoga 可能缓存零尺寸兜底结果；现在在传播异常前重新标脏失败节点，
  验证同一回调在下一次布局可恢复。
- FontBox `getFontBBox()` 已归一化到 1000 单位；font 模块使用 head 原始单位，PDF
  descriptor 使用正确的归一化结果，避免二次缩放。
- 任意 GID 子集不能保留旧 cmap/GSUB/GPOS；输出端显式使用 old→new 映射。
- PDF ToUnicode 输入拒绝孤立代理项，避免 UTF-16 编码时静默替换字符。
- FFM 节点不暴露原生地址；禁止已关闭访问、重复挂载、环、跨线程使用及回调内修改树。

## 未通过、不得推断的能力

- 中文字体与段落端到端验收、复杂文本的多字形 cluster/RTL PDF 文本映射。
- 段落布局、textkit 断行一致性、分页、React/Java 文档组件。
- 完整字体格式覆盖、fallback、变量/彩色字体。
- HarfBuzz 的可复现跨平台分发；Windows/macOS 原生运行验收。
- PDF/A、无障碍、表单、签名和生产文档性能。

这些项目需要新的验收证据或替代实现，不会因为已有测试通过而自动解除。

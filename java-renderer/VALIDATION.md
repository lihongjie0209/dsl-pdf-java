# Java renderer 验收

本机 Linux x64 / WSL、Temurin JDK25.0.3、Java 编译目标22、Gradle Wrapper9.2.1。
Java 包名前缀 `cn.lihongjie.pdf`，Gradle group `cn.lihongjie`。

## 当前执行结果

| 检查 | 结果 |
|---|---|
| Gradle 多模块 check | 114 项 Java 测试，0 失败、0 错误、0 跳过 |
| 固定复杂文档 | 47 组：43 一致、4 组精确归档的差异 |
| 独立 Poppler PDF | 20 组：19 文本/坐标一致、1 组原文提取差异双侧固定 |
| 生成式分页验证 | 192 个确定性文档，精确填满±epsilon、嵌套装饰、混合原子块、非均匀字体、widows/orphans、软换行 |
| 压力样例 | 2,000 个唯一文本行，100 页；来源区间、顺序及边界验证通过 |
| 对照工具失效检测 | 7 项 Node 测试；含报告、缺失/无效数据、伪造差异、失败后旧输出与后续样例隔离 |
| 原生构建基础设施 | 11 项 Python 测试、实际 CTest 与 Yoga/HarfBuzz 符号/版本检查通过 |
| 原生资源加载 | 8 项测试包含平台映射、版本/校验、并发解压、缓存损坏、路径覆盖（计入 Java 总数） |
| JAR-only 部署验证 | 无原生库路径覆盖，classpath 仅 JAR，运行 PATH 为空，成功生成三页 PDF |
| 基础能力回归 | Yoga WASM14组、fontkit/HarfBuzz8组、bidi-js/ICU4组通过 |

Java 测试分布：Yoga16、font8、font-registry4、shaping9、unicode9、paragraph10、
PDF输出8、native-runtime8、renderer42，共114。JS/Python、192个循环文档和100页样例
不重复计为独立 Java 测试方法。

## 复现

```sh
export JAVA_HOME=/path/to/jdk22-or-newer
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew check nativeJar :renderer-java:packagedSmoke
bash java-infra/scripts/verify-capabilities.sh
bash java-renderer/scripts/verify-parity.sh
```

使用预编译输入时设置 `DSL_PDF_NATIVE_PREBUILT=true`，或为 Gradle 增加
`-Pnative.skipBuild=true`。验证另需 Node/npm、Python3 与 Poppler。
Gradle XML/HTML 报告在各模块 `build/test-results/test` / `build/reports/tests/test`。
机器可读结果在 `compatibility/output/{compatibility-report,pdf-bounds-report}.json`。

## 精确保留的兼容差异

| 样例 | 差异 |
|---|---|
| 07 | textkit 最优断行/词间距调整与 Java 贪心选行不同 |
| 21 | 原版满页后显式 break 会额外产生空白页；Java 直接使用下一页 |
| 40 | 原版为长标识符插入断词连字符；Java 按 grapheme 边界换行，保留原始字符 |
| 45 | 原版快照包含零高度空文本续页标记；Java 省略，六页真实文字及 Poppler 坐标仍一致 |
| PDF37 | 原版提取遗漏源 grapheme 中的组合分音符，Java 保留源 UTF-16；完整阅读器结果双侧固定 |

47组原始输入未删改；严格比较不启用 manifest 时仍失败。归档必须精确匹配原版和
Java 的完整结果，并包含说明；不是忽略字段、删字符或扩大几何容差。
PDF37也不做 Unicode normalize 来隐藏差异。

## 新样例促成的修复

- 显式 lineHeight 的 JSON 转换对齐原版“先样式解析、后继承”的18pt默认字号语义。
- 允许字体对可规范组合的 grapheme 使用现有字形；保留原始文本和真实 shaping 缺字检查。
- 末尾硬换行仍计入来源区间，不再生成额外空段落；CR/LF终止符仅做表示层转换。
- 分页后有限高度片段重新交给官方 Yoga；保留已拆分文本行，避免重复原段落。
- 明确清除 Yoga 物理边距并限制片段原边界，防止属性测试发现的重复位移/溢出。
- 绘制对齐忽略边界空格的缩进效应，与 textkit 一致，但源文本和测量结果不被删除。

## 平台范围

当前实际运行只覆盖 Linux x64；Windows/macOS/ARM64 验证矩阵已经配置，未在本会话
中运行。原生库的 glibc 实际要求与 CentOS7专项验收见根 [JAVA.md](../JAVA.md)
及 [native/centos7](../native/centos7/) 说明。不能由一个平台的通过外推全部平台。

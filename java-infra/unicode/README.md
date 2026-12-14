# Unicode 基础能力

独立 Gradle 模块 `cn.lihongjie:unicode:0.1.0-SNAPSHOT`，Java 22+，固定 `ICU4J 76.1`。运行时可调用 `UnicodeServices.versions()` 确认 ICU `76.1.0.0` 与 Unicode 数据 `16.0.0.0`。

只提供 Unicode 基础操作，没有文档节点、字体选择、字形整形、段落排版、分页或 PDF 输出依赖。

```java
import cn.lihongjie.pdf.infra.unicode.UnicodeServices;

var clusters = UnicodeServices.graphemes("e\u0301👩‍👩‍👧‍👦中文");
var opportunities = UnicodeServices.lineBreaks("中文（测试），下一句。");
var directions = UnicodeServices.bidi("Latin العربية עברית");
```

## 接口语义

- **所有偏移均为原始 Java String 的 UTF-16 code unit 偏移**，范围为 `[start,end)`。既不是 UTF-8 字节偏移，也不是 code point 或 glyph 索引。
- `graphemes`：ICU extended grapheme cluster 边界，遵循其 Unicode 版本的 UAX #29；组合字符、代理对、emoji ZWJ 序列不应被任意拆开。
- `lineBreaks`：ICU UAX #14 断行机会，默认 Locale.ROOT，可传入显式 locale 获得其语言规则。返回边界后的偏移和 SOFT/HARD；不会根据宽度选择实际换行，不做英文断词。结尾边界可能是 SOFT，显式换行对应 HARD。
- `bidi`：ICU UAX #9 的嵌入级别与方向 runs，支持明确 LTR/RTL 或 AUTO_LTR/AUTO_RTL。`logicalRuns` 按原文顺序覆盖输入；`visualRuns` 仅给出视觉 run 顺序，**run 内的字符仍为原文逻辑顺序**。不要直接反转 RTL 字符串；应将 run 与其方向交给字形整形和后续按行重排阶段。
- `paragraphLevel` 是 ICU 对输入返回的 paragraph level。调用者应先按段落组织输入；此接口不输出逐段落元数据，也不进行排版后的逐行 bidi 重排。
- 不做 Unicode normalization，不替换字符，不修改输入。孤立高/低代理项会显式抛 `IllegalArgumentException`，null 输入抛 `NullPointerException`。
- 输出集合不可变。每次调用创建独立 ICU 对象，可并发调用。

## 与 React PDF 的关系

当前 React PDF `packages/textkit/src/engines/bidi/index.ts` 使用 `bidi-js` 得到 UTF-16 级别并组成逻辑 runs；`packages/textkit/package.json` 还依赖 `unicode-properties`。本模块采用 ICU，**不承诺与这些 JS 库在 Unicode 版本、locale tailoring、控制字符、未分配字符和边界情况上的输出完全一致**。版本升级必须重新执行边界和兼容样例。

ICU 双向处理、断行机会与 HarfBuzz shaping 是不同能力：ICU 不代替字体 glyph mapping，glyph shaping 不代替段落 bidi 或实际断行算法。

## 验收

```bash
# JAVA_HOME 指向 JDK22+，验收环境使用 JDK25 编译 release22
./gradlew :unicode:test
```

测试覆盖：组合音标、代理对 emoji、ZWJ 家庭、肤色修饰、区域旗帜、中文标点、CRLF 强制断行、希伯来/阿拉伯/拉丁混排、逻辑文本无损 roundtrip、visual run 顺序、空串、错误代理项、不可变结果及并发隔离。固定测试并不等于穷尽 Unicode 一致性测试集。

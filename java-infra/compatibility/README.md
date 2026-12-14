# 基础能力与 React PDF 依赖的实测对照

这不是 PDF 或段落引擎。独立运行相同字体、文本、特性开关及方向，验证 Java 基础能力与当前 React PDF 依赖的差异。

- JS 基线：锁定 `fontkit 3.0.0`、`bidi-js 1.0.3`，通过 npm 实际运行生成，完整依赖由 lockfile 锁定。
- Java：HarfBuzz 正式 FFM 模块与 ICU4J76.1 Unicode 模块，JDK22+。
- 输入：`cases.json`；仓库内 Roboto Regular、Noto Sans Arabic Regular，读取前两端都检查 SHA256，既不复制字体也不依赖系统字体。
- `baseline/fontkit-3.0.0_bidi-js-1.0.3.json` 是真实生成的 JS 输出。当前实测 HarfBuzz8.3.0 与 ICU76.1：**8 个 shaping 样例、4 个 bidi 样例全部精确匹配**。

## 一键验收

```bash
# 从仓库根执行；JAVA_HOME 指向 JDK22+；系统安装官方 HarfBuzz 动态库
bash java-infra/compatibility/scripts/verify-parity.sh
```

脚本安装锁定 npm 依赖、验证比较器、重新运行 JS 基线、通过 Gradle 构建依赖能力、运行 Java 并比较；任何失败返回非零。也可单独调用 `node reference.mjs <cases.json> <output.json>`、Java `cn.lihongjie.pdf.infra.compatibility.FoundationRunner <cases.json> <output.json>` 和 `node compare.mjs <reference.json> <java.json>`。生成物在 `output/`，不提交。

HarfBuzz 加载路径和支持版本见 shaping 模块。特性参数两端对应：例如 JS `{liga:false}` 对应 HB `liga=0`。语言明确映射英语 fontkit OpenType标签 `ENG` ↔ HB BCP47 `en`，阿拉伯语 `ARA` ↔ `ar`；脚本 `latn` ↔ `Latn`、`arab` ↔ `Arab`。不依赖进程默认语言。

## 核验字段与实际限制

- shaping 比较 `unitsPerEm`、每个 `glyphId`、`xAdvance/yAdvance/xOffset/yOffset`，均为字体单位，逐项精确比较，不使用宽泛容差。覆盖 Hello Java、office 默认及关闭 liga、AVATAR 默认及关闭 kern、组合音标、缺字 emoji、阿拉伯连写 سلام。
- **不声称 cluster 与 fontkit 对齐**。fontkit3 的 GlyphRun 没有公开 stringIndices/cluster；glyph.codePoints 还可能已规范化，无法可靠逆推出原文索引。比较器仅明确去除 Java 专有的 `cluster` 和顶层运行时版本元数据，其他新增/缺少字段或数值差异均失败。HB 的 UTF16 cluster 在 shaping 模块独立测试。
- bidi 比较每个逻辑 run 的 `start/end/level`（UTF16），覆盖拉丁与希伯来/阿拉伯/emoji混排和 RTL 段落。这与 React PDF textkit bidi engine 取 levels 并组成逻辑 runs 的行为对应；不比较 glyph 视觉重排。
- 本次固定样例没有发现差异，并不代表 fontkit/HarfBuzz 或 bidi-js/ICU 在所有字体、脚本、Unicode版本和默认行为上等价。新差异会令脚本失败，应逐字段记录并评估，不得通过忽略字段掩盖。
- 比较器还有两项失效模式测试，确保更换 glyph、错误 positioning、缺基线、缺样例不能通过。

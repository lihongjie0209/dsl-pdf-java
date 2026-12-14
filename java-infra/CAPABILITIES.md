# 能力清单与验收状态

目标基线是可复制、可搜索的中英文多页 PDF。这里的“子集已验证”不代表完整兼容。
根据继续上层开发的指令，已在验证通过的 LTR 拉丁文/中文路径上实现
[首版文档 API 与分页](../java-renderer/README.md)。未覆盖能力继续按范围限制，
不将局部通过外推为完整 React PDF 兼容。

## 已实现的能力原型

| 模块 | 已验证范围 | 当前状态 | 进入上层前仍需解决 |
|---|---|---|---|
| layout-yoga | 官方 3.2.1 C ABI、Java 测量回调、14 组同版本 WASM 几何对照、资源/线程/异常恢复 | 子集已验证 | React PDF 配置与样式归一化联调；所需高级 API；目标平台分发 |
| font | Roboto 与许可明确的静态中文样本、名义 GID/度量、任意 GID 子集和映射、复合字形 | 子集已验证 | 更广多字体语料、目标字体格式覆盖 |
| shaping | HarfBuzz 8.3.0、连字/kerning/方向/语言/脚本、UTF-16 cluster、生命周期 | 子集已验证 | 多脚本对照、unsafe-to-break 等段落所需信息、原生库可复现分发 |
| unicode | ICU4J 76.1 / Unicode 16、grapheme、换行机会、bidi runs | 子集已验证 | 官方 Unicode 一致性语料、与 bidi-js 差异策略、按行 bidi 重排 |
| pdf-output | 多页 LTR、中英文、连字与多 glyph cluster、子集 GID 重映射、源文本提取、Poppler 坐标对照 | 首版已接入 | RTL 逻辑文本、补充平面完整语料、广泛字体覆盖 |

## 必须独立建设的后续基础模块

| 优先级 | 模块 | 职责与接口边界 | 验收条件 |
|---|---|---|---|
| P0 | font-registry（首版已实现） | family/weight/style 匹配、整字素回退、同一字体字节身份 | 已验收匹配/混合字体/缺字；更多字体格式与回退风格组合待扩展 |
| P0 | paragraph（LTR 首版已实现） | 按脚本/字体分 runs、shaping、按宽断行、行高/baseline | 中文/拉丁文和簇无损已验收；最优断行、两端对齐、RTL/复杂脚本仍待实现 |
| P0 | style（renderer 内首版已实现） | pt 单位/颜色/继承/盒模型、类型化属性 | 固定 React PDF 样例通过；百分比、完整 CSS 不在首版支持范围 |
| P0 | assets | 字体/图片统一解析、缓存、错误与生命周期 | 文件/内存源、加载失败、大小限制、并发隔离；HTTP 可作为独立扩展 |
| P0 | image（首版已实现） | PNG/JPEG 字节输入、自然尺寸/比例、显式宽高 | 已验收 PNG/JPEG 布局与嵌入；完整 fit/crop 与资源缓存仍待扩展 |
| P1 | vector | 路径、变换、描边、裁剪、SVG 子集 | 已支持 SVG 元素逐项对照，未支持特性明确诊断 |
| P1 | pdf-features | metadata、链接/锚点、书签、压缩 | PDF 结构检查及独立阅读器行为验证 |
| P1 | native-runtime | Yoga/HarfBuzz 版本、库定位、平台产物、ABI/许可 | 每个目标 OS/CPU 构建和验收；错误版本拒绝；可重复构建与来源追溯 |
| P1 | diagnostics | 节点/文本来源、阶段耗时、布局快照 | 不改变结果；可定位字体、簇、测量与原生调用失败 |

字体子集已放在 font 内保持最小原型；若未来采用 HarfBuzz Subset，可通过同一
`FontSubset`（字体字节 + old→new GID map）契约替换，不要求上层知道实现库。

## 替代库策略

| 能力缺口 | 候选替代/组合 | 决策前必须验证 |
|---|---|---|
| FontBox 未覆盖的字体格式、变量字体或子集 | FreeType、HarfBuzz 的字体/Subset API、其他 Java OpenType 库 | 同字体 nominal GID/度量、变体坐标、任意 GID 子集和嵌入结果 |
| ICU 与 textkit 的边界/方向行为不同 | ICU 规则定制、局部 Java 移植、其他 Unicode 库 | 固定 Unicode 版本；官方一致性语料；明确允许差异 |
| 字形 PDF 输出及文本映射不满足要求 | 更底层的 PDFBox 字体对象、其他 Java PDF 后端 | 同字形序列的实际 GID、位置、ToUnicode/ActualText、独立提取/渲染；依赖许可单独评估 |
| 段落换行不能达到目标 | textkit 相关算法 Java 移植、现成段落引擎 | 相同断行机会、字体、features、宽度条件下的行宽和断行对照 |
| 原生分发维护成本过高 | 已维护的 Java binding、纯 Java 实现 | 使用同一验收集，并记录算法版本与覆盖差异 |

这些是候选，不是已经验证的替代实现。选择标准是能力、结果一致性、维护与分发成本，
不要求每个模块都采用 FFM，也不要求所有模块都用纯 Java。

## 上层准入

每项能力维护输入输出契约、确定版本、可执行测试、允许差异和剩余门槛。
按目标文档实际依赖的路径决定准入。当前首版在中文/拉丁文段落、Yoga、分页及 PDF
输出路径上形成闭环，包含 `Document/Page/View/Text/Image`。84 项 Java 测试通过；
12 组文档对照中 11 组一致、1 组断行策略差异精确归档。RTL、复杂脚本、最优断行、
动态页码与跨页表头等后续能力仍需各自的验收，不能由现有结果自动解除。

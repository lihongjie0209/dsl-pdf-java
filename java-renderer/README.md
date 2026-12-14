# Java document renderer

Java 22+ 文档生成接口，复用官方 Yoga 的 FFM 封装、HarfBuzz 字形排版、ICU 断行机会、
FontBox 字体子集和 PDFBox 输出。第一版支持明确范围内的 LTR 拉丁文与中文文档。

## 使用

```java
import cn.lihongjie.pdf.PdfRenderer;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.model.*;
import java.nio.file.Path;

var fonts = FontRegistry.builder()
    .register("Body", Path.of("body.ttf"))
    .register("Chinese", Path.of("chinese.ttf"))
    .fallback("Chinese")
    .build();

String content = "中文合同正文 / Contract body";
var page = Page.a4(
    Text.of("采购合同 / Purchase order")
        .withStyle(Style.builder().fontSize(20).lineHeight(26).build()),
    View.of(
        Text.of("项目 1"),
        Text.of("数量 2")
    ).withStyle(Style.builder().direction(Direction.ROW).gap(16).padding(8).build()),
    Text.of(content)
).withStyle(Style.builder().padding(36).fontFamily("Body").fontSize(12).build());

var renderer = new PdfRenderer(fonts);
renderer.render(Document.of(page), Path.of("contract.pdf"));
```

所有尺寸及显式 `lineHeight` 都是 **pt**，不是 CSS px，也不是字号倍数。
`Units.mm/cm/inches` 可转换尺寸；`Page.a4()` 使用 A4 纵向尺寸，自定义方向用
`Page.of(width, height, ...)`。省略行高时按实际字形 run 的字体度量计算。

字体必须显式注册，默认使用第一个注册的 family。字重/斜体只匹配注册的真实字体，
不会生成假粗体或假斜体。回退以完整 grapheme 为单位；缺字、不可用字体、RTL 和
不支持的脚本会明确失败。生产文档请使用覆盖实际文本且允许嵌入的字体。

## 第一版范围

| 能力 | 支持范围 |
|---|---|
| 文档组件 | 不可变 `Document / Page / View / Text / Image`；可用 Java 方法组合 |
| 样式 | 字体/字号/字重/颜色继承；pt 尺寸与 min/max、margin/padding、纯色背景与边框 |
| Flex | View 的 row/column、grow/shrink/basis、gap、基础 align/justify，由官方 Yoga 计算 |
| 段落 | ICU 合法断行机会、贪心选行；超长单词按 grapheme 紧急换行；每行重新 shaping |
| 文字输出 | LTR、连字、字体回退、中文；测量与绘制共用字形 ID、advance、offset |
| 分页 | 文本按行、垂直容器拆分、`breakBefore`、`wrap=false`；widows/orphans 默认 2 |
| 原子节点 | 图片、row、不可拆分或受固定高度约束的容器；移到下一页，整页也放不下则报错 |
| 图片 | PNG/JPEG 字节输入、自然尺寸/比例、显式宽高；不提供完整 objectFit/crop |
| 输出 | `byte[]`、文件、调用方拥有的 `OutputStream`，标题/作者元数据 |
| 诊断 | `renderer.layout(document)` 返回页相对、左上原点的坐标和段落字形结果 |

跨页片段保留原始文本的 UTF-16 来源区间，去掉拆分边缘的 padding/border。
绘制完成后才对子集 GID 重新映射，保留源文本 ToUnicode。多字形簇的附加字形使用
轮廓绘制，避免空 ToUnicode 映射导致阅读器插入 NUL。

页根使用 column/justify START；其他 flex 排列放入 View。分页后的多页继承输入 Page
的尺寸与样式。页根直接子节点的 `flexGrow` 会明确报错，固定尺寸 View 内的 grow 正常
支持。与原版一致，已完整放入一页的可拆分列容器不会递归执行其子节点的分页请求。
固定页眉页脚、动态页码、表格跨页重复表头、链接、SVG、百分比样式、
绝对定位、完整 CSS、嵌套富文本、RTL/复杂脚本、制表符、断词和 textkit 最优断行尚未
纳入此版范围。异常会在 PDF 写入调用方输出前传播。

当前完整布局及 PDF 在内存中生成，`OutputStream` 接口不代表逐页流式生成。
默认页数上限为 10,000；本机运行验证为 Linux x86_64，Java 编译目标为 22。
原生运行要求见 [基础设施说明](../java-infra/README.md)。

## 构建、验收和样例

```sh
export JAVA_HOME=/path/to/jdk22-or-newer
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew :renderer-java:test
bash java-renderer/scripts/verify-parity.sh

# 生成样例；原生库从 classpath 资源自动校验、解压和加载。
./gradlew :renderer-java:generateInvoice
# 仅 Java JAR + 原生 classifier JAR，且运行时 PATH 为空：
./gradlew nativeJar :renderer-java:packagedSmoke
```

样例输出 `java-renderer/build/java-invoice.pdf`。它使用仓库中受许可保护、字符覆盖有限的
中文测试字体；这是可执行测试资产，不是面向任意中文内容的通用生产字体。

与 React PDF 的对照方法、版本及差异见 [compatibility/README.md](compatibility/README.md)。
固定样例通过不代表任意模板与 React PDF 分页或断行完全一致，尤其不等价于 textkit
的段落全局优化算法。

# Official Yoga WASM ↔ Java/native 对照

`reference.mjs` 使用锁定的 **`yoga-layout@3.2.1` 官方 WASM** 真实执行 JSON 样例。Java `cn.lihongjie.pdf.yoga.ParityRunner` 读取同一份输入，经 Java API 调用官方 Yoga C ABI。Java 绑定使用正式 FFM API，要求 JDK 22+；开发环境验收使用 JDK 25。

`baseline/wasm-3.2.1/` 保存实际生成的官方 WASM 输出，不使用手写坐标作为原版基线。`package-lock.json` 锁定 npm 完整性校验。基线版本对应当前 React PDF `packages/layout/package.json` 所依赖的 `yoga-layout: ^3.2.1`；这组验收只证明布局引擎绑定的行为，不能替代 React PDF 的文本排版、分页或 PDF 输出验收。

## 执行

```bash
# 从仓库根目录执行；JAVA_HOME 必须指向 JDK22+
# 一键验收：bash java-yoga/scripts/verify-parity.sh
export JAVA_HOME=/path/to/jdk-25
export PATH="$JAVA_HOME/bin:$PATH"
npm ci --prefix java-yoga/compatibility --ignore-scripts --no-audit --no-fund
node --test java-yoga/compatibility/compare.test.mjs
node java-yoga/compatibility/reference.mjs

# 构建、运行 Java 绑定；原生库由已验证资源加载，无需手工库路径。
./gradlew :yoga-java:test :yoga-java:runFixtures
node java-yoga/compatibility/compare.mjs
```

输出目录默认 `compatibility/output/{reference,java}`。也可向两个 runner 传入自定义输入目录、输出目录，再向比较器传两个输出目录。比较器第三个参数为数值误差容限，默认 `0.0001`；布局单位与 Yoga 输入一致。任意缺文件、缺节点、节点顺序变化、坐标或尺寸不符都会返回非零退出码，空样例集也不会通过。

## 输入与输出

```json
{
  "name": "row",
  "width": 300,
  "height": 200,
  "direction": "LTR",
  "root": {
    "id": "root",
    "style": { "flexDirection": "row", "padding": 10 },
    "children": [{ "id": "child", "style": { "width": "50%", "height": 30 } }]
  }
}
```

- `width/height` 是 `calculateLayout` 的可用空间。style 属性名以 Yoga JS setter 为对应依据，不是完整 CSS 解释器。
- `config.pointScaleFactor`、`config.useWebDefaults` 可选，省略时使用官方默认值。
- 百分比使用字符串如 `"50%"`；尺寸和 margin 支持其官方 setter 对应的 `auto` 子集。
- 测量节点使用 `measure: { width: 150, height: 36 }` 定义固有尺寸。两端回调遵守 EXACTLY/AT_MOST/UNDEFINED 模式，用相同逻辑限制返回值，验证 FFM 上调回调的约束传递和尺寸返回。它不是字体排版实现。
- 输出为 `nodes: [{ id, left, top, width, height }]`，前序遍历、坐标相对父节点，与 Yoga computed layout 语义一致。

## 覆盖范围

| 样例 | 验证内容 |
|---|---|
| 01-default-column | Yoga 默认 column 与子节点布局 |
| 02-row-grow | flexBasis、flexGrow 分配及 gap |
| 03-row-shrink | 加权 flexShrink |
| 04-min-max | min/max 尺寸约束 |
| 05-percentage | 百分比宽高、padding、margin；禁用像素取整 |
| 06-align-justify | space-between、alignItems、alignSelf |
| 07-box-edges | padding、border、margin、嵌套节点 |
| 08-rtl-row | RTL 方向及 start 边 |
| 09-wrap | wrap、gap、alignContent |
| 10-absolute | absolute 定位及右下边 |
| 11-measure | Java 测量回调与官方 WASM 回调结果 |
| 12-web-defaults | useWebDefaults 对默认轴向、收缩的影响 |
| 13-aspect-ratio | 宽高比与单边尺寸 |
| 14-display-none | 隐藏节点及其子树布局 |

生命周期、线程隔离、回调异常传播、重复释放和关闭配置的行为需要 Java 专项测试；这类 Java 绑定行为不由 WASM 布局快照证明。当前固定样例也不等于穷尽 Yoga 的全部组合。

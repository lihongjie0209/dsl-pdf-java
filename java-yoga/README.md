# Yoga Java FFM

Java 22+ bindings to the **official Yoga C API**. The layout algorithm runs in
upstream Yoga C++; Java owns the API, native lifetimes, and measurement callbacks.
No JavaScript runtime, handwritten Flexbox algorithm, JNI bridge, or preview Java
features are required.

## Baseline

- Official Yoga **v3.2.1**, commit `042f5013152eb81c1552dec945b88f7b95ca350f`.
- This matches the declared `yoga-layout: ^3.2.1` baseline in
  [React PDF layout package](https://github.com/diegomura/react-pdf/blob/master/packages/layout/package.json). The caret
  range does not guarantee every React PDF installation resolves to this version.
- The source archive URL and SHA-256 are pinned in
  [`native/upstream.properties`](native/upstream.properties).
- This module is a project-maintained Java binding, not an official Meta Java
  artifact. It builds unmodified official layout sources.

## Build and packaged native runtime

Use JDK 22+ and the repository Gradle Wrapper:

```sh
./gradlew :yoga-java:test nativeJar
```

Development builds compile the pinned official Yoga and HarfBuzz sources using
Python 3, CMake and a C++20 compiler. Consumers use the Java JAR plus a matching
`dsl-pdf-java-<version>-natives-<platform>.jar`; no compiler is invoked at runtime.
The portable Java JAR is thin. The native classifier JAR supplies
`META-INF/native/<platform>/manifest.properties`, libraries and licenses.

Five classifiers: `linux-x64`, `linux-arm64`, `windows-x64`, `macos-x64`,
`macos-arm64`. Only Linux x64 has been verified locally; CI performs the other
host builds. See [native runtime](../java-infra/native-runtime/README.md) and
[build/runtime guide](../JAVA.md) for extraction, overrides and libc baselines.

## Use

```java
try (var config = new YogaConfig().setPointScaleFactor(0);
     var root = new YogaNode(config)) {
    root.setWidth(300).setHeight(100)
        .setFlexDirection(YogaFlexDirection.ROW);

    var left = new YogaNode(config).setWidth(100);
    var right = new YogaNode(config).setFlexGrow(1);
    root.addChild(left).addChild(right);
    root.calculateLayout(300, 100, YogaDirection.LTR);

    System.out.println(right.getLayoutLeft());  // 100
    System.out.println(right.getLayoutWidth()); // 200
}
```

Import the types from `cn.lihongjie.pdf.yoga`. Coordinates are relative to the parent.
Closing a detached root closes its attached descendants. Detached nodes remain
the caller's responsibility. Close nodes before their config. Nodes and configs
are confined to their creating thread; separate trees can run on separate threads.
Do not mutate a tree or recursively calculate it from a measurement callback.

Measured leaf nodes can call a Java text/image measurer:

```java
node.setMeasureFunction((width, widthMode, height, heightMode) ->
    new YogaSize(measuredWidth, measuredHeight));
```

Respect `YogaMeasureMode` constraints in the measurer. Yoga only consumes the
measurement; it does not parse fonts, break paragraphs, paginate, or draw PDFs.

## Verification

Java tests cover native calls, ownership checks, measurement callbacks, and error
handling. The compatibility harness runs the same fixture inputs through this
binding and the official `yoga-layout@3.2.1` JS/WASM package, then compares computed
geometry. See [`compatibility/README.md`](compatibility/README.md) for the exact
commands and coverage.

This verifies the selected fixtures, not every Yoga feature or every React PDF
layout. React PDF also applies its own style normalization, text measurement,
pagination, and configuration. Those layers are outside this module's scope.

## License

The binding follows this repository's MIT license. The pinned upstream Yoga
license is preserved in [`native/LICENSE.yoga`](native/LICENSE.yoga).

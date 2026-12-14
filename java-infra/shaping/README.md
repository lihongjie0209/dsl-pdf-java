# Experimental shaping capability

This standalone Java 22+ module calls the **official HarfBuzz C ABI using FFM**.
It shapes one font/script/direction run into glyph IDs, UTF-16 clusters, advances
and offsets. It has no JavaScript runtime and no dependency on the other Java
capability modules.

This is a capability probe, not a paragraph or PDF engine. Bidi itemization,
mixed-script splitting, font fallback, line breaking, pagination and PDF output
belong to other layers. Glyph 0 remains visible in the result for unsupported
characters; no hidden fallback occurs.

## Native runtime and version

The tested platform is **Linux x86_64**, with official HarfBuzz **8.3.0**.
The shared native-runtime module loads the matching platform artifact from the
native classifier JAR, verifies its version and SHA-256, and extracts it into a
private cache. It does not implicitly load a system library.

For explicit development overrides, provide an absolute library path:

```sh
java --enable-native-access=ALL-UNNAMED \
  -Dcn.lihongjie.pdf.harfbuzz.library=/absolute/path/libharfbuzz.so ...
```

The runtime version is checked before shaping. `HarfBuzzShaper.runtimeVersion()`
and each `ShapeResult` report the actual native version. Official source versions,
archive hashes, licenses and platform audits are recorded by the root native
build. See [deployment and platform boundaries](../../JAVA.md).
Other operating systems and CPU architectures await their CI execution.

## Build and use

```sh
JAVA_HOME=/path/to/jdk-22-or-newer ./gradlew :shaping:test
```

```java
try (HarfBuzzShaper shaper = new HarfBuzzShaper(Files.readAllBytes(fontPath))) {
    ShapeOptions options = new ShapeOptions(
        Direction.LTR, "Latn", "en", List.of("liga=1", "kern=1"));
    ShapeResult result = shaper.shape("office", options);
    for (Glyph glyph : result.glyphs()) {
        // Original-font glyph ID, Java UTF-16 cluster index, signed font units.
    }
}
```

The constructor copies font bytes into HarfBuzz-owned memory. A second constructor
argument selects a face in a font collection. Instances are thread-confined and
must be closed; closing twice is supported. Input must be well-formed UTF-16.
Each shape call owns and destroys its native buffer, including on failure.
The font/face/blob reference lifecycle is explicit; glyph records outlive the
shaper and contain no native memory references.

Positions are raw signed font units, with the native font coordinate convention;
convert using `requestedFontSize / result.unitsPerEm()`. Clusters are **UTF-16
code-unit indices**, not Unicode scalar indices or UTF-8 byte offsets. Ligatures
and combining characters may share a cluster, RTL results may have descending
clusters, and glyph order is the native visual order. This API does not expand
clusters into character ranges or implement PDF ToUnicode mappings.

`ShapeOptions.DEFAULT` asks HarfBuzz to infer properties with
`hb_buffer_guess_segment_properties`; this is not full bidi resolution and the
inferred language can depend on the process locale. Specify direction, script
and language when making reproducible comparisons. Features use official
`hb_feature_from_string` syntax, including optional ranges. Invalid features
produce an exception rather than being ignored.

## Validation and reference boundaries

Required tests use the repository's existing
`fixtures/fonts/Roboto-Regular.ttf` without copying the font into this
module. Tests cover ASCII font-unit output, ligature and kerning feature control,
UTF-16 surrogate clusters, RTL/vertical positions, input validation, native
lifecycle, thread confinement, and version mismatch rejection.

The required Arabic contextual-shaping test uses the checked-in
`fixtures/fonts/NotoSansArabic-Regular.ttf`, found beside the Roboto fixture.
Its SHA-256 is pinned in the test as
`90f50de40af560ad55f2fcf460af8205f842b534b057bd8b8bcf7d3e10d3223a`.
The test explicitly selects script `Arab`, language `ar`, and direction RTL;
it verifies nonzero glyphs, UTF-16 clusters, and contextual substitution.
It neither depends on system fonts nor skips when a fixture is missing.
`hb-shape` CLI is absent on the tested host, so this is not presented as an
independent CLI comparison. Fontkit comparisons live in the separate
compatibility work, and engine differences must be reported rather than hidden.

Official ABI references: installed HarfBuzz 8.3.0 headers `hb-blob.h`, `hb-face.h`,
`hb-font.h`, `hb-buffer.h`, `hb-common.h`, `hb-shape.h`, and `hb-ot-font.h`.
The FFM layouts match native 20-byte `hb_glyph_info_t` / `hb_glyph_position_t` and
16-byte `hb_feature_t` on the tested platform.

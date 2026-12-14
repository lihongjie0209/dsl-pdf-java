# Immutable font registry

Java 22 module `cn.lihongjie:font-registry`. This layer registers static
TrueType font bytes under explicit family/weight/italic keys, resolves a face,
and selects a fallback for each complete Unicode grapheme.

```java
var fonts = FontRegistry.builder()
    .register("Roboto", Path.of("Roboto-Regular.ttf"))
    .register("Roboto", 700, false, Path.of("Roboto-Bold.ttf"))
    .register("CJK", Path.of("StaticChinese.ttf"))
    .fallback("CJK")
    .build();
```

`defaultFamily()` is the first registered family. Family keys are case-sensitive.
Weight resolution follows CSS's preference ordering around 400/500; italic style
must be registered exactly and is never synthesized. Fallback families are tried
in registration order after the selected primary face. A fallback must provide
the requested style too. All code points in a grapheme must be covered by one
face; otherwise `MissingGlyphException` identifies the missing source scalars.
Unknown families and duplicate registrations are explicit errors.

`FontProgram` is immutable. It owns original bytes, an immutable nominal cmap,
SHA-256 identity and original font-unit metrics. `data()` returns a copy.
`descent()` is the signed hhea descender, normally negative. `subsetGlyphs()`
opens an independent FontBox face and returns the established old-to-new GID map;
no native handles or open font readers are retained by a registry. A built
registry can be shared across rendering threads, and later builder mutations do
not affect it.

Four required tests cover weight/style selection, a checked-in CJK fallback,
whole-grapheme coverage, missing glyph rejection, byte ownership, builder
isolation and shaped-GID subsetting. The TTF format restrictions of the font
capability remain in force. There is no system font lookup, font discovery,
synthetic bold/italic, WOFF/CFF/TTC adapter, or mutable process-wide cache here.

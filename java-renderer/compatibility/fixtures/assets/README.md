# Authored compatibility image fixtures

These two synthetic images are authored for this test suite, with no external image source.
Both are 24 by 12 pixels. `alpha-checker.png` has transparent/semitransparent
pixels over two solid colors; `two-color.jpg` exercises native JPEG aspect ratio
and embedding.

Regenerate from a JDK (the committed assets are the stable test inputs):

```sh
java GenerateCompatibilityImages.java .
```

JPEG byte output can depend on the JDK ImageIO encoder version; geometry and
decoded-color acceptance, rather than a cross-JDK JPEG byte hash, is the contract.

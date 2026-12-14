# CJK test fixture

`ReactPdfTestCJK-Regular.ttf` is a **modified, deliberately incomplete test subset**
of face 0 of WenQuanYi Micro Hei 0.2.0-beta. It is not a general Chinese font.
`cjk-corpus.txt` defines the retained characters; missing characters must remain
an explicit error in rendering tests.

Original source archive:
https://downloads.sourceforge.net/project/wqy/wqy-microhei/0.2.0-beta/wqy-microhei-0.2.0-beta.tar.gz

The source TTC used for generation has SHA-256
`2420e8078af796b19a3f6ef13de527a1a91c1e7171eea115926c614ced1009b3`.
The generated static test TTF has SHA-256
`9c75db15b66f547ca6ed4cf8177629c34593989bee1cdf7a684e990e35e6233d`.
This is the Debian/Ubuntu `fonts-wqy-microhei` installed font, without Debian
configuration files. The upstream font is dual licensed Apache-2.0 **or** GPL-3+
with a font exception; this fixture is distributed under the Apache-2.0 option.
The complete Apache-2.0 text is in `LICENSE-APACHE-2.0`.

Original copyright and attribution:

- 2008-2009, The WenQuanYi Project Board of Trustees.
- 2008-2009, Qianqian Fang [FangQ] (fangq at nmr.mgh.harvard.edu).
- 2008-2009, mozbug (mozbugbox at yahoo.com.au).
- Based on the Google Droid family shipped in Android SDK 1.0, including Droid
  Sans Fallback, Droid Sans and Droid Sans Mono: 2006-2008 Google Corporation;
  2006-2008 Steve Matteson, Ascender Corp.
- Some CJK punctuation originated in Ume-Font: 2003-2004 Electronic Font Open
  Laboratory (/efont/); 1990-2003 Wada Laboratory, University of Tokyo.

Changes in this repository: extracted a standalone static TrueType face, retained
only the test corpus, renamed the family and PostScript names, and normalized
timestamps for reproducibility. Original copyright/license name-table records
are preserved. No variation or CFF outlines are introduced.

Regenerate using an isolated Python environment with `fonttools==4.55.3`:

```sh
python generate-fixture.py /path/to/the/pinned/wqy-microhei.ttc
```

The build consumes the checked-in fixture and does not require Python,
FontTools, a system CJK font, or downloading the original archive.

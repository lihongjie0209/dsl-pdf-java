package cn.lihongjie.pdf.infra.shaping;

/** HarfBuzz's native direction values are mapped explicitly rather than by ordinal. */
public enum Direction {
    AUTO(0), LTR(4), RTL(5), TTB(6), BTT(7);
    private final int nativeValue;
    Direction(int nativeValue) { this.nativeValue = nativeValue; }
    int nativeValue() { return nativeValue; }
}

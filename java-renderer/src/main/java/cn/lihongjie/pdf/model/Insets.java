package cn.lihongjie.pdf.model;

/** Physical edges in points, in CSS top/right/bottom/left order. */
public record Insets(float top, float right, float bottom, float left) {
    public static final Insets ZERO = all(0);
    public Insets {
        if (!Float.isFinite(top) || !Float.isFinite(right) || !Float.isFinite(bottom) || !Float.isFinite(left))
            throw new IllegalArgumentException("Insets must be finite");
    }
    public static Insets all(float value) { return new Insets(value,value,value,value); }
    public static Insets symmetric(float vertical,float horizontal) { return new Insets(vertical,horizontal,vertical,horizontal); }
    public float horizontal() { return left+right; }
    public float vertical() { return top+bottom; }
}

package cn.lihongjie.pdf.yoga;
public record YogaSize(float width,float height) {
 public YogaSize { if(!Float.isFinite(width)||!Float.isFinite(height)||width<0||height<0) throw new IllegalArgumentException("Measured dimensions must be finite and nonnegative"); }
}

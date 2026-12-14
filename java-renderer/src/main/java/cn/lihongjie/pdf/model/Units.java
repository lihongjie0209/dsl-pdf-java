package cn.lihongjie.pdf.model;
public final class Units {
    private Units() { }
    public static float mm(float value) { return value*72/25.4f; }
    public static float cm(float value) { return value*72/2.54f; }
    public static float inches(float value) { return value*72; }
}

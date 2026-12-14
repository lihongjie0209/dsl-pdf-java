package cn.lihongjie.pdf.model;
import java.util.Objects;
public record Image(String id,Style style,byte[] data,boolean wrap,boolean breakBefore) implements Node {
    public Image { Objects.requireNonNull(style);data=Objects.requireNonNull(data).clone();if(data.length==0)throw new IllegalArgumentException("Empty image");if(wrap)throw new IllegalArgumentException("Images cannot split across pages"); }
    @Override public byte[] data() { return data.clone(); }
    public static Image of(byte[] bytes) { return new Image(null,Style.DEFAULT,bytes,false,false); }
    public Image withStyle(Style v) { return new Image(id,v,data,false,breakBefore); }
    public Image withId(String v) { return new Image(v,style,data,false,breakBefore); }
    public Image withBreakBefore(boolean v) { return new Image(id,style,data,false,v); }
}

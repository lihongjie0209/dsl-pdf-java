package cn.lihongjie.pdf.model;
import java.util.Objects;
public record Text(String id,Style style,String value,boolean wrap,boolean breakBefore,int widows,int orphans) implements Node {
    public Text { Objects.requireNonNull(style);Objects.requireNonNull(value);if(widows<0||orphans<0)throw new IllegalArgumentException("Widows and orphans must be nonnegative"); }
    public Text(String id,Style style,String value,boolean wrap,boolean breakBefore) { this(id,style,value,wrap,breakBefore,2,2); }
    public static Text of(String value) { return new Text(null,Style.DEFAULT,value,true,false); }
    public Text withStyle(Style v) { return new Text(id,v,value,wrap,breakBefore,widows,orphans); }
    public Text withId(String v) { return new Text(v,style,value,wrap,breakBefore,widows,orphans); }
    public Text withWrap(boolean v) { return new Text(id,style,value,v,breakBefore,widows,orphans); }
    public Text withBreakBefore(boolean v) { return new Text(id,style,value,wrap,v,widows,orphans); }
    public Text withWidows(int v) { return new Text(id,style,value,wrap,breakBefore,v,orphans); }
    public Text withOrphans(int v) { return new Text(id,style,value,wrap,breakBefore,widows,v); }
}

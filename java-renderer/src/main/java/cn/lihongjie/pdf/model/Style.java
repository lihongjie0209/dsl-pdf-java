package cn.lihongjie.pdf.model;

import java.awt.Color;
import java.util.Objects;

/** Supported typed style subset. Dimensions and explicit lineHeight are points. */
public final class Style {
    public static final Style DEFAULT = builder().build();
    private final Float width;
    private final Float height;
    private final Float minWidth;
    private final Float maxWidth;
    private final Float minHeight;
    private final Float maxHeight;
    private final Float flexBasis;
    private final Insets margin;
    private final Insets padding;
    private final float borderWidth;
    private final Color borderColor;
    private final Color backgroundColor;
    private final Color color;
    private final Direction direction;
    private final Align align;
    private final Justify justify;
    private final float flexGrow;
    private final float flexShrink;
    private final float gap;
    private final String fontFamily;
    private final Float fontSize;
    private final Float lineHeight;
    private final Integer fontWeight;
    private final Boolean italic;
    private final TextAlign textAlign;
    private Style(Builder b) {
        width=b.width;
        height=b.height;
        minWidth=b.minWidth;
        maxWidth=b.maxWidth;
        minHeight=b.minHeight;
        maxHeight=b.maxHeight;
        flexBasis=b.flexBasis;
        margin=b.margin;
        padding=b.padding;
        borderWidth=b.borderWidth;
        borderColor=b.borderColor;
        backgroundColor=b.backgroundColor;
        color=b.color;
        direction=b.direction;
        align=b.align;
        justify=b.justify;
        flexGrow=b.flexGrow;
        flexShrink=b.flexShrink;
        gap=b.gap;
        fontFamily=b.fontFamily;
        fontSize=b.fontSize;
        lineHeight=b.lineHeight;
        fontWeight=b.fontWeight;
        italic=b.italic;
        textAlign=b.textAlign;
        validate();
    }
    public static Builder builder() { return new Builder(); }
    public Builder toBuilder() {
        Builder b=new Builder();
        b.width=width;
        b.height=height;
        b.minWidth=minWidth;
        b.maxWidth=maxWidth;
        b.minHeight=minHeight;
        b.maxHeight=maxHeight;
        b.flexBasis=flexBasis;
        b.margin=margin;
        b.padding=padding;
        b.borderWidth=borderWidth;
        b.borderColor=borderColor;
        b.backgroundColor=backgroundColor;
        b.color=color;
        b.direction=direction;
        b.align=align;
        b.justify=justify;
        b.flexGrow=flexGrow;
        b.flexShrink=flexShrink;
        b.gap=gap;
        b.fontFamily=fontFamily;
        b.fontSize=fontSize;
        b.lineHeight=lineHeight;
        b.fontWeight=fontWeight;
        b.italic=italic;
        b.textAlign=textAlign;
        return b;
    }
    public Float width() { return width; }
    public Float height() { return height; }
    public Float minWidth() { return minWidth; }
    public Float maxWidth() { return maxWidth; }
    public Float minHeight() { return minHeight; }
    public Float maxHeight() { return maxHeight; }
    public Float flexBasis() { return flexBasis; }
    public Insets margin() { return margin; }
    public Insets padding() { return padding; }
    public float borderWidth() { return borderWidth; }
    public Color borderColor() { return borderColor; }
    public Color backgroundColor() { return backgroundColor; }
    public Color color() { return color; }
    public Direction direction() { return direction; }
    public Align align() { return align; }
    public Justify justify() { return justify; }
    public float flexGrow() { return flexGrow; }
    public float flexShrink() { return flexShrink; }
    public float gap() { return gap; }
    public String fontFamily() { return fontFamily; }
    public Float fontSize() { return fontSize; }
    public Float lineHeight() { return lineHeight; }
    public Integer fontWeight() { return fontWeight; }
    public Boolean italic() { return italic; }
    public TextAlign textAlign() { return textAlign; }
    /** Inherit only text attributes. An unspecified lineHeight stays unspecified, so a child font-size change recomputes its default. */
    public Style resolveText(Style parent,String defaultFamily) {
        Style p=parent==null ? DEFAULT : parent;
        return toBuilder()
            .fontFamily(fontFamily!=null?fontFamily:p.fontFamily!=null?p.fontFamily:defaultFamily)
            .fontSize(fontSize!=null?fontSize:p.fontSize!=null?p.fontSize:18f)
            .lineHeight(lineHeight!=null?lineHeight:p.lineHeight)
            .fontWeight(fontWeight!=null?fontWeight:p.fontWeight!=null?p.fontWeight:400)
            .italic(italic!=null?italic:p.italic!=null?p.italic:false)
            .color(color!=null?color:p.color!=null?p.color:Color.BLACK)
            .textAlign(textAlign!=null?textAlign:p.textAlign!=null?p.textAlign:TextAlign.LEFT).build();
    }
    /** NaN requests font-metric-derived line height from the paragraph engine. */
    public float resolvedLineHeight() { return lineHeight!=null?lineHeight:Float.NaN; }
    private static void nonnegative(float value,String name) {
        if(!Float.isFinite(value)||value<0)throw new IllegalArgumentException(name+" must be finite and nonnegative");
    }
    private void validate() {
        if(width!=null)nonnegative(width,"width");
        if(height!=null)nonnegative(height,"height");
        if(minWidth!=null)nonnegative(minWidth,"minWidth");
        if(maxWidth!=null)nonnegative(maxWidth,"maxWidth");
        if(minHeight!=null)nonnegative(minHeight,"minHeight");
        if(maxHeight!=null)nonnegative(maxHeight,"maxHeight");
        if(flexBasis!=null)nonnegative(flexBasis,"flexBasis");
        nonnegative(borderWidth,"borderWidth");
        nonnegative(flexGrow,"flexGrow");
        nonnegative(flexShrink,"flexShrink");
        nonnegative(gap,"gap");
        if(fontSize!=null)nonnegative(fontSize,"fontSize");
        if(lineHeight!=null)nonnegative(lineHeight,"lineHeight");
        if(fontSize!=null&&fontSize==0||lineHeight!=null&&lineHeight==0)throw new IllegalArgumentException("Text size and line height must be positive");
        if(fontWeight!=null&&(fontWeight<1||fontWeight>1000))throw new IllegalArgumentException("Font weight must be 1..1000");
        Objects.requireNonNull(margin);Objects.requireNonNull(padding);Objects.requireNonNull(direction);Objects.requireNonNull(align);Objects.requireNonNull(justify);Objects.requireNonNull(borderColor);
        if(margin.top()<0||margin.right()<0||margin.bottom()<0||margin.left()<0)throw new IllegalArgumentException("Negative margins are not supported");
        if(padding.top()<0||padding.right()<0||padding.bottom()<0||padding.left()<0)throw new IllegalArgumentException("Padding cannot be negative");
        if(minWidth!=null&&maxWidth!=null&&minWidth>maxWidth||minHeight!=null&&maxHeight!=null&&minHeight>maxHeight)throw new IllegalArgumentException("Minimum size exceeds maximum");
        if(fontFamily!=null&&fontFamily.isBlank())throw new IllegalArgumentException("Font family cannot be blank");
        for(Color c:new Color[]{color,backgroundColor,borderColor})if(c!=null&&c.getAlpha()!=255)throw new IllegalArgumentException("Alpha colors are not yet supported");
    }
    public static final class Builder {
        private Float width=null;
        private Float height=null;
        private Float minWidth=null;
        private Float maxWidth=null;
        private Float minHeight=null;
        private Float maxHeight=null;
        private Float flexBasis=null;
        private Insets margin=Insets.ZERO;
        private Insets padding=Insets.ZERO;
        private float borderWidth=0;
        private Color borderColor=Color.BLACK;
        private Color backgroundColor=null;
        private Color color=null;
        private Direction direction=Direction.COLUMN;
        private Align align=Align.STRETCH;
        private Justify justify=Justify.START;
        private float flexGrow=0;
        private float flexShrink=1;
        private float gap=0;
        private String fontFamily=null;
        private Float fontSize=null;
        private Float lineHeight=null;
        private Integer fontWeight=null;
        private Boolean italic=null;
        private TextAlign textAlign=null;
        public Builder width(Float v) { width=v;return this; }
        public Builder width(float v) { width=v;return this; }
        public Builder height(Float v) { height=v;return this; }
        public Builder height(float v) { height=v;return this; }
        public Builder minWidth(Float v) { minWidth=v;return this; }
        public Builder minWidth(float v) { minWidth=v;return this; }
        public Builder maxWidth(Float v) { maxWidth=v;return this; }
        public Builder maxWidth(float v) { maxWidth=v;return this; }
        public Builder minHeight(Float v) { minHeight=v;return this; }
        public Builder minHeight(float v) { minHeight=v;return this; }
        public Builder maxHeight(Float v) { maxHeight=v;return this; }
        public Builder maxHeight(float v) { maxHeight=v;return this; }
        public Builder flexBasis(Float v) { flexBasis=v;return this; }
        public Builder flexBasis(float v) { flexBasis=v;return this; }
        public Builder margin(Insets v) { margin=v;return this; }
        public Builder padding(Insets v) { padding=v;return this; }
        public Builder borderWidth(float v) { borderWidth=v;return this; }
        public Builder borderColor(Color v) { borderColor=v;return this; }
        public Builder backgroundColor(Color v) { backgroundColor=v;return this; }
        public Builder color(Color v) { color=v;return this; }
        public Builder direction(Direction v) { direction=v;return this; }
        public Builder align(Align v) { align=v;return this; }
        public Builder justify(Justify v) { justify=v;return this; }
        public Builder flexGrow(float v) { flexGrow=v;return this; }
        public Builder flexShrink(float v) { flexShrink=v;return this; }
        public Builder gap(float v) { gap=v;return this; }
        public Builder fontFamily(String v) { fontFamily=v;return this; }
        public Builder fontSize(Float v) { fontSize=v;return this; }
        public Builder fontSize(float v) { fontSize=v;return this; }
        public Builder lineHeight(Float v) { lineHeight=v;return this; }
        public Builder lineHeight(float v) { lineHeight=v;return this; }
        public Builder fontWeight(Integer v) { fontWeight=v;return this; }
        public Builder fontWeight(int v) { fontWeight=v;return this; }
        public Builder italic(Boolean v) { italic=v;return this; }
        public Builder italic(boolean v) { italic=v;return this; }
        public Builder textAlign(TextAlign v) { textAlign=v;return this; }
        public Builder margin(float v) { return margin(Insets.all(v)); }
        public Builder padding(float v) { return padding(Insets.all(v)); }
        public Style build() { return new Style(this); }
    }
}

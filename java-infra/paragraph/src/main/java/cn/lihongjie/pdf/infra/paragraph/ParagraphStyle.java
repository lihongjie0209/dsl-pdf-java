package cn.lihongjie.pdf.infra.paragraph;

import java.util.Objects;

/** Resolved text style; lineHeight is absolute points, or NaN for font-metric auto height. */
public record ParagraphStyle(String fontFamily,float fontSize,float lineHeight,int fontWeight,boolean italic,String language,TextAlign textAlign){
    public ParagraphStyle{
        if(fontFamily==null||fontFamily.isBlank())throw new IllegalArgumentException("Font family required");
        if(!Float.isFinite(fontSize)||fontSize<=0||(!Float.isNaN(lineHeight)&&(!Float.isFinite(lineHeight)||lineHeight<=0)))throw new IllegalArgumentException("Font size must be finite and positive; line height must be positive or NaN(auto)");
        if(fontWeight<1||fontWeight>1000)throw new IllegalArgumentException("Font weight must be 1..1000");
        Objects.requireNonNull(textAlign);
        if(language==null||!language.matches("[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*"))throw new IllegalArgumentException("Valid language tag required");
    }
    public static ParagraphStyle of(String family,float size){return new ParagraphStyle(family,size,Float.NaN,400,false,"en",TextAlign.LEFT);}
}

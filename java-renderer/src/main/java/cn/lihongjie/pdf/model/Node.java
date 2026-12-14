package cn.lihongjie.pdf.model;
public sealed interface Node permits View, Text, Image {
    String id();
    Style style();
    boolean wrap();
    boolean breakBefore();
}

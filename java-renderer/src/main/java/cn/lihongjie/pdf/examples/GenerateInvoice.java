package cn.lihongjie.pdf.examples;

import java.awt.Color;
import java.nio.file.*;
import java.util.ArrayList;
import cn.lihongjie.pdf.PdfRenderer;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.model.*;

/** Run from a repository checkout; accepts optional output-PDF path and repository-root path. */
public final class GenerateInvoice {
    private GenerateInvoice() { }
    public static void main(String[] args) throws Exception {
        Path root=args.length>1?Path.of(args[1]).toAbsolutePath():repositoryRoot();
        Path output=args.length>0?Path.of(args[0]):root.resolve("java-renderer/build/java-invoice.pdf");
        var fonts=FontRegistry.builder()
            .register("Roboto",root.resolve("fixtures/fonts/Roboto-Regular.ttf"))
            .register("Roboto",700,false,root.resolve("fixtures/fonts/Roboto-Bold.ttf"))
            .register("CJK",root.resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf"))
            .fallback("CJK").build();
        var nodes=new ArrayList<Node>();
        nodes.add(Text.of("采购合同 / PURCHASE ORDER").withStyle(Style.builder().fontSize(22).fontWeight(700).lineHeight(28).margin(Insets.symmetric(0,0)).build()));
        nodes.add(Text.of("订单编号 Java-2026-001\n客户名称 中文测试\n日期 2026-12-14")
            .withStyle(Style.builder().fontSize(12).lineHeight(18).margin(new Insets(12,0,14,0)).build()));
        nodes.add(row("项目 / Item","数量 / Qty","单价 / Price","金额 / Amount",true));
        for(int i=1;i<=70;i++) nodes.add(row("项目 "+i,Integer.toString(i%3+1),"100.00",String.format(java.util.Locale.ROOT,"%.2f",(i%3+1)*100.0),i%2==0));
        nodes.add(Text.of("合计人民币 14,000.00\n这是一个使用Java生成的多页文档。中文排版测试，自动分页，字体回退。")
            .withStyle(Style.builder().fontSize(12).lineHeight(18).margin(new Insets(14,0,0,0)).build()));
        var page=Page.a4(nodes.toArray(Node[]::new)).withStyle(Style.builder().padding(36).fontFamily("Roboto").fontSize(11).lineHeight(16).build());
        var document=new Document(java.util.List.of(page),"采购合同 / Purchase order","Java React PDF");
        Files.createDirectories(output.toAbsolutePath().getParent());
        var renderer=new PdfRenderer(fonts);renderer.render(document,output);
        System.out.println("Generated "+output.toAbsolutePath()+" ("+renderer.layout(document).pages().size()+" pages)");
    }
    private static View row(String a,String b,String c,String d,boolean shaded) {
        return View.of(cell(a,190),cell(b,85),cell(c,100),cell(d,100))
            .withStyle(Style.builder().direction(Direction.ROW).padding(5).borderWidth(.4f).borderColor(new Color(190,200,210))
                .backgroundColor(shaded?new Color(238,243,248):Color.WHITE).build()).withWrap(false);
    }
    private static Text cell(String text,float width) {return Text.of(text).withStyle(Style.builder().width(width).build());}
    private static Path repositoryRoot() {
        for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent()) if(Files.isRegularFile(p.resolve("settings.gradle.kts")))return p;
        throw new IllegalArgumentException("Run inside this checkout or supply repository root as the second argument");
    }
}

package cn.lihongjie.pdf.layout;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.imageio.ImageIO;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.infra.paragraph.ParagraphEngine;
import cn.lihongjie.pdf.infra.paragraph.ParagraphLine;
import cn.lihongjie.pdf.infra.paragraph.ParagraphStyle;
import cn.lihongjie.pdf.model.*;
import cn.lihongjie.pdf.yoga.*;

/**
 * Yoga resolves normal-flow geometry; this class fragments the resulting column
 * flow across physical pages. Text is measured and drawn from the same shaped
 * paragraph lines. See packages/layout/src/steps/resolveDimensions.ts,
 * resolvePagination.ts and text/splitText.ts for the upstream separation.
 */
public final class LayoutEngine {
    private static final float EPS = 0.001f;
    private final FontRegistry fonts;
    private final ParagraphEngine paragraphs;
    private final int maximumPages;

    public LayoutEngine(FontRegistry fonts) { this(fonts,10_000); }
    public LayoutEngine(FontRegistry fonts,int maximumPages) {
        this.fonts=Objects.requireNonNull(fonts); paragraphs=new ParagraphEngine(fonts);
        if(maximumPages<=0)throw new IllegalArgumentException("Maximum pages must be positive");
        this.maximumPages=maximumPages;
    }

    public LayoutDocument layout(Document document) throws IOException {
        Objects.requireNonNull(document);
        List<LayoutPage> result=new ArrayList<>();
        for(Page page:document.pages()) {
            validatePage(page);
            try(YogaConfig config=new YogaConfig().setPointScaleFactor(0);YogaNode root=new YogaNode(config)) {
                Style pageStyle=page.style().resolveText(null,fonts.defaultFamily());
                apply(root,pageStyle);
                root.setWidth(page.width()).clearHeight().setFlexShrink(0);
                List<Entry> entries=new ArrayList<>();
                for(Node child:page.children())entries.add(build(child,pageStyle,config,root,page.width(),0));
                root.calculateLayout(page.width(),Float.NaN,YogaDirection.LTR);
                List<Flow> children=new ArrayList<>();
                for(Entry entry:entries)children.add(flow(snapshot(entry,0,0)));
                paginate(page,pageStyle,children,result);
            } catch(UncheckedIOException failure) { throw failure.getCause(); }
        }
        return new LayoutDocument(result);
    }

    private static void validatePage(Page page) {
        Style s=page.style();
        if(s.direction()!=Direction.COLUMN||s.justify()!=Justify.START)
            throw new LayoutException("Page flow must be column with justify START; put other flex layouts inside a View");
        if(s.width()!=null||s.height()!=null||s.minHeight()!=null||s.maxHeight()!=null||s.minWidth()!=null||s.maxWidth()!=null)
            throw new LayoutException("Page dimensions come from Page.width/height, not style dimensions");
        if(s.margin().horizontal()!=0||s.margin().vertical()!=0)
            throw new LayoutException("Page margins are unsupported; use page padding");
        if(page.width()<=s.padding().horizontal()+2*s.borderWidth()||page.height()<=s.padding().vertical()+2*s.borderWidth())
            throw new LayoutException("Page padding and border leave no content area");
        for(Node child:page.children())if(child.style().flexGrow()>0)
            throw fail(child,"Page-level flexGrow is not yet supported; use a fixed-height View for bounded flex allocation");
    }

    private record Entry(Node source,Style style,YogaNode yoga,List<Entry> children) { }

    private Entry build(Node source,Style inherited,YogaConfig config,YogaNode parent,float pageWidth,int depth) throws IOException {
        if(depth>256)throw new LayoutException("Document nesting exceeds 256 nodes");
        Style style=source.style().resolveText(inherited,fonts.defaultFamily());
        YogaNode yoga=new YogaNode(config);
        // Attach immediately so root.close owns cleanup even if a later resource fails.
        try { parent.addChild(yoga); } catch(RuntimeException|Error failure) { yoga.close();throw failure; }
        apply(yoga,style);
        List<Entry> children=new ArrayList<>();
        if(source instanceof View view) {
            for(Node child:view.children())children.add(build(child,style,config,yoga,pageWidth,depth+1));
            if((view.style().direction()==Direction.ROW||!view.wrap())&&view.children().stream().anyMatch(LayoutEngine::hasBreak))
                throw fail(source,"A break inside an atomic row/unbreakable View is unsupported; put breakBefore on the containing View");
        } else if(source instanceof Text text) {
            yoga.setMeasureFunction((width,widthMode,height,heightMode)->{
                float constraint=widthMode==YogaMeasureMode.UNDEFINED?pageWidth:Math.max(width,EPS);
                try {
                    var measured=paragraphs.layout(text.value(),paragraphStyle(style),constraint);
                    return new YogaSize(widthMode==YogaMeasureMode.EXACTLY?width:Math.min(measured.width(),constraint),measured.height());
                } catch(IOException failure) { throw new UncheckedIOException(failure); }
            });
        } else if(source instanceof Image image) {
            int[] dimensions=imageDimensions(image);
            yoga.setMeasureFunction((width,widthMode,height,heightMode)->measureImage(dimensions,width,widthMode,height,heightMode));
        }
        return new Entry(source,style,yoga,List.copyOf(children));
    }

    private static boolean hasBreak(Node node) {
        return node.breakBefore()||node instanceof View view&&view.children().stream().anyMatch(LayoutEngine::hasBreak);
    }

    private static int[] imageDimensions(Image image) throws IOException {
        byte[] bytes=image.data();
        boolean png=bytes.length>=8&&bytes[0]==(byte)137&&bytes[1]=='P'&&bytes[2]=='N'&&bytes[3]=='G';
        boolean jpeg=bytes.length>=3&&bytes[0]==(byte)255&&bytes[1]==(byte)216&&bytes[2]==(byte)255;
        if(!png&&!jpeg)throw fail(image,"Only PNG and JPEG images are supported");
        BufferedImage decoded=ImageIO.read(new ByteArrayInputStream(bytes));
        if(decoded==null||decoded.getWidth()<=0||decoded.getHeight()<=0)throw fail(image,"Cannot decode image");
        return new int[]{decoded.getWidth(),decoded.getHeight()};
    }

    private static YogaSize measureImage(int[] natural,float width,YogaMeasureMode wm,float height,YogaMeasureMode hm) {
        float w=natural[0],h=natural[1];
        if(wm==YogaMeasureMode.EXACTLY) { w=width;h=w*natural[1]/natural[0]; }
        if(hm==YogaMeasureMode.EXACTLY) { h=height;if(wm!=YogaMeasureMode.EXACTLY)w=h*natural[0]/natural[1]; }
        if(wm==YogaMeasureMode.AT_MOST&&w>width) { h*=width/w;w=width; }
        if(hm==YogaMeasureMode.AT_MOST&&h>height) { if(wm!=YogaMeasureMode.EXACTLY)w*=height/h;h=height; }
        return new YogaSize(Math.max(0,w),Math.max(0,h));
    }

    private static ParagraphStyle paragraphStyle(Style style) {
        return new ParagraphStyle(style.fontFamily(),style.fontSize(),style.resolvedLineHeight(),style.fontWeight(),style.italic(),"en",
            cn.lihongjie.pdf.infra.paragraph.TextAlign.valueOf(style.textAlign().name()));
    }

    private LayoutBox snapshot(Entry entry,float parentX,float parentY) throws IOException {
        YogaNode yoga=entry.yoga();Style style=entry.style();
        float x=parentX+yoga.getLayoutLeft(),y=parentY+yoga.getLayoutTop();
        float width=yoga.getLayoutWidth(),height=yoga.getLayoutHeight();
        if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(width)||!Float.isFinite(height))throw fail(entry.source(),"Yoga produced non-finite geometry");
        Insets padding=edges(yoga,false),borders=edges(yoga,true);
        List<LayoutBox> children=new ArrayList<>();
        for(Entry child:entry.children())children.add(snapshot(child,x,y));
        List<ParagraphLine> lines=List.of();float lineHeight=0;
        if(entry.source() instanceof Text text) {
            float contentWidth=width-padding.horizontal()-borders.horizontal();
            if(contentWidth<=0&&!text.value().isEmpty())throw fail(text,"Text has no available content width");
            var paragraph=paragraphs.layout(text.value(),paragraphStyle(style),Math.max(contentWidth,EPS));
            lines=paragraph.lines();
            lineHeight=paragraph.lineHeight();
            if(height+EPS<paragraph.height()+padding.vertical()+borders.vertical())
                throw fail(text,"Text height constraint would clip shaped lines");
        }
        if(entry.source() instanceof View&&isAtomic(entry.source(),style)) {
            for(LayoutBox child:children)if(child.y()+child.height()>y+height-padding.bottom()-borders.bottom()+EPS)
                throw fail(entry.source(),"View height constraint would clip a child");
        }
        return new LayoutBox(entry.source(),style,x,y,width,height,padding,borders,children,lines,lineHeight);
    }

    private static Insets edges(YogaNode node,boolean borders) {
        return new Insets(edge(node,YogaEdge.TOP,borders),edge(node,YogaEdge.RIGHT,borders),edge(node,YogaEdge.BOTTOM,borders),edge(node,YogaEdge.LEFT,borders));
    }
    private static float edge(YogaNode node,YogaEdge edge,boolean border) { return border?node.getLayoutBorder(edge):node.getLayoutPadding(edge); }

    private static void apply(YogaNode node,Style s) {
        if(s.width()!=null)node.setWidth(s.width());if(s.height()!=null)node.setHeight(s.height());
        if(s.minWidth()!=null)node.setMinWidth(s.minWidth());if(s.maxWidth()!=null)node.setMaxWidth(s.maxWidth());
        if(s.minHeight()!=null)node.setMinHeight(s.minHeight());if(s.maxHeight()!=null)node.setMaxHeight(s.maxHeight());
        if(s.flexBasis()!=null)node.setFlexBasis(s.flexBasis());
        node.setFlexDirection(s.direction()==Direction.ROW?YogaFlexDirection.ROW:YogaFlexDirection.COLUMN)
            .setFlexGrow(s.flexGrow()).setFlexShrink(s.flexShrink()).setGap(YogaGutter.ALL,s.gap());
        node.setAlignItems(switch(s.align()) {case START->YogaAlign.FLEX_START;case CENTER->YogaAlign.CENTER;case END->YogaAlign.FLEX_END;case STRETCH->YogaAlign.STRETCH;});
        node.setJustifyContent(switch(s.justify()) {case START->YogaJustify.FLEX_START;case CENTER->YogaJustify.CENTER;case END->YogaJustify.FLEX_END;case SPACE_BETWEEN->YogaJustify.SPACE_BETWEEN;});
        float[] margin={s.margin().top(),s.margin().right(),s.margin().bottom(),s.margin().left()};
        float[] padding={s.padding().top(),s.padding().right(),s.padding().bottom(),s.padding().left()};
        YogaEdge[] edges={YogaEdge.TOP,YogaEdge.RIGHT,YogaEdge.BOTTOM,YogaEdge.LEFT};
        for(int i=0;i<4;i++)node.setMargin(edges[i],margin[i]).setPadding(edges[i],padding[i]);
        node.setBorder(YogaEdge.ALL,s.borderWidth());
    }

    private record Flow(LayoutBox box,List<Flow> children,boolean breakBefore) { }
    private record Split(Flow head,Flow tail) { }
    private static Flow flow(LayoutBox box) { return new Flow(box,box.children().stream().map(LayoutEngine::flow).toList(),box.source().breakBefore()); }
    private static Flow clearBreak(Flow flow) { return new Flow(flow.box(),flow.children(),false); }
    private static boolean isAtomic(Node source,Style style) {
        return !source.wrap()||source instanceof Image||source instanceof Text&&(style.height()!=null||style.minHeight()!=null||style.maxHeight()!=null)||source instanceof View&&(style.direction()!=Direction.COLUMN||style.justify()!=Justify.START||style.height()!=null||style.minHeight()!=null||style.maxHeight()!=null);
    }

    private void paginate(Page page,Style pageStyle,List<Flow> input,List<LayoutPage> output) {
        float top=pageStyle.padding().top()+pageStyle.borderWidth();
        float bottom=page.height()-pageStyle.padding().bottom()-pageStyle.borderWidth();
        float fullHeight=bottom-top;
        ArrayDeque<Flow> pending=new ArrayDeque<>(input);
        List<LayoutBox> current=new ArrayList<>();float cursor=top;Flow previous=null;
        int initialCount=output.size();
        while(!pending.isEmpty()) {
            Flow next=pending.removeFirst();
            if(next.breakBefore()) {
                if(!current.isEmpty()) { addPage(page,pageStyle,current,output);current=new ArrayList<>();cursor=top;previous=null; }
                next=clearBreak(next);
            }
            if(current.isEmpty())next=clearLeadingBreaks(next);
            float gap=next.box().style().margin().top();
            if(previous!=null)gap+=previous.box().style().margin().bottom()+pageStyle.gap();
            Flow placed=translate(next,0,cursor+gap-next.box().y());
            float available=bottom-placed.box().y();
            if(placed.box().height()<=available+EPS) {
                current.add(placed.box());cursor=placed.box().y()+placed.box().height();previous=placed;continue;
            }
            if(isAtomic(placed.box().source(),placed.box().style())) {
                if(placed.box().height()+placed.box().style().margin().top()>fullHeight+EPS)
                    throw fail(placed.box().source(),"Atomic node is larger than a page's usable height");
                if(current.isEmpty())throw fail(placed.box().source(),"Atomic node cannot fit an empty page");
                addPage(page,pageStyle,current,output);current=new ArrayList<>();cursor=top;previous=null;pending.addFirst(next);continue;
            }
            Split split=split(placed,available);
            if(split.head()==null) {
                if(current.isEmpty())throw fail(placed.box().source(),"Node cannot split on an empty page while respecting line and decoration constraints");
                addPage(page,pageStyle,current,output);current=new ArrayList<>();cursor=top;previous=null;
                pending.addFirst(split.tail()==null?next:split.tail());continue;
            }
            current.add(split.head().box());cursor=split.head().box().y()+split.head().box().height();previous=split.head();
            if(split.tail()!=null) {
                addPage(page,pageStyle,current,output);current=new ArrayList<>();cursor=top;previous=null;pending.addFirst(split.tail());
            }
        }
        if(!current.isEmpty()||output.size()==initialCount)addPage(page,pageStyle,current,output);
    }

    private void addPage(Page page,Style style,List<LayoutBox> children,List<LayoutPage> output) {
        if(output.size()>=maximumPages)throw new LayoutException("Document exceeds maximum pages: "+maximumPages);
        output.add(new LayoutPage(page.width(),page.height(),style,children));
    }

    /** A leading break at a fresh page has already been satisfied. */
    private static Flow clearLeadingBreaks(Flow flow) {
        flow=clearBreak(flow);
        if(flow.children().isEmpty())return flow;
        List<Flow> children=new ArrayList<>(flow.children());children.set(0,clearLeadingBreaks(children.get(0)));
        return copy(flow,flow.box().x(),flow.box().y(),flow.box().height(),flow.box().style(),flow.box().padding(),flow.box().borders(),children,flow.box().lines(),false);
    }

    private Split split(Flow flow,float available) {
        // Upstream considers nested break props when its containing View splits;
        // a View that fits is left intact even if a descendant has breakBefore.
        if(flow.box().height()<=available+EPS)return new Split(clearBreak(flow),null);
        if(isAtomic(flow.box().source(),flow.box().style()))return new Split(null,clearBreak(flow));
        if(flow.box().source() instanceof Text text)return splitText(flow,text,available);
        if(flow.box().source() instanceof View)return splitView(flow,available);
        return new Split(null,clearBreak(flow));
    }

    private static Split splitText(Flow flow,Text text,float available) {
        LayoutBox box=flow.box();int total=box.lines().size();
        float leading=box.padding().top()+box.borders().top();
        int take=0;float used=leading;
        for(ParagraphLine line:box.lines()) { if(used+line.height()>available+EPS)break;used+=line.height();take++; }
        take=Math.min(take,total-1);
        if(total-take<text.widows())take=total-text.widows();
        if(take<=0||take<text.orphans())return new Split(null,clearBreak(flow));
        Style headStyle=box.style().toBuilder().margin(new Insets(box.style().margin().top(),box.style().margin().right(),0,box.style().margin().left())).build();
        Style tailStyle=box.style().toBuilder().margin(new Insets(0,box.style().margin().right(),box.style().margin().bottom(),box.style().margin().left())).build();
        Insets headPadding=new Insets(box.padding().top(),box.padding().right(),0,box.padding().left());
        Insets tailPadding=new Insets(0,box.padding().right(),box.padding().bottom(),box.padding().left());
        Insets headBorder=new Insets(box.borders().top(),box.borders().right(),0,box.borders().left());
        Insets tailBorder=new Insets(0,box.borders().right(),box.borders().bottom(),box.borders().left());
        Flow head=copy(flow,box.x(),box.y(),leading+lineHeights(box.lines().subList(0,take)),headStyle,headPadding,headBorder,List.of(),box.lines().subList(0,take),false);
        Flow tail=copy(flow,box.x(),0,lineHeights(box.lines().subList(take,total))+tailPadding.bottom()+tailBorder.bottom(),tailStyle,tailPadding,tailBorder,List.of(),box.lines().subList(take,total),false);
        return new Split(head,tail);
    }

    private Split splitView(Flow flow,float available) {
        LayoutBox box=flow.box();
        if(flow.children().isEmpty())return new Split(null,clearBreak(flow));
        List<Flow> head=new ArrayList<>(),tail=new ArrayList<>();
        float cursor=box.y()+box.padding().top()+box.borders().top();Flow previous=null;
        for(int i=0;i<flow.children().size();i++) {
            Flow child=flow.children().get(i);
            if(child.breakBefore()) {
                if(head.isEmpty())return new Split(null,clearLeadingBreaks(flow));
                tail.add(clearBreak(child));tail.addAll(flow.children().subList(i+1,flow.children().size()));break;
            }
            float gap=child.box().style().margin().top();
            if(previous!=null)gap+=previous.box().style().margin().bottom()+box.style().gap();
            child=translate(child,0,cursor+gap-child.box().y());
            Split part=split(child,box.y()+available-child.box().y());
            if(part.head()!=null) { head.add(part.head());cursor=part.head().box().y()+part.head().box().height();previous=part.head(); }
            if(part.tail()!=null) { tail.add(part.tail());tail.addAll(flow.children().subList(i+1,flow.children().size()));break; }
        }
        if(tail.isEmpty()) {
            float completeHeight=cursor-box.y()+box.padding().bottom()+box.borders().bottom();
            if(previous!=null)completeHeight+=previous.box().style().margin().bottom();
            if(completeHeight<=available+EPS)return new Split(copy(flow,box.x(),box.y(),completeHeight,box.style(),box.padding(),box.borders(),head,box.lines(),false),null);
            // All content fits but the trailing decoration does not. Upstream
            // permits a decoration-only continuation rather than moving the
            // content forever when child+padding exceeds a whole page.
            if(head.isEmpty())return new Split(null,clearBreak(flow));
        }
        if(head.isEmpty())return new Split(null,clearBreak(flow));
        float headHeight=Math.max(0,available);
        Style headStyle=box.style().toBuilder().margin(new Insets(box.style().margin().top(),box.style().margin().right(),0,box.style().margin().left())).build();
        Style tailStyle=box.style().toBuilder().margin(new Insets(0,box.style().margin().right(),box.style().margin().bottom(),box.style().margin().left())).build();
        Insets headPadding=new Insets(box.padding().top(),box.padding().right(),0,box.padding().left());
        Insets tailPadding=new Insets(0,box.padding().right(),box.padding().bottom(),box.padding().left());
        Insets headBorder=new Insets(box.borders().top(),box.borders().right(),0,box.borders().left());
        Insets tailBorder=new Insets(0,box.borders().right(),box.borders().bottom(),box.borders().left());
        List<Flow> nextChildren=new ArrayList<>();cursor=0;previous=null;
        for(Flow child:tail) {
            float gap=child.box().style().margin().top();if(previous!=null)gap+=previous.box().style().margin().bottom()+box.style().gap();
            child=translate(child,0,cursor+gap-child.box().y());nextChildren.add(child);cursor=child.box().y()+child.box().height();previous=child;
        }
        // The last child's bottom margin remains part of its containing View's content.
        if(previous!=null)cursor+=previous.box().style().margin().bottom();
        Flow first=copy(flow,box.x(),box.y(),headHeight,headStyle,headPadding,headBorder,head,box.lines(),false);
        Flow rest=copy(flow,box.x(),0,cursor+tailPadding.bottom()+tailBorder.bottom(),tailStyle,tailPadding,tailBorder,nextChildren,box.lines(),false);
        return new Split(reflowFragment(first),rest);
    }

    private record FragmentEntry(Flow source,YogaNode yoga,List<FragmentEntry> children) { }

    /**
     * A split turns an intrinsically sized View into a bounded fragment. Yoga
     * must resolve its children against that height again, including shrink and
     * retained margins. Reusing the pre-split boxes can leave a 60pt child plus
     * a 30pt margin inside an 80pt fragment without Yoga's required shrink.
     *
     * Text measurement deliberately uses the retained fragment lines, never the
     * original Text.value(): replaying the source would duplicate earlier pages.
     * If reflow would need a different text width or clip retained content, keep
     * the already valid fragmentation; width-changing re-pagination is a separate
     * capability. Atomic images retain their measured aspect and dimensions.
     */
    private static Flow reflowFragment(Flow fragment) {
        LayoutBox box=fragment.box();
        if(fragment.children().isEmpty())return fragment;
        try(YogaConfig config=new YogaConfig().setPointScaleFactor(0);YogaNode root=new YogaNode(config)) {
            applyFragment(root,fragment);
            // Physical edges set by apply() take precedence over Yoga's ALL
            // shorthand. Clear each one: fragment.x/y already include margins.
            for(YogaEdge edge:new YogaEdge[]{YogaEdge.TOP,YogaEdge.RIGHT,YogaEdge.BOTTOM,YogaEdge.LEFT})root.setMargin(edge,0);
            root.setWidth(box.width()).setHeight(box.height()).setFlexShrink(0);
            List<FragmentEntry> children=new ArrayList<>();
            for(Flow child:fragment.children())children.add(fragmentEntry(child,config,root));
            root.calculateLayout(box.width(),box.height(),YogaDirection.LTR);
            FragmentEntry entry=new FragmentEntry(fragment,root,List.copyOf(children));
            Flow resolved=fragmentSnapshot(entry,box.x(),box.y());
            if(resolved==null)return fragment;
            LayoutBox after=resolved.box();
            // Reflow may redistribute children, but cannot move or resize the
            // page-bounded frame that the fragmentation step already selected.
            if(Math.abs(after.x()-box.x())>EPS||Math.abs(after.y()-box.y())>EPS||
                Math.abs(after.width()-box.width())>EPS||Math.abs(after.height()-box.height())>EPS)return fragment;
            return resolved;
        }
    }

    private static FragmentEntry fragmentEntry(Flow flow,YogaConfig config,YogaNode parent) {
        YogaNode node=new YogaNode(config);
        try {parent.addChild(node);} catch(RuntimeException|Error failure) {node.close();throw failure;}
        applyFragment(node,flow);
        List<FragmentEntry> children=new ArrayList<>();
        for(Flow child:flow.children())children.add(fragmentEntry(child,config,node));
        return new FragmentEntry(flow,node,List.copyOf(children));
    }

    private static void applyFragment(YogaNode node,Flow flow) {
        LayoutBox box=flow.box();apply(node,box.style());
        node.setWidth(box.width()).setHeight(box.height());
        float[] padding={box.padding().top(),box.padding().right(),box.padding().bottom(),box.padding().left()};
        float[] borders={box.borders().top(),box.borders().right(),box.borders().bottom(),box.borders().left()};
        YogaEdge[] edges={YogaEdge.TOP,YogaEdge.RIGHT,YogaEdge.BOTTOM,YogaEdge.LEFT};
        for(int i=0;i<edges.length;i++)node.setPadding(edges[i],padding[i]).setBorder(edges[i],borders[i]);
        if(box.source() instanceof Text) {
            float measuredHeight=lineHeights(box.lines());
            float measuredWidth=0;
            for(ParagraphLine line:box.lines())measuredWidth=Math.max(measuredWidth,line.width());
            final float intrinsicWidth=measuredWidth;
            node.setMeasureFunction((width,wm,height,hm)->new YogaSize(wm==YogaMeasureMode.EXACTLY?width:
                wm==YogaMeasureMode.AT_MOST?Math.min(width,intrinsicWidth):intrinsicWidth,measuredHeight));
            float required=measuredHeight+box.padding().vertical()+box.borders().vertical();
            node.setMinHeight(Math.max(required,box.style().minHeight()==null?0:box.style().minHeight()));
        } else if(box.source() instanceof Image) {
            node.setMinWidth(box.width()).setMinHeight(box.height());
        }
    }

    private static Flow fragmentSnapshot(FragmentEntry entry,float parentX,float parentY) {
        LayoutBox before=entry.source().box();YogaNode node=entry.yoga();
        float x=parentX+node.getLayoutLeft(),y=parentY+node.getLayoutTop();
        float width=node.getLayoutWidth(),height=node.getLayoutHeight();
        if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(width)||!Float.isFinite(height))return null;
        Insets padding=edges(node,false),borders=edges(node,true);
        if(before.source() instanceof Text) {
            float contentWidth=width-padding.horizontal()-borders.horizontal();
            if(Math.abs(contentWidth-before.contentWidth())>EPS||height+EPS<lineHeights(before.lines())+padding.vertical()+borders.vertical())return null;
        }
        if(before.source() instanceof Image&&(Math.abs(width-before.width())>EPS||Math.abs(height-before.height())>EPS))return null;
        List<Flow> children=new ArrayList<>();
        for(FragmentEntry child:entry.children()) {
            Flow resolved=fragmentSnapshot(child,x,y);
            if(resolved==null||resolved.box().y()+resolved.box().height()>y+height-padding.bottom()-borders.bottom()+EPS)return null;
            children.add(resolved);
        }
        LayoutBox resolved=new LayoutBox(before.source(),before.style(),x,y,width,height,padding,borders,
            children.stream().map(Flow::box).toList(),before.lines(),before.lineHeight());
        return new Flow(resolved,List.copyOf(children),entry.source().breakBefore());
    }

    private static Flow copy(Flow original,float x,float y,float height,Style style,Insets padding,Insets borders,List<Flow> children,List<ParagraphLine> lines,boolean breakBefore) {
        LayoutBox b=original.box();
        LayoutBox result=new LayoutBox(b.source(),style,x,y,b.width(),height,padding,borders,children.stream().map(Flow::box).toList(),lines,b.lineHeight());
        return new Flow(result,List.copyOf(children),breakBefore);
    }
    private static Flow translate(Flow flow,float dx,float dy) {
        LayoutBox b=flow.box();
        return copy(flow,b.x()+dx,b.y()+dy,b.height(),b.style(),b.padding(),b.borders(),flow.children().stream().map(c->translate(c,dx,dy)).toList(),b.lines(),flow.breakBefore());
    }
    private static LayoutException fail(Node source,String message) {
        return new LayoutException(message+" ["+source.getClass().getSimpleName()+(source.id()==null?"": " id="+source.id())+"]");
    }
    private static float lineHeights(List<ParagraphLine> lines) { double height=0;for(ParagraphLine line:lines)height+=line.height();return (float)height; }
}

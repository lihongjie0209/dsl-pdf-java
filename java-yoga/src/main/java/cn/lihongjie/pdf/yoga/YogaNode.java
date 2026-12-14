package cn.lihongjie.pdf.yoga;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
/**
 * Thread-confined owner of one official Yoga node. Close a detached root to close its subtree.
 * Raw native handles are never exposed. Closing an attached child is rejected.
 */
public final class YogaNode implements AutoCloseable {
 private final Thread owner=Thread.currentThread();
 private final YogaConfig config;
 private long handle;
 private YogaNode parent;
 private final List<YogaNode> children=new ArrayList<>();
 private boolean calculating;
 private YogaMeasureFunction measure;
 public YogaNode() { config=null;handle=NativeBridge.nodeNew(0); }
 public YogaNode(YogaConfig config) {
  this.config=Objects.requireNonNull(config);
  long configHandle=config.retain();
  try {handle=NativeBridge.nodeNew(configHandle);} catch(RuntimeException|Error e) {config.release();throw e;}
 }
 private void check() {
  if(Thread.currentThread()!=owner) throw new IllegalStateException("YogaNode is thread-confined");
  if(handle==0) throw new IllegalStateException("YogaNode is closed");
 }
 private void mutable() { check();for(YogaNode p=this;p!=null;p=p.parent) if(p.calculating) throw new IllegalStateException("Cannot mutate a Yoga tree during layout"); }
 private static float finite(float v) {if(!Float.isFinite(v)) throw new IllegalArgumentException("Value must be finite");return v;}
 private static float nonnegative(float v) {finite(v);if(v<0)throw new IllegalArgumentException("Value must be nonnegative");return v;}
 public YogaNode insertChild(YogaNode child,int index) {
  mutable();Objects.requireNonNull(child).mutable();
  if(measure!=null)throw new IllegalStateException("Measured nodes cannot have children");
  if(child.parent!=null)throw new IllegalStateException("Child is already attached");
  if(index<0||index>children.size())throw new IndexOutOfBoundsException(index);
  for(YogaNode p=this;p!=null;p=p.parent)if(p==child)throw new IllegalArgumentException("Cycle in Yoga tree");
  NativeBridge.nodeInsertChild(handle,child.handle,index);children.add(index,child);child.parent=this;return this;
 }
 public YogaNode addChild(YogaNode child) {return insertChild(child,children.size());}
 public YogaNode removeChild(YogaNode child) {
  mutable();Objects.requireNonNull(child).mutable();
  if(child.parent!=this)throw new IllegalArgumentException("Node is not a child of this parent");
  NativeBridge.nodeRemoveChild(handle,child.handle);children.remove(child);child.parent=null;return this;
 }
 public List<YogaNode> getChildren() {check();return List.copyOf(children);}
 public YogaNode getChild(int index) {check();return children.get(index);}
 public int getChildCount() {check();return children.size();}
 public YogaNode getParent() {check();return parent;}
 public YogaNode calculateLayout(float width,float height,YogaDirection direction) {
  mutable();if(parent!=null)throw new IllegalStateException("Calculate layout on a detached root");
  if(!Float.isNaN(width))nonnegative(width);if(!Float.isNaN(height))nonnegative(height);
  Objects.requireNonNull(direction);calculating=true;
  try {NativeBridge.nodeCalculate(handle,width,height,direction.ordinal());}finally {calculating=false;}return this;
 }
 public YogaNode calculateLayout(float width,float height) {return calculateLayout(width,height,YogaDirection.LTR);}
 public YogaNode setMeasureFunction(YogaMeasureFunction function) {
  mutable();if(function!=null&&!children.isEmpty())throw new IllegalStateException("Measured nodes cannot have children");
  NativeBridge.MeasureCallback callback=function==null?null:(width,widthMode,height,heightMode)->{
   YogaSize result=Objects.requireNonNull(function.measure(width,YogaMeasureMode.values()[widthMode],height,YogaMeasureMode.values()[heightMode]),"Measure result");
   return new float[]{result.width(),result.height()};
  };
  NativeBridge.nodeSetMeasure(handle,callback);measure=function;return this;
 }
 public YogaNode markDirty() {mutable();if(measure==null)throw new IllegalStateException("Only measured nodes can be marked dirty");NativeBridge.nodeMarkDirty(handle);return this;}
 private YogaNode dimension(int property,float value,int unit) {mutable();if(unit==1||unit==2)nonnegative(value);NativeBridge.styleSetDimension(handle,property,value,unit);return this;}
 private YogaNode number(int property,float value) {mutable();nonnegative(value);NativeBridge.styleSetFloat(handle,property,value);return this;}
 private YogaNode enumeration(int property,Enum<?> value) {mutable();NativeBridge.styleSetEnum(handle,property,Objects.requireNonNull(value).ordinal());return this;}
 private YogaNode edge(int property,YogaEdge edge,float value,int unit) {
  mutable();Objects.requireNonNull(edge);if(unit==1||unit==2) {if(property==1||property==2)nonnegative(value);else finite(value);}
  NativeBridge.styleSetEdge(handle,property,edge.ordinal(),value,unit);return this;
 }
 public YogaNode setWidth(float value) {return dimension(0,value,1);}
 public YogaNode setWidthPercent(float value) {return dimension(0,value,2);}
 public YogaNode setWidthAuto() {return dimension(0,Float.NaN,3);}
 public YogaNode clearWidth() {return dimension(0,Float.NaN,0);}
 public YogaNode setHeight(float value) {return dimension(1,value,1);}
 public YogaNode setHeightPercent(float value) {return dimension(1,value,2);}
 public YogaNode setHeightAuto() {return dimension(1,Float.NaN,3);}
 public YogaNode clearHeight() {return dimension(1,Float.NaN,0);}
 public YogaNode setMinWidth(float value) {return dimension(2,value,1);}
 public YogaNode setMinWidthPercent(float value) {return dimension(2,value,2);}
 public YogaNode clearMinWidth() {return dimension(2,Float.NaN,0);}
 public YogaNode setMinHeight(float value) {return dimension(3,value,1);}
 public YogaNode setMinHeightPercent(float value) {return dimension(3,value,2);}
 public YogaNode clearMinHeight() {return dimension(3,Float.NaN,0);}
 public YogaNode setMaxWidth(float value) {return dimension(4,value,1);}
 public YogaNode setMaxWidthPercent(float value) {return dimension(4,value,2);}
 public YogaNode clearMaxWidth() {return dimension(4,Float.NaN,0);}
 public YogaNode setMaxHeight(float value) {return dimension(5,value,1);}
 public YogaNode setMaxHeightPercent(float value) {return dimension(5,value,2);}
 public YogaNode clearMaxHeight() {return dimension(5,Float.NaN,0);}
 public YogaNode setDirection(YogaDirection value) {return enumeration(9,value);}
 public YogaNode setFlex(float value) {mutable();finite(value);NativeBridge.styleSetFloat(handle,12,value);return this;}
 public YogaNode setFlexGrow(float value) {return number(6,value);}
 public YogaNode setFlexShrink(float value) {return number(7,value);}
 public YogaNode setAspectRatio(float value) {return number(9,value);}
 public YogaNode setFlexBasis(float value) {return dimension(8,value,1);}
 public YogaNode setFlexBasisPercent(float value) {return dimension(8,value,2);}
 public YogaNode setFlexBasisAuto() {return dimension(8,Float.NaN,3);}
 public YogaNode setGap(YogaGutter gutter,float value) {
  Objects.requireNonNull(gutter);if(gutter==YogaGutter.ALL){number(10,value);number(11,value);return this;}
  return number(gutter==YogaGutter.ROW?10:11,value);
 }
 public YogaNode setFlexDirection(YogaFlexDirection value) {return enumeration(0,value);}
 public YogaNode setJustifyContent(YogaJustify value) {return enumeration(1,value);}
 public YogaNode setAlignItems(YogaAlign value) {return enumeration(2,value);}
 public YogaNode setAlignSelf(YogaAlign value) {return enumeration(3,value);}
 public YogaNode setAlignContent(YogaAlign value) {return enumeration(4,value);}
 public YogaNode setPositionType(YogaPositionType value) {return enumeration(5,value);}
 public YogaNode setWrap(YogaWrap value) {return enumeration(6,value);}
 public YogaNode setDisplay(YogaDisplay value) {return enumeration(7,value);}
 public YogaNode setOverflow(YogaOverflow value) {return enumeration(8,value);}
 public YogaNode setMargin(YogaEdge edge,float value) {return edge(0,edge,value,1);}
 public YogaNode setMarginPercent(YogaEdge edge,float value) {return edge(0,edge,value,2);}
 public YogaNode setMarginAuto(YogaEdge edge) {return edge(0,edge,Float.NaN,3);}
 public YogaNode setPadding(YogaEdge edge,float value) {return edge(1,edge,value,1);}
 public YogaNode setPaddingPercent(YogaEdge edge,float value) {return edge(1,edge,value,2);}
 public YogaNode setBorder(YogaEdge edge,float value) {return edge(2,edge,value,1);}
 public YogaNode setPosition(YogaEdge edge,float value) {return edge(3,edge,value,1);}
 public YogaNode setPositionPercent(YogaEdge edge,float value) {return edge(3,edge,value,2);}
 public float getLayoutLeft() {check();return NativeBridge.nodeGetLayout(handle,0);}
 public float getLayoutTop() {check();return NativeBridge.nodeGetLayout(handle,1);}
 public float getLayoutWidth() {check();return NativeBridge.nodeGetLayout(handle,2);}
 public float getLayoutHeight() {check();return NativeBridge.nodeGetLayout(handle,3);}
 public float getLayoutRight() {check();return NativeBridge.nodeGetLayout(handle,4);}
 public float getLayoutBottom() {check();return NativeBridge.nodeGetLayout(handle,5);}
 public float getLayoutMargin(YogaEdge edge) {check();Objects.requireNonNull(edge);if(edge.ordinal()>YogaEdge.END.ordinal())throw new IllegalArgumentException("Layout edge must be physical or START/END");return NativeBridge.nodeGetLayoutEdge(handle,0,edge.ordinal());}
 public float getLayoutPadding(YogaEdge edge) {check();Objects.requireNonNull(edge);if(edge.ordinal()>YogaEdge.END.ordinal())throw new IllegalArgumentException("Layout edge must be physical or START/END");return NativeBridge.nodeGetLayoutEdge(handle,1,edge.ordinal());}
 public float getLayoutBorder(YogaEdge edge) {check();Objects.requireNonNull(edge);if(edge.ordinal()>YogaEdge.END.ordinal())throw new IllegalArgumentException("Layout edge must be physical or START/END");return NativeBridge.nodeGetLayoutEdge(handle,2,edge.ordinal());}
 @Override public void close() {
  if(Thread.currentThread()!=owner)throw new IllegalStateException("YogaNode is thread-confined");
  if(handle==0)return;mutable();
  if(parent!=null)throw new IllegalStateException("Detach a child before closing it, or close its root");
  for(YogaNode child:new ArrayList<>(children)) {removeChild(child);child.close();}
  NativeBridge.nodeFree(handle);handle=0;measure=null;if(config!=null)config.release();
 }
}

package cn.lihongjie.pdf.yoga;
import static org.junit.jupiter.api.Assertions.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
class YogaNodeTest {
 @Test void officialRowGrowLayout() {
  try(YogaConfig config=new YogaConfig().setPointScaleFactor(0);YogaNode root=new YogaNode(config)) {
   root.setFlexDirection(YogaFlexDirection.ROW).setWidth(300).setHeight(100).setPadding(YogaEdge.ALL,10);
   YogaNode first=new YogaNode(config).setWidth(80);YogaNode second=new YogaNode(config).setFlexGrow(1);
   root.addChild(first).addChild(second).calculateLayout(300,100);
   assertEquals(10,first.getLayoutLeft());assertEquals(200,second.getLayoutWidth());assertEquals(80,second.getLayoutHeight());
  }
 }
 @Test void rejectsCyclesDoubleParentsAndUnsafeClose() {
  try(YogaNode root=new YogaNode();YogaNode other=new YogaNode()) {
   YogaNode child=new YogaNode();root.addChild(child);
   assertThrows(IllegalStateException.class,child::close);
   assertThrows(IllegalStateException.class,()->other.addChild(child));
   assertThrows(IllegalArgumentException.class,()->child.addChild(root));
   assertThrows(IndexOutOfBoundsException.class,()->root.insertChild(other,4));
   root.removeChild(child);child.close();child.close();
   assertThrows(IllegalStateException.class,child::getLayoutWidth);
  }
 }
 @Test void configOutlivesNodesAndCannotMutateAfterUse() {
  YogaConfig config=new YogaConfig();YogaNode node=new YogaNode(config);
  assertThrows(IllegalStateException.class,config::close);
  assertThrows(IllegalStateException.class,()->config.setUseWebDefaults(true));
  node.close();config.close();config.close();
  assertThrows(IllegalStateException.class,()->new YogaNode(config));
 }
 @Test void subtreeCloseInvalidatesDescendants() {
  YogaNode root=new YogaNode();YogaNode child=new YogaNode();root.addChild(child);root.close();
  assertThrows(IllegalStateException.class,child::getLayoutHeight);child.close();
 }
 @Test void enforcesThreadConfinement() throws Exception {
  try(YogaNode node=new YogaNode()) {
   AtomicReference<Throwable> failure=new AtomicReference<>();Thread thread=new Thread(()->{try {node.setWidth(5);}catch(Throwable e){failure.set(e);}});thread.start();thread.join();
   assertInstanceOf(IllegalStateException.class,failure.get());
  }
 }
 @Test void rejectsInvalidValuesBeforeNativeCalls() {
  try(YogaNode node=new YogaNode()) {
   assertThrows(IllegalArgumentException.class,()->node.setWidth(Float.POSITIVE_INFINITY));
   assertThrows(IllegalArgumentException.class,()->node.setPadding(YogaEdge.ALL,-1));
   assertThrows(IllegalStateException.class,node::markDirty);
   assertThrows(NullPointerException.class,()->node.setDirection(null));
   assertThrows(IllegalArgumentException.class,()->node.getLayoutMargin(YogaEdge.ALL));
  }
 }
 @Test void measureRoundTripAndReplacementInvalidateCache() {
  try(YogaNode node=new YogaNode()) {
   node.setMeasureFunction((w,wm,h,hm)->new YogaSize(42,19)).calculateLayout(Float.NaN,Float.NaN);
   assertEquals(42,node.getLayoutWidth());assertEquals(19,node.getLayoutHeight());
   node.setMeasureFunction((w,wm,h,hm)->new YogaSize(70,23)).calculateLayout(Float.NaN,Float.NaN);
   assertEquals(70,node.getLayoutWidth());
   node.setMeasureFunction(null).calculateLayout(Float.NaN,Float.NaN);
   assertEquals(0,node.getLayoutWidth());
  }
 }
 @Test void callbackExceptionReturnsSafelyThroughNativeBoundary() {
  try(YogaNode node=new YogaNode()) {
   RuntimeException expected=new RuntimeException("measure failure");
   node.setMeasureFunction((w,wm,h,hm)->{throw expected;});
   assertSame(expected,assertThrows(RuntimeException.class,()->node.calculateLayout(Float.NaN,Float.NaN)));
   node.setMeasureFunction((w,wm,h,hm)->new YogaSize(7,8));node.calculateLayout(Float.NaN,Float.NaN);assertEquals(7,node.getLayoutWidth());
  }
 }
 @Test void failedMeasureDoesNotCacheFallbackLayout() {
  try(YogaNode node=new YogaNode()) {
   java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
   node.setMeasureFunction((w,wm,h,hm)->{if(calls.getAndIncrement()==0)throw new IllegalStateException("first call fails");return new YogaSize(15,9);});
   assertThrows(IllegalStateException.class,()->node.calculateLayout(Float.NaN,Float.NaN));
   node.calculateLayout(Float.NaN,Float.NaN);assertEquals(15,node.getLayoutWidth());assertEquals(2,calls.get());
  }
 }
 @Test void cannotMutateTreeOrReenterDuringMeasure() {
  try(YogaNode root=new YogaNode()) {
   YogaNode leaf=new YogaNode();root.addChild(leaf);
   leaf.setMeasureFunction((w,wm,h,hm)->{root.setWidth(3);return new YogaSize(1,1);});
   assertThrows(IllegalStateException.class,()->root.calculateLayout(Float.NaN,Float.NaN));
   leaf.setMeasureFunction((w,wm,h,hm)->{root.calculateLayout(10,10);return new YogaSize(1,1);});
   assertThrows(IllegalStateException.class,()->root.calculateLayout(Float.NaN,Float.NaN));
  }
 }
 @Test void measuredLeafCannotHaveChildren() {
  try(YogaNode node=new YogaNode();YogaNode child=new YogaNode()) {
   node.setMeasureFunction((w,wm,h,hm)->new YogaSize(1,1));
   assertThrows(IllegalStateException.class,()->node.addChild(child));
   node.setMeasureFunction(null).addChild(child);
   assertThrows(IllegalStateException.class,()->node.setMeasureFunction((w,wm,h,hm)->new YogaSize(1,1)));
   node.removeChild(child);
  }
 }
}

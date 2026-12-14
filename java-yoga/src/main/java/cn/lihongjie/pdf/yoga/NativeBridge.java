package cn.lihongjie.pdf.yoga;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import cn.lihongjie.pdf.infra.nativeio.NativeLibraries;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Direct bindings to official Yoga's C API. No JNI adapter or Java layout algorithm. */
final class NativeBridge {
 private static final Linker LINKER=Linker.nativeLinker();
 private static final MemoryLayout SIZE_T=LINKER.canonicalLayouts().get("size_t");
 static {if(ValueLayout.ADDRESS.byteSize()!=8||SIZE_T==null||SIZE_T.byteSize()!=8)throw new UnsupportedOperationException("Yoga bindings require a supported 64-bit C ABI");}
 private static final Arena LIBRARY_ARENA=Arena.ofShared();
 private static final SymbolLookup SYMBOLS=load();
 private static final Map<String,MethodHandle> CALLS=new ConcurrentHashMap<>();
 private static final MemoryLayout SIZE=MemoryLayout.structLayout(ValueLayout.JAVA_FLOAT.withName("width"),ValueLayout.JAVA_FLOAT.withName("height"));
 private static final MemorySegment ZERO_RESULT=LIBRARY_ARENA.allocate(SIZE);
 private static final ThreadLocal<java.util.Set<Long>> FAILED_NODES=ThreadLocal.withInitial(java.util.HashSet::new);
 private static final FunctionDescriptor MEASURE=FunctionDescriptor.of(SIZE,ValueLayout.ADDRESS,ValueLayout.JAVA_FLOAT,ValueLayout.JAVA_INT,ValueLayout.JAVA_FLOAT,ValueLayout.JAVA_INT);
 private static final ThreadLocal<Map<Long,Callback>> CALLBACKS=ThreadLocal.withInitial(HashMap::new);
 private static final ThreadLocal<Throwable> FAILURE=new ThreadLocal<>();
 private static final ThreadLocal<Boolean> LAYOUT_ACTIVE=ThreadLocal.withInitial(()->false);
 @FunctionalInterface interface MeasureCallback { float[] measure(float width,int widthMode,float height,int heightMode); }
 private record Callback(MeasureCallback function,Arena arena,MemorySegment result,MemorySegment stub) {}
 private static SymbolLookup load() {
  return SymbolLookup.libraryLookup(NativeLibraries.resolve("yoga","cn.lihongjie.pdf.yoga.library"),LIBRARY_ARENA);
 }
 private static Object invoke(String name,FunctionDescriptor descriptor,Object... args) {
  try {
   MethodHandle call=CALLS.computeIfAbsent(name,key->LINKER.downcallHandle(SYMBOLS.find(key).orElseThrow(()->new UnsatisfiedLinkError("Missing official Yoga symbol: "+key)),descriptor));
   return call.invokeWithArguments(args);
  } catch(RuntimeException|Error e) {throw e;}catch(Throwable e) {throw new IllegalStateException("Yoga call failed: "+name,e);}
 }
 private static MemorySegment ptr(long value) {return value==0?MemorySegment.NULL:MemorySegment.ofAddress(value);}
 private static void onePointer(String name,long node) {invoke(name,FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),ptr(node));}
 private static void scalar(String name,long node,float value) {invoke(name,FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.JAVA_FLOAT),ptr(node),value);}
 private static void enumeration(String name,long node,int value) {invoke(name,FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.JAVA_INT),ptr(node),value);}
 static long configNew() {long address=((MemorySegment)invoke("YGConfigNew",FunctionDescriptor.of(ValueLayout.ADDRESS))).address();if(address==0)throw new OutOfMemoryError("Yoga config allocation failed");return address;}
 static void configFree(long config) {onePointer("YGConfigFree",config);}
 static void configSetPointScaleFactor(long config,float factor) {scalar("YGConfigSetPointScaleFactor",config,factor);}
 static void configSetUseWebDefaults(long config,boolean value) {invoke("YGConfigSetUseWebDefaults",FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.JAVA_BOOLEAN),ptr(config),value);}
 static long nodeNew(long config) {
  MemorySegment node=(MemorySegment)(config==0?invoke("YGNodeNew",FunctionDescriptor.of(ValueLayout.ADDRESS)):invoke("YGNodeNewWithConfig",FunctionDescriptor.of(ValueLayout.ADDRESS,ValueLayout.ADDRESS),ptr(config)));
  if(node.address()==0)throw new OutOfMemoryError("Yoga node allocation failed");return node.address();
 }
 static void nodeFree(long node) {onePointer("YGNodeFree",node);Callback callback=CALLBACKS.get().remove(node);if(callback!=null)callback.arena.close();}
 static void nodeInsertChild(long parent,long child,int index) {invoke("YGNodeInsertChild",FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.ADDRESS,SIZE_T),ptr(parent),ptr(child),(long)index);}
 static void nodeRemoveChild(long parent,long child) {invoke("YGNodeRemoveChild",FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.ADDRESS),ptr(parent),ptr(child));}
 static void styleSetFloat(long node,int property,float value) {
  String name=switch(property) {case 6->"FlexGrow";case 7->"FlexShrink";case 9->"AspectRatio";case 12->"Flex";default->null;};
  if(name!=null)scalar("YGNodeStyleSet"+name,node,value);
  else if(property==10||property==11)invoke("YGNodeStyleSetGap",FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.JAVA_INT,ValueLayout.JAVA_FLOAT),ptr(node),property==10?1:0,value);
  else throw new IllegalArgumentException("Unsupported scalar property: "+property);
 }
 static void styleSetDimension(long node,int property,float value,int unit) {
  String name=switch(property) {case 0->"Width";case 1->"Height";case 2->"MinWidth";case 3->"MinHeight";case 4->"MaxWidth";case 5->"MaxHeight";case 8->"FlexBasis";default->throw new IllegalArgumentException("Unsupported dimension property");};
  if(unit==3)onePointer("YGNodeStyleSet"+name+"Auto",node);
  else scalar("YGNodeStyleSet"+name+(unit==2?"Percent":""),node,unit==0?Float.NaN:value);
 }
 static void styleSetEnum(long node,int property,int value) {
  String name=switch(property) {case 0->"FlexDirection";case 1->"JustifyContent";case 2->"AlignItems";case 3->"AlignSelf";case 4->"AlignContent";case 5->"PositionType";case 6->"FlexWrap";case 7->"Display";case 8->"Overflow";case 9->"Direction";default->throw new IllegalArgumentException("Unsupported enum property");};
  enumeration("YGNodeStyleSet"+name,node,value);
 }
 static void styleSetEdge(long node,int property,int edge,float value,int unit) {
  String name=switch(property) {case 0->"Margin";case 1->"Padding";case 2->"Border";case 3->"Position";default->throw new IllegalArgumentException("Unsupported edge property");};
  if(unit==3)invoke("YGNodeStyleSet"+name+"Auto",FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.JAVA_INT),ptr(node),edge);
  else invoke("YGNodeStyleSet"+name+(unit==2?"Percent":""),FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.JAVA_INT,ValueLayout.JAVA_FLOAT),ptr(node),edge,value);
 }
 static void nodeCalculate(long node,float width,float height,int direction) {
  if(LAYOUT_ACTIVE.get())throw new IllegalStateException("Reentrant Yoga layout is unsupported");
  FAILURE.remove();FAILED_NODES.get().clear();LAYOUT_ACTIVE.set(true);
  try {invoke("YGNodeCalculateLayout",FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.JAVA_FLOAT,ValueLayout.JAVA_FLOAT,ValueLayout.JAVA_INT),ptr(node),width,height,direction);}finally {LAYOUT_ACTIVE.remove();}
  Throwable failure=FAILURE.get();FAILURE.remove();
  for(long failed:FAILED_NODES.get())nodeMarkDirty(failed);
  FAILED_NODES.remove();
  if(failure instanceof RuntimeException e)throw e;if(failure instanceof Error e)throw e;if(failure!=null)throw new IllegalStateException("Yoga measure callback failed",failure);
 }
 static float nodeGetLayout(long node,int field) {
  String name=switch(field) {case 0->"Left";case 1->"Top";case 2->"Width";case 3->"Height";case 4->"Right";case 5->"Bottom";default->throw new IllegalArgumentException("Unsupported layout field");};
  return (float)invoke("YGNodeLayoutGet"+name,FunctionDescriptor.of(ValueLayout.JAVA_FLOAT,ValueLayout.ADDRESS),ptr(node));
 }
 static float nodeGetLayoutEdge(long node,int property,int edge) {
  String name=switch(property) {case 0->"Margin";case 1->"Padding";case 2->"Border";default->throw new IllegalArgumentException("Unsupported layout edge property");};
  return (float)invoke("YGNodeLayoutGet"+name,FunctionDescriptor.of(ValueLayout.JAVA_FLOAT,ValueLayout.ADDRESS,ValueLayout.JAVA_INT),ptr(node),edge);
 }
 static void nodeSetMeasure(long node,MeasureCallback function) {
  Callback previous=CALLBACKS.get().get(node);
  Callback next=null;
  if(function!=null) {
   Arena arena=Arena.ofConfined();
   try {
    MethodHandle target=MethodHandles.lookup().findStatic(NativeBridge.class,"measure",MethodType.methodType(MemorySegment.class,MemorySegment.class,float.class,int.class,float.class,int.class));
    next=new Callback(function,arena,arena.allocate(SIZE),LINKER.upcallStub(target,MEASURE,arena));
   }catch(ReflectiveOperationException|RuntimeException|Error e) {arena.close();throw new IllegalStateException("Cannot create Yoga measure callback",e);}
  }
  if(previous!=null && next==null)nodeMarkDirty(node);
  try {invoke("YGNodeSetMeasureFunc",FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,ValueLayout.ADDRESS),ptr(node),next==null?MemorySegment.NULL:next.stub);}
  catch(RuntimeException|Error e) {if(next!=null)next.arena.close();throw e;}
  if(next==null)CALLBACKS.get().remove(node);else CALLBACKS.get().put(node,next);
  if(previous!=null)previous.arena.close();
  if(next!=null)nodeMarkDirty(node);
 }
 private static MemorySegment measure(MemorySegment node,float width,int widthMode,float height,int heightMode) {
  Callback callback=CALLBACKS.get().get(node.address());
  if(callback==null) {
   if(FAILURE.get()==null)FAILURE.set(new IllegalStateException("No registered Yoga measure callback"));
   FAILED_NODES.get().add(node.address());return ZERO_RESULT;
  }
  // No Java exception may escape this upcall boundary.
  try {
   float[] result=callback.function.measure(width,widthMode,height,heightMode);
   if(result==null||result.length!=2||!Float.isFinite(result[0])||!Float.isFinite(result[1])||result[0]<0||result[1]<0)throw new IllegalArgumentException("Measure must return two finite nonnegative dimensions");
   callback.result.set(ValueLayout.JAVA_FLOAT,0,result[0]);callback.result.set(ValueLayout.JAVA_FLOAT,4,result[1]);
  }catch(Throwable failure) {
   if(FAILURE.get()==null)FAILURE.set(failure);
   FAILED_NODES.get().add(node.address());
   callback.result.set(ValueLayout.JAVA_FLOAT,0,0);callback.result.set(ValueLayout.JAVA_FLOAT,4,0);
  }
  return callback.result;
 }
 static void nodeMarkDirty(long node) {onePointer("YGNodeMarkDirty",node);}
 private NativeBridge() {}
}

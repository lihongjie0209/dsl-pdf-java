package cn.lihongjie.pdf.yoga;
/** Thread-confined native configuration; must outlive all nodes created with it. */
public final class YogaConfig implements AutoCloseable {
 private final Thread owner=Thread.currentThread();
 private long handle=NativeBridge.configNew();
 private int liveNodes;
 void check() { if(Thread.currentThread()!=owner) throw new IllegalStateException("YogaConfig is thread-confined"); if(handle==0) throw new IllegalStateException("YogaConfig is closed"); }
 long retain() { check(); liveNodes++; return handle; }
 void release() { liveNodes--; }
 public YogaConfig setPointScaleFactor(float factor) {
  check(); if(!Float.isFinite(factor)||factor<0) throw new IllegalArgumentException("Point scale factor must be finite and nonnegative");
  if(liveNodes>0) throw new IllegalStateException("Configure point scale before creating nodes");
  NativeBridge.configSetPointScaleFactor(handle,factor);return this;
 }
 public YogaConfig setUseWebDefaults(boolean value) {
  check();if(liveNodes>0)throw new IllegalStateException("Configure defaults before creating nodes");
  NativeBridge.configSetUseWebDefaults(handle,value);return this;
 }
 @Override public void close() {
  if(Thread.currentThread()!=owner) throw new IllegalStateException("YogaConfig is thread-confined");
  if(handle==0)return;
  if(liveNodes>0) throw new IllegalStateException("Close nodes before their YogaConfig");
  NativeBridge.configFree(handle);handle=0;
 }
}

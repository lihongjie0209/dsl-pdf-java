package cn.lihongjie.pdf.yoga;
/** Callback executes synchronously on the node's creating thread. Do not mutate the tree from this callback. */
@FunctionalInterface
public interface YogaMeasureFunction {
 YogaSize measure(float width,YogaMeasureMode widthMode,float height,YogaMeasureMode heightMode);
}

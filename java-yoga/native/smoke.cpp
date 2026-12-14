#include <yoga/Yoga.h>
#include <cmath>
#include <cstdio>
#include <stdexcept>

namespace {
void closeTo(float actual, float expected, const char* field) {
  if (!std::isfinite(actual) || std::abs(actual - expected) > 0.001f) {
    std::fprintf(stderr, "%s: expected %f, got %f\n", field, expected, actual);
    throw std::runtime_error("Unexpected native Yoga layout");
  }
}
int measurements = 0;
YGSize measure(YGNodeConstRef, float width, YGMeasureMode widthMode,
               float, YGMeasureMode) {
  ++measurements;
  return {widthMode == YGMeasureModeExactly ? width : 35.25f, 12.5f};
}
}
int main() {
  YGConfigRef config = YGConfigNew();
  YGConfigSetPointScaleFactor(config, 0);
  YGNodeRef root = YGNodeNewWithConfig(config);
  YGNodeStyleSetWidth(root, 200);
  YGNodeStyleSetHeight(root, 100);
  YGNodeStyleSetFlexDirection(root, YGFlexDirectionRow);
  YGNodeStyleSetPadding(root, YGEdgeAll, 10);
  YGNodeStyleSetGap(root, YGGutterColumn, 8);
  YGNodeStyleSetAlignItems(root, YGAlignCenter);
  YGNodeRef first = YGNodeNewWithConfig(config);
  YGNodeStyleSetWidthPercent(first, 25);
  YGNodeStyleSetHeight(first, 20);
  YGNodeRef second = YGNodeNewWithConfig(config);
  YGNodeSetMeasureFunc(second, measure);
  YGNodeInsertChild(root, first, 0);
  YGNodeInsertChild(root, second, 1);
  YGNodeCalculateLayout(root, YGUndefined, YGUndefined, YGDirectionLTR);
  closeTo(YGNodeLayoutGetLeft(first), 10, "first.left");
  closeTo(YGNodeLayoutGetWidth(first), 45, "first.widthPercent");
  closeTo(YGNodeLayoutGetTop(first), 40, "first.center");
  closeTo(YGNodeLayoutGetLeft(second), 63, "second.gap");
  closeTo(YGNodeLayoutGetWidth(second), 35.25f, "second.measure.width");
  closeTo(YGNodeLayoutGetHeight(second), 12.5f, "second.measure.height");
  if (!measurements) throw std::runtime_error("Measure callback was not invoked");
  YGNodeCalculateLayout(root, YGUndefined, YGUndefined, YGDirectionRTL);
  closeTo(YGNodeLayoutGetLeft(first), 145, "rtl.first.left");
  YGNodeFreeRecursive(root);
  YGConfigFree(config);
  std::puts("Official Yoga shared C ABI: percentage, gap, alignment, callback struct return and RTL passed");
}

#include <yoga/Yoga.h>
#include <hb.h>
#include <hb-ot.h>
#include <cmath>
#include <cstring>
#include <iostream>

static YGSize measure(YGNodeConstRef, float width, YGMeasureMode mode, float, YGMeasureMode) {
  return {mode == YGMeasureModeExactly ? width : 42.0f, 19.0f};
}
int main() {
  if (std::strcmp(hb_version_string(), "8.3.0") != 0) return 1;
  hb_buffer_t* buffer = hb_buffer_create();
  hb_buffer_add_utf8(buffer, "ffi", -1, 0, -1);
  hb_buffer_guess_segment_properties(buffer);
  if (hb_buffer_get_length(buffer) != 3 || !hb_buffer_allocation_successful(buffer)) return 2;
  hb_buffer_destroy(buffer);
  YGConfigRef config = YGConfigNew();
  YGConfigSetPointScaleFactor(config, 0);
  YGNodeRef root = YGNodeNewWithConfig(config);
  YGNodeStyleSetWidth(root, 300);
  YGNodeStyleSetHeight(root, 100);
  YGNodeStyleSetFlexDirection(root, YGFlexDirectionRow);
  YGNodeRef a = YGNodeNewWithConfig(config), b = YGNodeNewWithConfig(config);
  YGNodeStyleSetWidth(a, 100);
  YGNodeStyleSetFlexGrow(b, 1);
  YGNodeInsertChild(root, a, 0); YGNodeInsertChild(root, b, 1);
  YGNodeCalculateLayout(root, 300, 100, YGDirectionLTR);
  if (std::fabs(YGNodeLayoutGetWidth(b) - 200) > 0.001f) return 3;
  YGNodeFreeRecursive(root);
  YGNodeRef leaf = YGNodeNewWithConfig(config); YGNodeSetMeasureFunc(leaf, measure);
  YGNodeCalculateLayout(leaf, YGUndefined, YGUndefined, YGDirectionLTR);
  bool valid = std::fabs(YGNodeLayoutGetWidth(leaf) - 42) < 0.001f && std::fabs(YGNodeLayoutGetHeight(leaf) - 19) < 0.001f;
  YGNodeFree(leaf); YGConfigFree(config);
  if (!valid) return 4;
  std::cout << "Official Yoga 3.2.1 C ABI and HarfBuzz " << hb_version_string() << " smoke passed\n";
  return 0;
}

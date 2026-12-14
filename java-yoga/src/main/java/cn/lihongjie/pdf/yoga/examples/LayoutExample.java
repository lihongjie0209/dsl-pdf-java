package cn.lihongjie.pdf.yoga.examples;

import cn.lihongjie.pdf.yoga.YogaConfig;
import cn.lihongjie.pdf.yoga.YogaDirection;
import cn.lihongjie.pdf.yoga.YogaFlexDirection;
import cn.lihongjie.pdf.yoga.YogaNode;

/** A runnable example using the official engine through Java FFM. */
public final class LayoutExample {
    private LayoutExample() {}

    public static void main(String[] args) {
        try (var config = new YogaConfig().setPointScaleFactor(0);
             var root = new YogaNode(config)) {
            root.setWidth(300).setHeight(100).setFlexDirection(YogaFlexDirection.ROW);
            var left = new YogaNode(config).setWidth(100);
            root.addChild(left);
            var right = new YogaNode(config).setFlexGrow(1);
            root.addChild(right);
            root.calculateLayout(300, 100, YogaDirection.LTR);
            System.out.printf("left: x=%.1f width=%.1f%n", left.getLayoutLeft(), left.getLayoutWidth());
            System.out.printf("right: x=%.1f width=%.1f%n", right.getLayoutLeft(), right.getLayoutWidth());
        }
    }
}

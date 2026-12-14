package cn.lihongjie.pdf.yoga;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Independent boundary checks for FFM ownership and Java exceptions across native frames. */
class YogaSafetyReviewTest {
    @Test void callbackCannotMutateActiveTreeAndExceptionReturnsToJava() {
        try (var root = new YogaNode()) {
            var measured = new YogaNode();
            root.addChild(measured);
            measured.setMeasureFunction((w,wm,h,hm) -> {
                root.setWidth(100);
                return new YogaSize(20,10);
            });
            assertThrows(IllegalStateException.class, () -> root.calculateLayout(200,100));
            measured.setMeasureFunction((w,wm,h,hm) -> new YogaSize(20,10));
            root.calculateLayout(200,100);
            assertEquals(10, measured.getLayoutHeight(), 0.0001);
        }
    }

    @Test void callbackFailureCanBeReplacedAndLayoutRecomputed() {
        try (var root = new YogaNode()) {
            var measured = new YogaNode(); root.addChild(measured);
            IllegalArgumentException sentinel = new IllegalArgumentException("measure failure");
            measured.setMeasureFunction((w,wm,h,hm) -> { throw sentinel; });
            assertSame(sentinel, assertThrows(IllegalArgumentException.class, () -> root.calculateLayout(200,100)));
            measured.setMeasureFunction((w,wm,h,hm) -> new YogaSize(40,25));
            root.calculateLayout(200,100);
            assertEquals(25, measured.getLayoutHeight(), 0.0001);
        }
    }

    @Test void rootOwnsSubtreeAndConfigMustOutliveAllNodes() {
        var config = new YogaConfig();
        var root = new YogaNode(config); var child = new YogaNode(config);
        try {
            root.addChild(child);
            assertThrows(IllegalStateException.class, config::close);
            assertThrows(IllegalStateException.class, child::close);
            root.close();
            assertThrows(IllegalStateException.class, child::getLayoutWidth);
            assertThrows(IllegalStateException.class, root::getLayoutWidth);
            assertDoesNotThrow(root::close);
            assertDoesNotThrow(config::close);
        } finally { root.close(); config.close(); }
    }

    @Test void crossThreadAccessRejectedWithoutTouchingNativeHandle() throws InterruptedException {
        try (var root = new YogaNode()) {
            var failure = new AtomicReference<Throwable>();
            Thread thread = new Thread(() -> {
                try { root.getLayoutWidth(); }
                catch (Throwable exception) { failure.set(exception); }
            });
            thread.start(); thread.join();
            assertInstanceOf(IllegalStateException.class, failure.get());
            root.calculateLayout(100,50);
            assertEquals(100,root.getLayoutWidth(),0.0001);
        }
    }

    @Test void invalidCallbackReturnDoesNotUnwindThroughC() {
        try (var node = new YogaNode()) {
            node.setMeasureFunction((w,wm,h,hm) -> null);
            assertThrows(NullPointerException.class, () -> node.calculateLayout(Float.NaN,Float.NaN));
            node.setMeasureFunction((w,wm,h,hm) -> new YogaSize(12,13));
            node.calculateLayout(Float.NaN,Float.NaN);
            assertEquals(12,node.getLayoutWidth(),0.0001);
            assertEquals(13,node.getLayoutHeight(),0.0001);
        }
    }
}

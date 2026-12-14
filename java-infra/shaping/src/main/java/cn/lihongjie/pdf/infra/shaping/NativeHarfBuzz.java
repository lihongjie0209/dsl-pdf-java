package cn.lihongjie.pdf.infra.shaping;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import cn.lihongjie.pdf.infra.nativeio.NativeLibraries;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Direct official HarfBuzz C ABI, with no callbacks or JNI adapter. */
final class NativeHarfBuzz {
    static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT;
    static final AddressLayout ADDRESS = ValueLayout.ADDRESS;
    static final MemoryLayout GLYPH_INFO = MemoryLayout.structLayout(INT, INT, INT, INT, INT);
    static final MemoryLayout GLYPH_POSITION = MemoryLayout.structLayout(INT, INT, INT, INT, INT);
    static final MemoryLayout FEATURE = MemoryLayout.structLayout(INT, INT, INT, INT);
    private static final Arena LIBRARY_ARENA = Arena.ofShared();
    private static final Linker LINKER = Linker.nativeLinker();
    static { if(ADDRESS.byteSize()!=8||INT.byteSize()!=4||GLYPH_INFO.byteSize()!=20||GLYPH_POSITION.byteSize()!=20||FEATURE.byteSize()!=16)throw new UnsupportedOperationException("HarfBuzz bindings require a supported 64-bit C ABI"); }
    private static final SymbolLookup SYMBOLS = load();
    private static final Map<String, MethodHandle> CALLS = new ConcurrentHashMap<>();
    static final String VERSION = version();

    private static SymbolLookup load() {
        return SymbolLookup.libraryLookup(NativeLibraries.resolve("harfbuzz","cn.lihongjie.pdf.harfbuzz.library"),LIBRARY_ARENA);
    }
    private static String version() {
        MemorySegment version = pointer("hb_version_string");
        String actual = version.reinterpret(64).getString(0);
        String expected = System.getProperty("cn.lihongjie.pdf.harfbuzz.expectedVersion", "8.3.0");
        if (!actual.equals(expected))
            throw new UnsatisfiedLinkError("HarfBuzz version mismatch: expected " + expected + ", loaded " + actual
                    + "; explicitly select and validate another runtime with cn.lihongjie.pdf.harfbuzz.expectedVersion");
        return actual;
    }
    static Object invoke(String name, FunctionDescriptor descriptor, Object... args) {
        try {
            MethodHandle call = CALLS.computeIfAbsent(name, key -> LINKER.downcallHandle(
                    SYMBOLS.find(key).orElseThrow(() -> new UnsatisfiedLinkError("Missing HarfBuzz symbol: " + key)), descriptor));
            return call.invokeWithArguments(args);
        } catch (RuntimeException | Error e) { throw e; }
        catch (Throwable e) { throw new IllegalStateException("HarfBuzz call failed: " + name, e); }
    }
    static MemorySegment pointer(String name) {
        return (MemorySegment) invoke(name, FunctionDescriptor.of(ADDRESS));
    }
    static MemorySegment pointer(String name, MemorySegment value) {
        return (MemorySegment) invoke(name, FunctionDescriptor.of(ADDRESS, ADDRESS), value);
    }
    static void destroy(String name, MemorySegment value) {
        if (value != null && value.address() != 0)
            invoke(name, FunctionDescriptor.ofVoid(ADDRESS), value);
    }
    static void requirePointer(MemorySegment value, String operation) {
        if (value.address() == 0) throw new IllegalStateException("HarfBuzz allocation failed: " + operation);
    }
    private NativeHarfBuzz() {}
}

package cn.lihongjie.pdf.runtimeprobe;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Independent Java 22 FFM check against the actual container's libc. */
class RuntimeFfmProbe {
    public static void main(String[] args) throws Throwable {
        var linker = Linker.nativeLinker();
        var symbols = linker.defaultLookup();
        var getpid = linker.downcallHandle(symbols.find("getpid").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT));
        int pid = (int)getpid.invokeExact();
        if (pid <= 0) throw new IllegalStateException("Invalid native PID: " + pid);
        var strlen = linker.downcallHandle(symbols.find("strlen").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        try (var arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocateFrom("CentOS7 FFM");
            long length = (long)strlen.invokeExact(input);
            if (length != 11) throw new IllegalStateException("Native size_t result mismatch: " + length);
            System.out.println("PASS Java22 FFM on " + Runtime.version() + ": getpid=" + pid + ", strlen=" + length);
        }
    }
}

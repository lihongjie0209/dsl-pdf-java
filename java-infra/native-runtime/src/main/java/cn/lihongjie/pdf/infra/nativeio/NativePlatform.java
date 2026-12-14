package cn.lihongjie.pdf.infra.nativeio;

import java.util.Locale;
import java.util.Set;

/** Supported native ABIs. Linux artifacts target glibc, not musl/Android. */
public record NativePlatform(String os, String architecture) {
    private static final Set<String> SUPPORTED=Set.of("linux-x64","linux-arm64","windows-x64","macos-x64","macos-arm64");
    public NativePlatform {
        if(!SUPPORTED.contains(os+"-"+architecture))throw new IllegalArgumentException("Unsupported native platform: "+os+"-"+architecture+"; supported: "+SUPPORTED);
    }
    public String classifier(){return os+"-"+architecture;}
    public String libraryName(String engine){
        if(!engine.equals("yoga")&&!engine.equals("harfbuzz"))throw new IllegalArgumentException("Unsupported native engine: "+engine);
        return os.equals("windows")?engine+".dll":"lib"+engine+(os.equals("macos")?".dylib":".so");
    }
    public static NativePlatform current(){return detect(System.getProperty("os.name"),System.getProperty("os.arch"));}
    public static NativePlatform detect(String name,String arch){
        String n=name.toLowerCase(Locale.ROOT),a=arch.toLowerCase(Locale.ROOT);
        String os=n.startsWith("windows")?"windows":n.equals("mac os x")||n.equals("macos")||n.equals("darwin")?"macos":n.equals("linux")?"linux":"unsupported-"+name;
        String cpu=switch(a){case "amd64","x86_64","x64"->"x64";case "aarch64","arm64"->"arm64";default->"unsupported-"+arch;};
        return new NativePlatform(os,cpu);
    }
}

package cn.lihongjie.pdf.infra.nativeio;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Resolves trusted application-bundled native libraries without a runtime compiler or system search. */
public final class NativeLibraries {
    public static final String CACHE_PROPERTY="cn.lihongjie.pdf.native.cache";
    private static final Map<Path,Object> LOCKS=new ConcurrentHashMap<>();
    private static final Map<String,String> VERSIONS=Map.of("yoga","3.2.1","harfbuzz","8.3.0");
    private NativeLibraries(){}

    /** Explicit file overrides are intentional caller configuration and are not bundle-checksummed. */
    public static Path resolve(String engine,String explicitProperty){
        if(!VERSIONS.containsKey(engine))throw new IllegalArgumentException("Unsupported native engine: "+engine);
        Objects.requireNonNull(explicitProperty);
        String override=System.getProperty(explicitProperty);
        if(override!=null&&!override.isBlank()){
            Path path=Path.of(override).toAbsolutePath().normalize();
            if(!Files.isRegularFile(path)||!Files.isReadable(path))throw new IllegalArgumentException("Native override is not a readable library file: "+path);
            return path;
        }
        NativePlatform platform=NativePlatform.current();
        String configured=System.getProperty(CACHE_PROPERTY);
        Path cache=configured==null||configured.isBlank()?Path.of(System.getProperty("java.io.tmpdir"),"dsl-pdf-java-natives-"+sha256(System.getProperty("user.name", "unknown").getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0,12)):Path.of(configured);
        try{return resolveBundled(engine,platform,NativeLibraries.class.getClassLoader(),cache);}
        catch(IOException failure){
            var error=new UnsatisfiedLinkError("Cannot prepare bundled "+engine+" for "+platform.classifier()+": "+failure.getMessage()+". Include the matching native JAR, or set -D"+explicitProperty+"=/absolute/library/path. Choose an executable writable extraction location with -D"+CACHE_PROPERTY+"=/path if needed.");
            error.initCause(failure);throw error;
        }
    }

    static Path resolveBundled(String engine,NativePlatform platform,ClassLoader resources,Path cache) throws IOException {
        String expectedVersion=VERSIONS.get(engine);
        if(expectedVersion==null)throw new IllegalArgumentException("Unsupported native engine: "+engine);
        String prefix="META-INF/native/"+platform.classifier()+"/";
        Properties manifest=new Properties();
        try(var input=resources.getResourceAsStream(prefix+"manifest.properties")){
            if(input==null)throw new FileNotFoundException("Missing "+prefix+"manifest.properties");
            manifest.load(input);
        }
        if(!"1".equals(manifest.getProperty("schema.version")))throw new IOException("Unsupported native manifest schema");
        if(!platform.classifier().equals(manifest.getProperty("platform")))throw new IOException("Native manifest platform mismatch");
        if(!expectedVersion.equals(manifest.getProperty(engine+".version")))throw new IOException("Native manifest "+engine+" version mismatch; expected "+expectedVersion);
        String filename=manifest.getProperty(engine+".file");
        if(!platform.libraryName(engine).equals(filename))throw new IOException("Native library filename is not the expected platform basename");
        String hash=manifest.getProperty(engine+".sha256","");
        if(!hash.matches("[0-9a-f]{64}"))throw new IOException("Invalid native SHA-256 manifest entry");
        byte[] binary;
        try(var input=resources.getResourceAsStream(prefix+filename)){
            if(input==null)throw new FileNotFoundException("Missing "+prefix+filename);
            binary=input.readAllBytes();
        }
        if(binary.length==0||!hash.equals(sha256(binary)))throw new IOException("Bundled native library checksum mismatch: "+filename);
        Path base=cache.toAbsolutePath().normalize();privateDirectory(base);
        Path platformDir=base.resolve(platform.classifier());privateDirectory(platformDir);
        Path directory=platformDir.resolve(engine+"-"+hash);privateDirectory(directory);
        Path library=directory.resolve(filename),lock=directory.resolve(".extract.lock");
        synchronized(LOCKS.computeIfAbsent(directory,ignored->new Object())){
            if(Files.isSymbolicLink(lock))throw new IOException("Native extraction lock must not be a symbolic link");
            try(var channel=FileChannel.open(lock,StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
                var ignored=channel.lock()){
                if(Files.exists(library,LinkOption.NOFOLLOW_LINKS)){
                    if(!Files.isRegularFile(library,LinkOption.NOFOLLOW_LINKS)||!hash.equals(sha256(Files.readAllBytes(library))))throw new IOException("Extracted native library checksum mismatch: "+library);
                    return library;
                }
                Path temporary=Files.createTempFile(directory,".extract-",".tmp");
                try{
                    Files.write(temporary,binary,StandardOpenOption.TRUNCATE_EXISTING);
                    try{Files.setPosixFilePermissions(temporary,PosixFilePermissions.fromString("rw-------"));}catch(UnsupportedOperationException notPosix){}
                    try{Files.move(temporary,library,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException unsupported){Files.move(temporary,library);}
                }finally{Files.deleteIfExists(temporary);}
                if(!hash.equals(sha256(Files.readAllBytes(library))))throw new IOException("Native extraction checksum mismatch: "+library);
                return library;
            }
        }
    }

    private static void privateDirectory(Path directory) throws IOException {
        if(Files.isSymbolicLink(directory))throw new IOException("Native cache must not be a symbolic link: "+directory);
        try{Files.createDirectories(directory,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));Files.setPosixFilePermissions(directory,PosixFilePermissions.fromString("rwx------"));}
        catch(UnsupportedOperationException notPosix){Files.createDirectories(directory);}
    }
    private static String sha256(byte[] input){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}}
}

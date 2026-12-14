package cn.lihongjie.pdf.infra.nativeio;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NativeLibrariesTest {
    @TempDir Path temp;
    private static final NativePlatform LINUX=new NativePlatform("linux","x64");
    private static final byte[] BYTES={1,2,3,4,5};
    private URLClassLoader resources(Properties changes,boolean binary) throws Exception {
        Path directory=Files.createTempDirectory(temp,"resources-");Path base=directory.resolve("META-INF/native/linux-x64");Files.createDirectories(base);
        Properties manifest=new Properties();manifest.setProperty("schema.version","1");manifest.setProperty("platform","linux-x64");manifest.setProperty("yoga.version","3.2.1");manifest.setProperty("yoga.file","libyoga.so");manifest.setProperty("yoga.sha256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(BYTES)));manifest.putAll(changes);
        try(var out=Files.newOutputStream(base.resolve("manifest.properties"))){manifest.store(out,null);}
        if(binary)Files.write(base.resolve("libyoga.so"),BYTES);
        return new URLClassLoader(new java.net.URL[]{directory.toUri().toURL()},null);
    }
    private Properties changed(String key,String value){Properties p=new Properties();p.setProperty(key,value);return p;}

    @Test void supportedPlatformAliasesAndLibraryNamesAreExplicit() {
        assertEquals("linux-x64",NativePlatform.detect("Linux","amd64").classifier());
        assertEquals("linux-arm64",NativePlatform.detect("Linux","aarch64").classifier());
        assertEquals("windows-x64",NativePlatform.detect("Windows 11","x86_64").classifier());
        assertEquals("macos-x64",NativePlatform.detect("Mac OS X","x64").classifier());
        assertEquals("macos-arm64",NativePlatform.detect("Darwin","arm64").classifier());
        assertEquals("yoga.dll",NativePlatform.detect("Windows 11","amd64").libraryName("yoga"));
        assertEquals("libharfbuzz.dylib",NativePlatform.detect("macOS","aarch64").libraryName("harfbuzz"));
        assertThrows(IllegalArgumentException.class,()->NativePlatform.detect("Windows 11","arm64"));
        assertThrows(IllegalArgumentException.class,()->NativePlatform.detect("Linux","x86"));
        assertThrows(IllegalArgumentException.class,()->NativePlatform.detect("FreeBSD","amd64"));
    }
    @Test void verifiedBundleIsExtractedAndReusedWithoutCompilerOrSystemLookup() throws Exception {
        try(var loader=resources(new Properties(),true)){
            Path cache=temp.resolve("cache");Path first=NativeLibraries.resolveBundled("yoga",LINUX,loader,cache);
            assertArrayEquals(BYTES,Files.readAllBytes(first));assertEquals("libyoga.so",first.getFileName().toString());
            assertEquals(first,NativeLibraries.resolveBundled("yoga",LINUX,loader,cache));
            assertTrue(first.startsWith(cache));
            if(Files.getFileStore(first).supportsFileAttributeView("posix"))assertEquals(PosixFilePermissions.fromString("rwx------"),Files.getPosixFilePermissions(first.getParent()));
        }
    }
    @Test void wrongManifestVersionPlatformFilenameAndChecksumAreRejected() throws Exception {
        for(Properties bad:List.of(changed("schema.version","2"),changed("platform","windows-x64"),changed("yoga.version","9.0.0"),changed("yoga.file","../libyoga.so"),changed("yoga.sha256","0".repeat(64)),changed("yoga.sha256","not-a-sha")))
            try(var loader=resources(bad,true)){assertThrows(IOException.class,()->NativeLibraries.resolveBundled("yoga",LINUX,loader,temp.resolve("cache")));}
    }
    @Test void missingManifestAndBinaryNeverFallBackToInstalledSystemLibraries() throws Exception {
        try(var empty=new URLClassLoader(new java.net.URL[0],null)){
            assertThrows(FileNotFoundException.class,()->NativeLibraries.resolveBundled("yoga",LINUX,empty,temp.resolve("cache")));
        }
        try(var missing=resources(new Properties(),false)){
            assertThrows(FileNotFoundException.class,()->NativeLibraries.resolveBundled("yoga",LINUX,missing,temp.resolve("cache")));
        }
    }
    @Test void corruptExistingExtractionIsRefusedRatherThanSilentlyLoaded() throws Exception {
        try(var loader=resources(new Properties(),true)){
            Path library=NativeLibraries.resolveBundled("yoga",LINUX,loader,temp.resolve("cache"));Files.write(library,new byte[]{9,9,9});
            IOException failure=assertThrows(IOException.class,()->NativeLibraries.resolveBundled("yoga",LINUX,loader,temp.resolve("cache")));
            assertTrue(failure.getMessage().contains("checksum mismatch"));
        }
    }
    @Test void concurrentExtractionProducesOneVerifiedCompleteFile() throws Exception {
        try(var loader=resources(new Properties(),true);var executor=Executors.newFixedThreadPool(4)){
            List<Future<Path>> work=new ArrayList<>();
            for(int i=0;i<16;i++)work.add(executor.submit(()->NativeLibraries.resolveBundled("yoga",LINUX,loader,temp.resolve("cache"))));
            Path expected=work.getFirst().get();
            for(var result:work){assertEquals(expected,result.get());assertArrayEquals(BYTES,Files.readAllBytes(result.get()));}
            try(var files=Files.list(expected.getParent())){assertEquals(Set.of("libyoga.so",".extract.lock"),files.map(p->p.getFileName().toString()).collect(java.util.stream.Collectors.toSet()));}
        }
    }
    @Test void explicitOverridesAreReadableFilesAndRemainHighestPriority() throws Exception {
        String property="cn.lihongjie.pdf.native.test.override";Path file=temp.resolve("override.bin");Files.write(file,BYTES);
        try{
            System.setProperty(property,file.toString());assertEquals(file.toAbsolutePath(),NativeLibraries.resolve("yoga",property));
            System.setProperty(property,temp.resolve("missing").toString());assertThrows(IllegalArgumentException.class,()->NativeLibraries.resolve("yoga",property));
            assertThrows(IllegalArgumentException.class,()->NativeLibraries.resolve("unknown",property));
        }finally{System.clearProperty(property);}
    }
    @Test void extractionCannotFollowAnExistingDirectorySymlink() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.getFileStore(temp).supportsFileAttributeView("posix"),"POSIX directory-link protection is not applicable on this filesystem");
        Path cache=temp.resolve("cache-link"),other=Files.createDirectory(temp.resolve("other"));Files.createSymbolicLink(cache,other);
        try(var loader=resources(new Properties(),true)){assertThrows(IOException.class,()->NativeLibraries.resolveBundled("yoga",LINUX,loader,cache));}
    }
}

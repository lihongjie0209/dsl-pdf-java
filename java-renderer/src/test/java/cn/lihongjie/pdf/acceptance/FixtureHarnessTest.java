package cn.lihongjie.pdf.acceptance;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import cn.lihongjie.pdf.PdfRenderer;

class FixtureHarnessTest {
    @TempDir Path temp;
    private static Path root(){for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent())if(Files.isRegularFile(p.resolve("settings.gradle.kts")))return p;throw new IllegalStateException("Repository missing");}
    private static Map<String,Object> fixture(String type){return Map.of("fonts",List.of(Map.of("family","Roboto","path",root().resolve("fixtures/fonts/Roboto-Regular.ttf").toString())),"pages",List.of(Map.of("width",200,"height",100,"style",Map.of("fontFamily","Roboto","fontSize",12),"children",List.of(Map.of("type",type,"id","text","text","Works")))));}
    @Test void failedCaseCannotReuseStaleOutputOrPreventSubsequentCases() throws Exception {
        Path input=Files.createDirectory(temp.resolve("input")),output=Files.createDirectory(temp.resolve("output"));var json=new ObjectMapper();
        json.writeValue(input.resolve("a.json").toFile(),fixture("text"));json.writeValue(input.resolve("b.json").toFile(),fixture("unsupported"));json.writeValue(input.resolve("c.json").toFile(),fixture("text"));
        Files.writeString(output.resolve("b.json"),"stale success");Files.writeString(output.resolve("b.pdf"),"stale PDF");
        assertThrows(IOException.class,()->FixtureRunner.main(new String[]{input.toString(),output.toString()}));
        assertTrue(Files.isRegularFile(output.resolve("a.json")));assertTrue(Files.isRegularFile(output.resolve("c.json")));
        assertFalse(Files.exists(output.resolve("b.json")));assertFalse(Files.exists(output.resolve("b.pdf")));
    }
    @Test void inputDirectoryCannotBeUsedAsOutput() throws Exception {
        Path input=Files.createDirectory(temp.resolve("input"));new ObjectMapper().writeValue(input.resolve("case.json").toFile(),fixture("text"));byte[] before=Files.readAllBytes(input.resolve("case.json"));
        assertThrows(IllegalArgumentException.class,()->FixtureRunner.main(new String[]{input.toString(),input.toString()}));assertArrayEquals(before,Files.readAllBytes(input.resolve("case.json")));
    }
    @Test void lineHeightWithoutLocalSizeMatchesPinnedOriginalPreInheritanceResolution() throws Exception {
        Path file=root().resolve("java-renderer/compatibility/fixtures/33-center-right-hard-lines.json");var input=FixtureRunner.read(file);var layout=new PdfRenderer(input.fonts()).layout(input.document());
        assertEquals(50.4f,layout.pages().getFirst().children().getFirst().height(),.001);
    }
}

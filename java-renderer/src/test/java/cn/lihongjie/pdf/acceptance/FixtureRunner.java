package cn.lihongjie.pdf.acceptance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.Color;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import cn.lihongjie.pdf.PdfRenderer;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.layout.*;
import cn.lihongjie.pdf.model.*;

/** Test-only strict adapter for the same JSON inputs consumed by the original React PDF runner. */
public final class FixtureRunner {
    private static final ObjectMapper JSON = new ObjectMapper();
    private FixtureRunner() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("FixtureRunner <fixture-directory> <output-directory>");
        Path fixtures = Path.of(args[0]).toAbsolutePath();
        Path output = Path.of(args[1]).toAbsolutePath();
        Files.createDirectories(output);
        if(Files.isSameFile(fixtures,output))throw new IllegalArgumentException("Fixture input and output directories must differ");
        List<Exception> failures=new ArrayList<>();
        try (var files = Files.list(fixtures)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String stem = file.getFileName().toString().replaceFirst("\\.json$", "");
                Files.deleteIfExists(output.resolve(stem+".pdf"));
                Files.deleteIfExists(output.resolve(file.getFileName()));
                try {
                var input = read(file);
                var renderer = new PdfRenderer(input.fonts());
                var layout = renderer.layout(input.document());
                Files.write(output.resolve(stem + ".pdf"), renderer.render(input.document()));
                JSON.writerWithDefaultPrettyPrinter().writeValue(output.resolve(file.getFileName()).toFile(), snapshot(layout));
                System.out.printf("java %s: %d page(s)%n", stem, layout.pages().size());
                } catch(Exception failure) {
                    failures.add(new IOException("Fixture failed: "+file.getFileName(),failure));
                    System.err.println("FAIL java "+file.getFileName()+": "+failure);
                }
            }
        }
        if(!failures.isEmpty()) {
            IOException failure=new IOException(failures.size()+" Java fixture(s) failed; remaining cases were still attempted");
            failures.forEach(failure::addSuppressed);throw failure;
        }
    }

    public record Input(Document document, FontRegistry fonts) { }

    public static Input read(Path file) throws IOException {
        JsonNode input = JSON.readTree(file.toFile());
        keys(input, Set.of("name", "fonts", "pages"), "fixture");
        var fonts = FontRegistry.builder();
        for (JsonNode font : input.path("fonts")) {
            keys(font, Set.of("family", "path", "weight", "italic", "sha256"), "font");
            Path source=file.getParent().resolve(font.path("path").asText()).normalize();
            if(font.has("sha256") && !sha256(Files.readAllBytes(source)).equals(font.get("sha256").asText()))
                throw new IllegalArgumentException("Font hash mismatch: "+font.path("family").asText());
            fonts.register(font.path("family").asText(), font.path("weight").asInt(400),
                font.path("italic").asBoolean(false), source);
        }
        // Box-only fixtures still use a real registry, so any future accidental text is diagnosed.
        if (input.path("fonts").isMissingNode() || input.path("fonts").isEmpty()) {
            Path root = repository(file);
            fonts.register("Roboto", root.resolve("fixtures/fonts/Roboto-Regular.ttf"));
        }
        List<Page> pages = new ArrayList<>();
        for (JsonNode page : input.path("pages")) {
            keys(page, Set.of("width", "height", "style", "children"), "page");
            Style style = style(page.path("style"), 18);
            pages.add(new Page(number(page.get("width")), number(page.get("height")), style,
                children(page.path("children"), file.getParent(), fontSize(page.path("style"), 18))));
        }
        return new Input(new Document(pages, input.path("name").asText("fixture"), null), fonts.build());
    }

    public static Map<String, Object> snapshot(LayoutDocument document) {
        List<Object> pages = new ArrayList<>();
        for (LayoutPage page : document.pages()) {
            List<Object> nodes = new ArrayList<>();
            for (LayoutBox box : page.children()) walk(box, nodes);
            pages.add(Map.of("width", page.width(), "height", page.height(), "nodes", nodes));
        }
        return Map.of("pages", pages);
    }

    private static void walk(LayoutBox box, List<Object> result) {
        if (box.source().id() != null) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", box.source().id());
            node.put("type", box.source().getClass().getSimpleName().toLowerCase(Locale.ROOT));
            node.put("x", box.x()); node.put("y", box.y());
            node.put("width", box.width()); node.put("height", box.height());
            if (box.source() instanceof Text) node.put("lines", box.lines().stream().map(line -> line.text()).toList());
            result.add(node);
        }
        for (LayoutBox child : box.children()) walk(child, result);
    }

    private static List<Node> children(JsonNode input, Path directory, float inheritedSize) throws IOException {
        List<Node> children = new ArrayList<>();
        for (JsonNode value : input) {
            keys(value, Set.of("type", "id", "style", "text", "children", "wrap", "break", "src", "widows", "orphans"), "node");
            Style style = style(value.path("style"), inheritedSize);
            String id = value.has("id") ? value.get("id").asText() : null;
            boolean wrap = value.path("wrap").asBoolean(!value.path("type").asText().equals("image"));
            boolean breakBefore = value.path("break").asBoolean(false);
            Node node = switch (value.path("type").asText()) {
                case "view" -> new View(id, style, children(value.path("children"), directory, fontSize(value.path("style"), inheritedSize)), wrap, breakBefore);
                case "text" -> Text.of(value.path("text").asText()).withId(id).withStyle(style).withWrap(wrap).withBreakBefore(breakBefore)
                    .withWidows(value.path("widows").asInt(2)).withOrphans(value.path("orphans").asInt(2));
                case "image" -> new Image(id,style,Files.readAllBytes(directory.resolve(value.path("src").asText()).normalize()),wrap,breakBefore);
                default -> throw new IllegalArgumentException("Unknown node type: " + value.path("type"));
            };
            children.add(node);
        }
        return List.copyOf(children);
    }

    private static Style style(JsonNode json, float inheritedSize) {
        var out = Style.builder();
        if (json.isMissingNode()) return out.build();
        Set<String> supported = Set.of("width", "height", "minWidth", "maxWidth", "minHeight", "maxHeight", "flexBasis", "flexGrow", "flexShrink", "gap",
            "margin", "marginTop", "marginRight", "marginBottom", "marginLeft", "padding", "paddingTop", "paddingRight", "paddingBottom", "paddingLeft",
            "borderWidth", "borderColor", "backgroundColor", "color", "flexDirection", "alignItems", "justifyContent", "fontFamily", "fontSize", "lineHeight", "fontWeight", "fontStyle", "textAlign");
        keys(json, supported, "style");
        if (json.has("width")) out.width(number(json.get("width")));
        if (json.has("height")) out.height(number(json.get("height")));
        if (json.has("minWidth")) out.minWidth(number(json.get("minWidth")));
        if (json.has("maxWidth")) out.maxWidth(number(json.get("maxWidth")));
        if (json.has("minHeight")) out.minHeight(number(json.get("minHeight")));
        if (json.has("maxHeight")) out.maxHeight(number(json.get("maxHeight")));
        if (json.has("flexBasis")) out.flexBasis(number(json.get("flexBasis")));
        if (json.has("flexGrow")) out.flexGrow(number(json.get("flexGrow")));
        if (json.has("flexShrink")) out.flexShrink(number(json.get("flexShrink")));
        if (json.has("gap")) out.gap(number(json.get("gap")));
        out.margin(insets(json, "margin")).padding(insets(json, "padding"));
        if (json.has("borderWidth")) out.borderWidth(number(json.get("borderWidth")));
        if (json.has("borderColor")) out.borderColor(color(json.get("borderColor").asText()));
        if (json.has("backgroundColor")) out.backgroundColor(color(json.get("backgroundColor").asText()));
        if (json.has("color")) out.color(color(json.get("color").asText()));
        if (json.has("flexDirection")) out.direction(switch(json.get("flexDirection").asText()) { case "row" -> Direction.ROW; case "column" -> Direction.COLUMN; default -> throw new IllegalArgumentException("Unsupported flexDirection"); });
        if (json.has("alignItems")) out.align(switch(json.get("alignItems").asText()) { case "flex-start" -> Align.START; case "center" -> Align.CENTER; case "flex-end" -> Align.END; case "stretch" -> Align.STRETCH; default -> throw new IllegalArgumentException("Unsupported alignItems"); });
        if (json.has("justifyContent")) out.justify(switch(json.get("justifyContent").asText()) { case "flex-start" -> Justify.START; case "center" -> Justify.CENTER; case "flex-end" -> Justify.END; case "space-between" -> Justify.SPACE_BETWEEN; default -> throw new IllegalArgumentException("Unsupported justifyContent"); });
        if (json.has("fontFamily")) out.fontFamily(json.get("fontFamily").asText());
        if (json.has("fontSize")) out.fontSize(number(json.get("fontSize")));
        // React PDF's lineHeight is a multiplier; the Java DSL deliberately takes points.
        // Pinned React PDF resolves this multiplier before text inheritance.
        // Without a local fontSize its stylesheet resolver uses 18pt, even if
        // the parent later supplies a different inherited font size.
        if (json.has("lineHeight")) out.lineHeight(number(json.get("lineHeight")) * fontSize(json, 18));
        if (json.has("fontWeight")) out.fontWeight(json.get("fontWeight").asInt());
        if (json.has("fontStyle")) {
            String style = json.get("fontStyle").asText();
            if (!style.equals("normal") && !style.equals("italic")) throw new IllegalArgumentException("Unsupported fontStyle");
            out.italic(style.equals("italic"));
        }
        if (json.has("textAlign")) out.textAlign(TextAlign.valueOf(json.get("textAlign").asText().toUpperCase(Locale.ROOT)));
        return out.build();
    }

    private static Insets insets(JsonNode object, String prefix) {
        float all = object.has(prefix) ? number(object.get(prefix)) : 0;
        return new Insets(edge(object,prefix+"Top",all),edge(object,prefix+"Right",all),edge(object,prefix+"Bottom",all),edge(object,prefix+"Left",all));
    }
    private static float edge(JsonNode object, String key, float fallback) { return object.has(key) ? number(object.get(key)) : fallback; }
    private static float fontSize(JsonNode style, float inherited) { return style.has("fontSize") ? number(style.get("fontSize")) : inherited; }
    private static float number(JsonNode node) { if (node == null || !node.isNumber()) throw new IllegalArgumentException("Fixture dimensions must be numeric points"); return node.floatValue(); }
    private static Color color(String value) { return switch(value) { case "black" -> Color.BLACK; case "white" -> Color.WHITE; case "red" -> Color.RED; case "blue" -> Color.BLUE; default -> Color.decode(value); }; }
    private static void keys(JsonNode object, Set<String> allowed, String context) { object.fieldNames().forEachRemaining(key -> { if (!allowed.contains(key)) throw new IllegalArgumentException("Unsupported " + context + " property: " + key); }); }
    private static Path repository(Path start) { for (Path p=start.toAbsolutePath();p!=null;p=p.getParent()) if (Files.isRegularFile(p.resolve("fixtures/fonts/Roboto-Regular.ttf"))) return p; throw new IllegalStateException("Repository font fixture not found"); }
    private static String sha256(byte[] input) { try {return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(input));}catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);} }
}

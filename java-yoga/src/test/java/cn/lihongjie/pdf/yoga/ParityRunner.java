package cn.lihongjie.pdf.yoga;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Runs exactly the JSON input used by the official yoga-layout WASM reference. */
public final class ParityRunner {
    private static final ObjectMapper JSON = new ObjectMapper();
    private ParityRunner() { }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Usage: ParityRunner <fixtures-directory> <output-directory>");
        Path input = Path.of(args[0]);
        Path output = Path.of(args[1]);
        Files.createDirectories(output);
        try (var files = Files.list(input)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonNode fixture = JSON.readTree(file.toFile());
                try (var config = new YogaConfig()) {
                    JsonNode options = fixture.path("config");
                    if (options.has("pointScaleFactor")) config.setPointScaleFactor(number(options.get("pointScaleFactor")));
                    if (options.has("useWebDefaults")) config.setUseWebDefaults(options.get("useWebDefaults").asBoolean());
                    try (var root = create(fixture.path("root"), config)) {
                        root.calculateLayout(number(fixture.get("width")), number(fixture.get("height")),
                            YogaDirection.valueOf(fixture.path("direction").asText("LTR")));
                        List<Map<String,Object>> nodes = new ArrayList<>();
                        snapshot(root, fixture.path("root"), nodes);
                        JSON.writerWithDefaultPrettyPrinter().writeValue(output.resolve(file.getFileName()).toFile(), Map.of("nodes",nodes));
                        System.out.println("java " + file.getFileName() + ": " + nodes.size() + " node(s)");
                    }
                }
            }
        }
    }

    private static YogaNode create(JsonNode spec, YogaConfig config) {
        YogaNode node = new YogaNode(config);
        try {
            spec.path("style").fields().forEachRemaining(entry -> style(node, entry.getKey(), entry.getValue()));
            if (spec.has("measure")) {
                float width = number(spec.path("measure").get("width"));
                float height = number(spec.path("measure").get("height"));
                node.setMeasureFunction((w, wm, h, hm) -> new YogaSize(measured(width,w,wm), measured(height,h,hm)));
            }
            int index=0;
            for (JsonNode child : spec.path("children")) {
                YogaNode childNode = create(child, config);
                try { node.insertChild(childNode, index++); }
                catch (RuntimeException | Error failure) { childNode.close(); throw failure; }
            }
            return node;
        } catch (RuntimeException | Error failure) { node.close(); throw failure; }
    }

    private static float measured(float size,float constraint,YogaMeasureMode mode) {
        return switch(mode) { case EXACTLY -> constraint; case AT_MOST -> Math.min(size,constraint); default -> size; };
    }

    private static String enumName(String value) {
        return value.replaceAll("([a-z])([A-Z])", "$1_$2").replace('-', '_').toUpperCase(Locale.ROOT);
    }

    private static void style(YogaNode node, String name, JsonNode value) {
        switch (name) {
            case "flexDirection" -> node.setFlexDirection(YogaFlexDirection.valueOf(enumName(value.asText())));
            case "justifyContent" -> node.setJustifyContent(YogaJustify.valueOf(enumName(value.asText())));
            case "alignItems" -> node.setAlignItems(YogaAlign.valueOf(enumName(value.asText())));
            case "alignSelf" -> node.setAlignSelf(YogaAlign.valueOf(enumName(value.asText())));
            case "alignContent" -> node.setAlignContent(YogaAlign.valueOf(enumName(value.asText())));
            case "flexWrap" -> node.setWrap(YogaWrap.valueOf(enumName(value.asText())));
            case "positionType" -> node.setPositionType(YogaPositionType.valueOf(enumName(value.asText())));
            case "display" -> node.setDisplay(YogaDisplay.valueOf(enumName(value.asText())));
            case "overflow" -> node.setOverflow(YogaOverflow.valueOf(enumName(value.asText())));
            case "direction" -> node.setDirection(YogaDirection.valueOf(enumName(value.asText())));
            case "gap", "rowGap", "columnGap" -> node.setGap(name.equals("rowGap") ? YogaGutter.ROW : name.equals("columnGap") ? YogaGutter.COLUMN : YogaGutter.ALL, number(value));
            case "flexGrow" -> node.setFlexGrow(number(value));
            case "flexShrink" -> node.setFlexShrink(number(value));
            case "aspectRatio" -> node.setAspectRatio(number(value));
            case "flex" -> node.setFlex(number(value));
            default -> dimensionOrEdge(node, name, value);
        }
    }

    private static void dimensionOrEdge(YogaNode node, String name, JsonNode value) {
        boolean percent = value.isTextual() && value.asText().endsWith("%");
        boolean auto = value.isTextual() && value.asText().equals("auto");
        float amount = percent ? Float.parseFloat(value.asText().substring(0,value.asText().length()-1)) : auto ? Float.NaN : number(value);
        switch(name) {
            case "width" -> { if(auto) node.setWidthAuto(); else if(percent) node.setWidthPercent(amount); else node.setWidth(amount); }
            case "height" -> { if(auto) node.setHeightAuto(); else if(percent) node.setHeightPercent(amount); else node.setHeight(amount); }
            case "minWidth" -> { if(percent) node.setMinWidthPercent(amount); else node.setMinWidth(amount); }
            case "maxWidth" -> { if(percent) node.setMaxWidthPercent(amount); else node.setMaxWidth(amount); }
            case "minHeight" -> { if(percent) node.setMinHeightPercent(amount); else node.setMinHeight(amount); }
            case "maxHeight" -> { if(percent) node.setMaxHeightPercent(amount); else node.setMaxHeight(amount); }
            case "flexBasis" -> { if(auto) node.setFlexBasisAuto(); else if(percent) node.setFlexBasisPercent(amount); else node.setFlexBasis(amount); }
            default -> {
                java.util.regex.Matcher edge = java.util.regex.Pattern.compile("^(margin|padding|border|position)(Left|Top|Right|Bottom|Start|End|Horizontal|Vertical)?$").matcher(name);
                if (!edge.matches()) throw new IllegalArgumentException("Unsupported fixture style: " + name);
                YogaEdge side = edge.group(2)==null ? YogaEdge.ALL : YogaEdge.valueOf(enumName(edge.group(2)));
                switch(edge.group(1)) {
                    case "margin" -> { if(auto) node.setMarginAuto(side); else if(percent) node.setMarginPercent(side,amount); else node.setMargin(side,amount); }
                    case "padding" -> { if(percent) node.setPaddingPercent(side,amount); else node.setPadding(side,amount); }
                    case "border" -> node.setBorder(side,amount);
                    case "position" -> { if(percent) node.setPositionPercent(side,amount); else node.setPosition(side,amount); }
                    default -> throw new AssertionError();
                }
            }
        }
    }

    private static float number(JsonNode node) {
        if(node==null || !node.isNumber()) throw new IllegalArgumentException("Expected numeric fixture value: " + node);
        return node.floatValue();
    }

    private static void snapshot(YogaNode node, JsonNode spec, List<Map<String,Object>> out) {
        Map<String,Object> item = new LinkedHashMap<>();
        item.put("id",spec.path("id").asText());
        item.put("left",node.getLayoutLeft()); item.put("top",node.getLayoutTop());
        item.put("width",node.getLayoutWidth()); item.put("height",node.getLayoutHeight());
        out.add(item);
        int index=0;
        for(JsonNode child : spec.path("children")) snapshot(node.getChild(index++),child,out);
    }
}

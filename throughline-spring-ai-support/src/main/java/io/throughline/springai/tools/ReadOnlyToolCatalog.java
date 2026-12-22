package io.throughline.springai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.TemplateCatalog;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.ReviewFinding;
import io.throughline.artifact.TemplateVersion;
import io.throughline.springai.knowledge.KnowledgeClassification;
import io.throughline.springai.knowledge.KnowledgeReference;
import io.throughline.springai.knowledge.KnowledgeRetrievalException;
import io.throughline.springai.knowledge.KnowledgeRetrievalService;
import io.throughline.springai.knowledge.KnowledgeSearchRequest;
import io.throughline.template.MarkdownDocument;
import io.throughline.template.ParsedSection;
import io.throughline.workflow.ActorRole;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 只读工具白名单目录（技术方案 §10.3）。
 *
 * <p>只定义按版本读取需求基线、模板、PRD 章节与覆盖关系、评审问题状态与已批准知识检索的只读工具。
 * 冻结基线、写 PRD、关闭评审问题、批准范围新增与接受风险不在目录中，普通 Agent 无法通过工具触发；
 * 这些动作只能由用户命令与领域用例完成。
 */
public final class ReadOnlyToolCatalog {

    public static final String GET_REQUIREMENT_BASELINE = "get_requirement_baseline";
    public static final String GET_PRD_TEMPLATE = "get_prd_template";
    public static final String GET_PRD_SECTIONS = "get_prd_sections";
    public static final String GET_FINDING_STATUS = "get_finding_status";
    public static final String SEARCH_APPROVED_KNOWLEDGE = "search_approved_knowledge";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Map<String, ToolDefinition> definitions;

    public ReadOnlyToolCatalog(
            ProjectStatePort state, TemplateCatalog templates, KnowledgeRetrievalService retrieval) {
        this(definitionsFor(state, templates, retrieval));
    }

    /** 以显式白名单构造目录：同一工具名重复注册直接拒绝。 */
    ReadOnlyToolCatalog(List<ToolDefinition> toolDefinitions) {
        Objects.requireNonNull(toolDefinitions, "toolDefinitions");
        Map<String, ToolDefinition> map = new LinkedHashMap<>();
        for (ToolDefinition definition : toolDefinitions) {
            Objects.requireNonNull(definition, "definition");
            if (map.putIfAbsent(definition.name(), definition) != null) {
                throw new IllegalStateException("重复注册工具：" + definition.name());
            }
        }
        this.definitions = java.util.Collections.unmodifiableMap(map);
    }

    private static List<ToolDefinition> definitionsFor(
            ProjectStatePort state, TemplateCatalog templates, KnowledgeRetrievalService retrieval) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(templates, "templates");
        List<ToolDefinition> definitions = new ArrayList<>();
        definitions.add(baselineDefinition(state));
        definitions.add(templateDefinition(templates));
        definitions.add(sectionsDefinition(state));
        definitions.add(findingDefinition(state));
        if (retrieval != null) {
            definitions.add(knowledgeDefinition(retrieval));
        }
        return definitions;
    }

    /** 白名单内工具定义（顺序稳定）。 */
    public List<ToolDefinition> definitions() {
        return List.copyOf(definitions.values());
    }

    public Optional<ToolDefinition> find(String name) {
        return Optional.ofNullable(definitions.get(name));
    }

    // ---- 1. 需求基线 ----

    private static ToolDefinition baselineDefinition(ProjectStatePort state) {
        ObjectNode schema = objectSchema();
        addProperty(schema, "version", stringProp("^REQ-v[0-9]+\\.[0-9]+$", 0));
        return new ToolDefinition(
                GET_REQUIREMENT_BASELINE,
                "按版本获取需求基线；未指定版本时返回最新已冻结基线。",
                schema,
                (context, arguments) -> {
                    String versionText = optionalText(arguments, "version");
                    List<RequirementBaseline> baselines = state.baselines(context.projectId());
                    RequirementBaseline baseline;
                    if (versionText != null) {
                        ArtifactVersion version = parseVersion(versionText, ArtifactType.REQUIREMENT_BASELINE);
                        baseline = baselines.stream()
                                .filter(candidate -> candidate.version().equals(version))
                                .findFirst()
                                .orElseThrow(() -> new ToolException("NOT_FOUND", "需求基线不存在：" + version));
                    } else {
                        baseline = baselines.stream()
                                .filter(candidate -> candidate.status() == RequirementBaseline.Status.FROZEN)
                                .max(Comparator.comparing(RequirementBaseline::version))
                                .orElseThrow(() -> new ToolException("NOT_FOUND", "没有已冻结的需求基线"));
                    }
                    ObjectNode result = MAPPER.createObjectNode();
                    result.put("projectId", context.projectId());
                    result.put("version", baseline.version().toString());
                    result.put("status", baseline.status().name());
                    result.put("sha256", baseline.sha256().hex());
                    ArrayNode items = result.putArray("items");
                    for (RequirementItem item : baseline.items()) {
                        ObjectNode node = items.addObject();
                        node.put("itemId", item.itemId());
                        node.put("kind", item.kind().name());
                        node.put("source", item.source().name());
                        node.put("statement", item.statement());
                        node.put("openQuestion", item.openQuestion());
                        node.put("blocksFreeze", item.blocksFreeze());
                        if (item.acceptance() == null) {
                            node.putNull("acceptance");
                        } else {
                            ObjectNode acceptance = node.putObject("acceptance");
                            acceptance.put("description", item.acceptance().description());
                            acceptance.put("verifiable", item.acceptance().verifiable());
                            acceptance.put("toBeRefined", item.acceptance().toBeRefined());
                        }
                    }
                    return result;
                });
    }

    // ---- 2. 模板 ----

    private static ToolDefinition templateDefinition(TemplateCatalog templates) {
        ObjectNode schema = objectSchema();
        addProperty(schema, "templateVersion", stringProp("^TPL-v[0-9]+\\.[0-9]+$", 1));
        require(schema, "templateVersion");
        return new ToolDefinition(
                GET_PRD_TEMPLATE,
                "按版本获取标准 PRD 模板骨架、章节规则与写作规范；模板不经过知识检索。",
                schema,
                (context, arguments) -> {
                    String version = requiredText(arguments, "templateVersion");
                    TemplateVersion template = templates.find(version)
                            .orElseThrow(() -> new ToolException("NOT_FOUND", "模板版本不存在：" + version));
                    ObjectNode result = MAPPER.createObjectNode();
                    result.put("templateId", template.templateId());
                    result.put("version", template.version());
                    result.put("sha256", template.sha256().hex());
                    result.put("skeleton", template.skeleton());
                    result.put("writingGuide", template.writingGuide());
                    ArrayNode sections = result.putArray("sections");
                    template.orderedSections().forEach(rule -> {
                        ObjectNode section = sections.addObject();
                        section.put("sectionKey", rule.sectionKey());
                        section.put("title", rule.title());
                        section.put("requirement", rule.requirement().name());
                        section.put("order", rule.order());
                        if (rule.condition() == null) {
                            section.putNull("condition");
                        } else {
                            section.put("condition", rule.condition());
                        }
                        ArrayNode fields = section.putArray("requiredFields");
                        rule.requiredFields().forEach(fields::add);
                    });
                    ArrayNode rules = result.putArray("validationRules");
                    template.validationRules().forEach(rules::add);
                    return result;
                });
    }

    // ---- 3. PRD 章节与覆盖关系 ----

    private static ToolDefinition sectionsDefinition(ProjectStatePort state) {
        ObjectNode schema = objectSchema();
        addProperty(schema, "prdVersion", stringProp("^PRD-v[0-9]+\\.[0-9]+$", 1));
        ObjectNode sectionKeysProp = MAPPER.createObjectNode();
        sectionKeysProp.put("type", "array");
        sectionKeysProp.put("minItems", 1);
        sectionKeysProp.set("items", stringProp("^[a-z][a-z0-9_]*$", 1));
        addProperty(schema, "sectionKeys", sectionKeysProp);
        require(schema, "prdVersion");
        return new ToolDefinition(
                GET_PRD_SECTIONS,
                "读取指定版本 PRD 的章节内容与需求覆盖关系；可用 sectionKeys 过滤章节。",
                schema,
                (context, arguments) -> {
                    ArtifactVersion prdVersion =
                            parseVersion(requiredText(arguments, "prdVersion"), ArtifactType.PRD);
                    ArtifactRevision revision = state.revisions(context.projectId(), ArtifactType.PRD).stream()
                            .filter(candidate -> candidate.version().equals(prdVersion))
                            .findFirst()
                            .orElseThrow(() -> new ToolException("NOT_FOUND", "PRD 版本不存在：" + prdVersion));
                    List<String> requestedKeys = optionalTextArray(arguments, "sectionKeys");
                    MarkdownDocument document = MarkdownDocument.parse(revision.content());
                    List<ParsedSection> topLevel = document.topLevelSections();
                    Map<String, ParsedSection> byKey = new TreeMap<>();
                    for (ParsedSection section : topLevel) {
                        byKey.put(section.key() == null ? section.title() : section.key(), section);
                    }
                    if (requestedKeys != null) {
                        for (String key : requestedKeys) {
                            if (!byKey.containsKey(key)) {
                                throw new ToolException("INVALID_ARGUMENTS", "PRD " + prdVersion + " 不包含章节：" + key);
                            }
                        }
                    }
                    ObjectNode result = MAPPER.createObjectNode();
                    result.put("projectId", context.projectId());
                    result.put("prdVersion", prdVersion.toString());
                    result.put("sha256", revision.sha256().hex());
                    ArrayNode sections = result.putArray("sections");
                    for (Map.Entry<String, ParsedSection> entry : byKey.entrySet()) {
                        if (requestedKeys != null && !requestedKeys.contains(entry.getKey())) {
                            continue;
                        }
                        ObjectNode section = sections.addObject();
                        section.put("sectionKey", entry.getKey());
                        section.put("title", entry.getValue().title());
                        section.put("body", entry.getValue().body());
                    }
                    ObjectNode coverageNode = result.putObject("coverage");
                    PrdCoverage coverage = state.coverage(context.projectId(), prdVersion).orElse(null);
                    if (coverage != null) {
                        Map<String, java.util.Set<String>> sorted = new TreeMap<>();
                        coverage.sectionsByRequirement().forEach((requirementId, sectionKeys) ->
                                sorted.put(requirementId, new TreeSet<>(sectionKeys)));
                        sorted.forEach((requirementId, sectionKeys) -> {
                            ArrayNode array = coverageNode.putArray(requirementId);
                            sectionKeys.forEach(array::add);
                        });
                    }
                    return result;
                });
    }

    // ---- 4. 评审问题状态 ----

    private static ToolDefinition findingDefinition(ProjectStatePort state) {
        ObjectNode schema = objectSchema();
        addProperty(schema, "findingId", stringProp("^[A-Za-z0-9_-]{1,60}$", 1));
        addProperty(schema, "prdVersion", stringProp("^PRD-v[0-9]+\\.[0-9]+$", 0));
        require(schema, "findingId");
        return new ToolDefinition(
                GET_FINDING_STATUS,
                "查询某条评审问题的处理状态与结论；可指定 PRD 版本。",
                schema,
                (context, arguments) -> {
                    String findingId = requiredText(arguments, "findingId");
                    String prdVersionText = optionalText(arguments, "prdVersion");
                    List<ArtifactVersion> versions = new ArrayList<>();
                    if (prdVersionText != null) {
                        versions.add(parseVersion(prdVersionText, ArtifactType.PRD));
                    } else {
                        state.revisions(context.projectId(), ArtifactType.PRD).stream()
                                .map(ArtifactRevision::version)
                                .distinct()
                                .forEach(versions::add);
                    }
                    ObjectNode result = MAPPER.createObjectNode();
                    result.put("projectId", context.projectId());
                    result.put("findingId", findingId);
                    ArrayNode findings = result.putArray("findings");
                    for (ArtifactVersion prdVersion : versions) {
                        for (ReviewFinding finding : state.findings(context.projectId(), prdVersion)) {
                            if (!finding.findingId().equals(findingId)) {
                                continue;
                            }
                            ObjectNode node = findings.addObject();
                            node.put("prdVersion", prdVersion.toString());
                            node.put("findingId", finding.findingId());
                            node.put("type", finding.type().name());
                            node.put("severity", finding.severity().name());
                            node.put("status", finding.status().name());
                            node.put("description", finding.description());
                            putNullable(node, "prdEvidence", finding.prdEvidence());
                            putNullable(node, "suggestion", finding.suggestion());
                            putNullable(node, "resolution", finding.resolution());
                            ArrayNode related = node.putArray("relatedRequirementIds");
                            new TreeSet<>(finding.relatedRequirementIds()).forEach(related::add);
                        }
                    }
                    return result;
                });
    }

    // ---- 5. 已批准知识检索 ----

    private static ToolDefinition knowledgeDefinition(KnowledgeRetrievalService retrieval) {
        ObjectNode schema = objectSchema();
        addProperty(schema, "query", stringProp(null, 2));
        ObjectNode topKProp = MAPPER.createObjectNode();
        topKProp.put("type", "integer");
        addProperty(schema, "topK", topKProp);
        require(schema, "query");
        return new ToolDefinition(
                SEARCH_APPROVED_KNOWLEDGE,
                "检索已批准的产品规范、历史案例与业务制度；结果仅作参考并带来源与引用编号。",
                schema,
                (context, arguments) -> {
                    String query = requiredText(arguments, "query");
                    int topK = optionalInt(arguments, "topK", 5);
                    if (topK < 1 || topK > 10) {
                        throw new ToolException("INVALID_ARGUMENTS", "topK 必须在 1 到 10 之间");
                    }
                    KnowledgeClassification clearance = KnowledgeClassification.INTERNAL;
                    List<KnowledgeReference> references;
                    try {
                        references = retrieval.search(
                                new KnowledgeSearchRequest(context.projectId(), clearance, query, topK));
                    } catch (KnowledgeRetrievalException e) {
                        throw new ToolException("RAG_UNAVAILABLE", "知识检索暂不可用");
                    }
                    ObjectNode result = MAPPER.createObjectNode();
                    result.put("query", query);
                    result.put("note", "参考知识仅作辅助，不替代冻结需求、指定模板、当前 PRD 与已批准决策。");
                    ArrayNode array = result.putArray("references");
                    for (KnowledgeReference reference : references) {
                        ObjectNode node = array.addObject();
                        node.put("citationId", reference.citationId());
                        node.put("documentId", reference.documentId());
                        node.put("title", reference.title());
                        node.put("source", reference.source());
                        node.put("docType", reference.docType());
                        node.put("docVersion", reference.documentVersion());
                        node.put("classification", reference.classification().name());
                        node.put("charStart", reference.charStart());
                        node.put("charEnd", reference.charEnd());
                        node.put("score", reference.score());
                        node.put("content", reference.content());
                    }
                    return result;
                });
    }

    // ---- schema & argument helpers ----

    private static ObjectNode objectSchema() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.set("properties", MAPPER.createObjectNode());
        return schema;
    }

    private static void addProperty(ObjectNode schema, String name, ObjectNode property) {
        ((ObjectNode) schema.get("properties")).set(name, property);
    }

    private static void require(ObjectNode schema, String... names) {
        ArrayNode required = schema.putArray("required");
        for (String name : names) {
            required.add(name);
        }
    }

    private static ObjectNode stringProp(String pattern, int minLength) {
        ObjectNode property = MAPPER.createObjectNode();
        property.put("type", "string");
        if (pattern != null) {
            property.put("pattern", pattern);
        }
        if (minLength > 0) {
            property.put("minLength", minLength);
        }
        return property;
    }

    private static String requiredText(JsonNode arguments, String name) {
        JsonNode value = arguments == null ? null : arguments.get(name);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new ToolException("INVALID_ARGUMENTS", "参数 " + name + " 必须是非空字符串");
        }
        return value.asText();
    }

    private static String optionalText(JsonNode arguments, String name) {
        JsonNode value = arguments == null ? null : arguments.get(name);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual() || value.asText().isBlank()) {
            throw new ToolException("INVALID_ARGUMENTS", "参数 " + name + " 必须是非空字符串");
        }
        return value.asText();
    }

    private static List<String> optionalTextArray(JsonNode arguments, String name) {
        JsonNode value = arguments == null ? null : arguments.get(name);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isArray() || value.isEmpty()) {
            throw new ToolException("INVALID_ARGUMENTS", "参数 " + name + " 必须是非空字符串数组");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : value) {
            if (!item.isTextual() || item.asText().isBlank()) {
                throw new ToolException("INVALID_ARGUMENTS", "参数 " + name + " 必须是非空字符串数组");
            }
            values.add(item.asText());
        }
        return List.copyOf(values);
    }

    private static int optionalInt(JsonNode arguments, String name, int defaultValue) {
        JsonNode value = arguments == null ? null : arguments.get(name);
        if (value == null || value.isNull()) {
            return defaultValue;
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new ToolException("INVALID_ARGUMENTS", "参数 " + name + " 必须是整数");
        }
        return value.intValue();
    }

    private static ArtifactVersion parseVersion(String text, ArtifactType expectedType) {
        try {
            ArtifactVersion version = ArtifactVersion.parse(text);
            if (version.type() != expectedType) {
                throw new ToolException("INVALID_ARGUMENTS", "版本 " + text + " 不属于 " + expectedType);
            }
            return version;
        } catch (IllegalArgumentException e) {
            throw new ToolException("INVALID_ARGUMENTS", "版本格式非法：" + text);
        }
    }

    private static void putNullable(ObjectNode node, String field, String value) {
        if (value == null) {
            node.putNull(field);
        } else {
            node.put(field, value);
        }
    }
}

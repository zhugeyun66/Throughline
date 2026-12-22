package io.throughline.application.contract;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * JSON Schema 子集校验器：确定性程序检查，不调用任何模型。
 *
 * <p>支持的关键字：{@code type}（含类型数组）、{@code required}、{@code properties}、
 * {@code additionalProperties: false}、{@code items}、{@code enum}、{@code minItems}、
 * {@code minLength}、{@code pattern}。子集之外的 Schema 关键字一律忽略，
 * 契约需要更强约束时应在 {@link ContractValidator} 的语义校验中补充。
 *
 * <p>校验只判断结构与取值范围，不判断内容质量。
 */
public final class JsonSchemaValidator {

    /** 校验实例；返回全部问题（可能为空）。 */
    public List<ContractViolation> validate(JsonNode schema, JsonNode instance) {
        List<ContractViolation> violations = new ArrayList<>();
        validateNode(schema, instance, "$", violations);
        return List.copyOf(violations);
    }

    private void validateNode(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        if (schema == null || !schema.isObject()) {
            return;
        }
        checkType(schema, instance, pointer, out);
        checkEnum(schema, instance, pointer, out);

        if (instance.isObject()) {
            checkRequired(schema, instance, pointer, out);
            checkProperties(schema, instance, pointer, out);
            checkAdditionalProperties(schema, instance, pointer, out);
        } else if (instance.isArray()) {
            checkItems(schema, instance, pointer, out);
        } else if (instance.isTextual()) {
            checkString(schema, instance, pointer, out);
        }
    }

    private void checkType(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        JsonNode type = schema.get("type");
        if (type == null) {
            return;
        }
        List<String> allowed = new ArrayList<>();
        if (type.isTextual()) {
            allowed.add(type.asText());
        } else if (type.isArray()) {
            type.forEach(node -> allowed.add(node.asText()));
        }
        if (allowed.isEmpty()) {
            return;
        }
        boolean matches = allowed.stream().anyMatch(name -> matchesType(name, instance));
        if (!matches) {
            out.add(ContractViolation.of(
                    pointer, "TYPE_MISMATCH", "期望类型 " + allowed + "，实际为 " + typeNameOf(instance)));
        }
    }

    private void checkEnum(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        JsonNode enumNode = schema.get("enum");
        if (enumNode == null || !enumNode.isArray()) {
            return;
        }
        for (JsonNode candidate : enumNode) {
            if (candidate.equals(instance)) {
                return;
            }
        }
        out.add(ContractViolation.of(pointer, "ENUM_MISMATCH", "取值不在允许集合 " + enumNode + " 内"));
    }

    private void checkRequired(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        JsonNode required = schema.get("required");
        if (required == null || !required.isArray()) {
            return;
        }
        for (JsonNode field : required) {
            String name = field.asText();
            if (!instance.has(name)) {
                out.add(ContractViolation.of(pointer + "." + name, "REQUIRED_FIELD_MISSING", "缺少必填字段 " + name));
            }
        }
    }

    private void checkProperties(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        JsonNode properties = schema.get("properties");
        if (properties == null || !properties.isObject()) {
            return;
        }
        for (Map.Entry<String, JsonNode> entry : properties.properties()) {
            JsonNode value = instance.get(entry.getKey());
            if (value != null) {
                validateNode(entry.getValue(), value, pointer + "." + entry.getKey(), out);
            }
        }
    }

    private void checkAdditionalProperties(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        JsonNode additional = schema.get("additionalProperties");
        if (additional == null || !additional.isBoolean() || additional.asBoolean()) {
            return;
        }
        JsonNode properties = schema.get("properties");
        for (Map.Entry<String, JsonNode> entry : instance.properties()) {
            String name = entry.getKey();
            if (properties == null || !properties.has(name)) {
                out.add(ContractViolation.of(pointer + "." + name, "UNKNOWN_FIELD", "契约不包含字段 " + name));
            }
        }
    }

    private void checkItems(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        JsonNode minItems = schema.get("minItems");
        if (minItems != null && minItems.isInt() && instance.size() < minItems.asInt()) {
            out.add(ContractViolation.of(pointer, "MIN_ITEMS", "至少需要 " + minItems.asInt() + " 个元素"));
        }
        JsonNode items = schema.get("items");
        if (items == null || !items.isObject()) {
            return;
        }
        for (int index = 0; index < instance.size(); index++) {
            validateNode(items, instance.get(index), pointer + "[" + index + "]", out);
        }
    }

    private void checkString(JsonNode schema, JsonNode instance, String pointer, List<ContractViolation> out) {
        JsonNode minLength = schema.get("minLength");
        if (minLength != null && minLength.isInt() && instance.asText().length() < minLength.asInt()) {
            out.add(ContractViolation.of(pointer, "MIN_LENGTH", "字符串长度至少为 " + minLength.asInt()));
        }
        JsonNode pattern = schema.get("pattern");
        if (pattern != null && pattern.isTextual()) {
            try {
                if (!Pattern.compile(pattern.asText()).matcher(instance.asText()).find()) {
                    out.add(ContractViolation.of(pointer, "PATTERN_MISMATCH", "取值不匹配格式 " + pattern.asText()));
                }
            } catch (PatternSyntaxException e) {
                out.add(ContractViolation.of(pointer, "SCHEMA_PATTERN_INVALID", "Schema 中的 pattern 无法编译"));
            }
        }
    }

    private static boolean matchesType(String name, JsonNode instance) {
        return switch (name) {
            case "object" -> instance.isObject();
            case "array" -> instance.isArray();
            case "string" -> instance.isTextual();
            case "boolean" -> instance.isBoolean();
            case "integer" -> instance.isIntegralNumber();
            case "number" -> instance.isNumber();
            case "null" -> instance.isNull();
            default -> true;
        };
    }

    private static String typeNameOf(JsonNode instance) {
        if (instance.isNull()) {
            return "null";
        }
        if (instance.isObject()) {
            return "object";
        }
        if (instance.isArray()) {
            return "array";
        }
        if (instance.isBoolean()) {
            return "boolean";
        }
        if (instance.isIntegralNumber()) {
            return "integer";
        }
        if (instance.isNumber()) {
            return "number";
        }
        return instance.isTextual() ? "string" : "unknown";
    }
}

package io.throughline.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.throughline.application.support.Json;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * JSON Schema 子集校验器：确定性结构检查，不调用任何模型。
 */
class JsonSchemaValidatorTest {

    private final JsonSchemaValidator validator = new JsonSchemaValidator();

    @Test
    void reportsTypeRequiredUnknownEnumAndRangeProblems() {
        JsonNode schema = read("""
                {
                  "type": "object",
                  "additionalProperties": false,
                  "required": ["id", "name", "tags"],
                  "properties": {
                    "id": { "type": "string" },
                    "name": { "type": "string", "minLength": 3, "pattern": "^[A-Z]" },
                    "count": { "type": "integer" },
                    "ratio": { "type": "number" },
                    "flag": { "type": "boolean" },
                    "level": { "type": "string", "enum": ["LOW", "HIGH"] },
                    "tags": { "type": "array", "minItems": 1, "items": { "type": "string" } },
                    "note": { "type": ["string", "null"] }
                  }
                }
                """);
        JsonNode instance = read("""
                {
                  "name": "ab",
                  "count": "1",
                  "ratio": 1.5,
                  "flag": true,
                  "level": "MID",
                  "tags": [],
                  "note": null,
                  "unexpected": 1
                }
                """);

        List<ContractViolation> violations = validator.validate(schema, instance);

        assertThat(violations).extracting(ContractViolation::code)
                .contains("REQUIRED_FIELD_MISSING", "TYPE_MISMATCH", "MIN_LENGTH", "PATTERN_MISMATCH",
                        "ENUM_MISMATCH", "MIN_ITEMS", "UNKNOWN_FIELD");
        assertThat(violations).extracting(ContractViolation::pointer)
                .contains("$.id", "$.tags", "$.name", "$.count", "$.level", "$.unexpected");
    }

    @Test
    void acceptsValidInstanceAndNullAlternative() {
        JsonNode schema = read("""
                {
                  "type": "object",
                  "required": ["name"],
                  "properties": {
                    "name": { "type": "string" },
                    "note": { "type": ["string", "null"] }
                  }
                }
                """);

        assertThat(validator.validate(schema, read("{\"name\":\"ok\",\"note\":null}"))).isEmpty();
        assertThat(validator.validate(schema, read("{\"name\":\"ok\",\"note\":\"备注\"}"))).isEmpty();
    }

    @Test
    void validatesNestedArrayItems() {
        JsonNode schema = read("""
                {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "required": ["id"],
                    "properties": { "id": { "type": "string" } }
                  }
                }
                """);

        List<ContractViolation> violations = validator.validate(schema, read("[{\"id\":\"a\"},{\"id\":1}]"));

        assertThat(violations).singleElement().satisfies(violation -> {
            assertThat(violation.pointer()).isEqualTo("$[1].id");
            assertThat(violation.code()).isEqualTo("TYPE_MISMATCH");
        });
    }

    @Test
    void ignoresUnknownKeywordsAndBrokenPatterns() {
        JsonNode schema = read("""
                {
                  "type": "string",
                  "title": "忽略的关键字",
                  "pattern": "(["
                }
                """);

        List<ContractViolation> violations = validator.validate(schema, read("\"值\""));

        assertThat(violations).singleElement()
                .satisfies(violation -> assertThat(violation.code()).isEqualTo("SCHEMA_PATTERN_INVALID"));
        assertThat(validator.validate(read("{}"), read("{}"))).isEmpty();
    }

    private static JsonNode read(String json) {
        try {
            return Json.mapper().readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

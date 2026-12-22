package com.nure.rehabequipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.dialect.Dialects;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiContractTests extends PostgresSupport {
    private static final String DOCUMENT = "https://rehab.test/openapi.json";
    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";
    private static final Path BASELINE = Path.of("docs", "openapi.yaml");

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;

    @Test
    void exportAndVerify() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));
        var login =
                mvc.perform(
                                post("/api/v1/auth/tokens")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                json.writeValueAsBytes(
                                                        Map.of(
                                                                "username",
                                                                "integration-admin",
                                                                "password",
                                                                bootstrapPassword))))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        String bearer =
                "Bearer "
                        + json.readTree(login.getContentAsByteArray())
                                .get("accessToken")
                                .asString();
        var api =
                mvc.perform(get("/v3/api-docs").header("Authorization", bearer))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        var yaml =
                mvc.perform(get("/v3/api-docs.yaml").header("Authorization", bearer))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        mvc.perform(get("/swagger-ui/index.html").header("Authorization", bearer))
                .andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        var spec = json.readTree(api.getContentAsByteArray());
        assertThat(spec.get("openapi").asString()).startsWith("3.0.");
        assertThat(spec.get("components").get("schemas").get("EventSubmit").get("oneOf").size())
                .isEqualTo(4);
        assertThat(
                        spec.get("components")
                                .get("schemas")
                                .get("CorrectionCreate")
                                .get("oneOf")
                                .size())
                .isGreaterThan(10);
        var registry =
                SchemaRegistry.withDialect(
                        Dialects.getOpenApi30(),
                        builder -> builder.schemas(Map.of(DOCUMENT, spec.toString())));
        var ids = new HashSet<String>();
        for (var path : spec.get("paths").properties()) {
            for (var operation : path.getValue().properties()) {
                var op = operation.getValue();
                String opId = op.get("operationId").asString();
                assertThat(ids.add(opId)).as(opId).isTrue();
                assertThat(op.get("description").asString()).isNotBlank();
                assertThat(op.get("x-curl").asString()).startsWith("curl ");
                assertThat(op.get("x-required-access").asString()).isNotBlank();
                String base = "/paths/" + pointer(path.getKey()) + "/" + operation.getKey();
                verifyExample(
                        registry,
                        op.at("/requestBody/content/" + pointer(JSON)),
                        base + "/requestBody/content/" + pointer(JSON));
                for (var response : op.get("responses").properties()) {
                    var ref = response.getValue().get("$ref");
                    if (ref != null)
                        assertThat(spec.at(ref.asString().substring(1)).isMissingNode()).isFalse();
                    var content = response.getValue().at("/content/" + pointer(JSON));
                    if (!content.isMissingNode()) assertThat(content.get("schema")).isNotNull();
                }
            }
        }
        for (var response : spec.get("components").get("responses").properties()) {
            verifyExample(
                    registry,
                    response.getValue().at("/content/" + pointer(PROBLEM)),
                    "/components/responses/" + response.getKey() + "/content/" + pointer(PROBLEM));
        }
        verifyRefs(spec, spec);
        assertThat(ids).hasSize(110);
        validate(
                registry,
                "/paths/~1api~1v1~1auth~1tokens/post/responses/200/content/"
                        + pointer(JSON)
                        + "/schema",
                json.readTree(login.getContentAsByteArray()));
        Path output = Path.of("target", "openapi.yaml");
        Files.createDirectories(output.getParent());
        String contract = yaml.getContentAsString(StandardCharsets.UTF_8);
        Files.writeString(output, contract);
        if (Boolean.getBoolean("rehab.updateContract")) {
            Files.createDirectories(BASELINE.getParent());
            Files.copy(output, BASELINE, StandardCopyOption.REPLACE_EXISTING);
        } else {
            assertThat(BASELINE).as("Reviewed OpenAPI baseline").exists();
            assertThat(YAMLMapper.builder().build().readTree(Files.readString(BASELINE)))
                    .as("Generated API contract differs from docs/openapi.yaml")
                    .isEqualTo(YAMLMapper.builder().build().readTree(contract));
        }
    }

    private static void verifyExample(SchemaRegistry registry, JsonNode content, String pointer) {
        if (content.isMissingNode()) return;
        var example = content.get("example");
        assertThat(example).as(pointer).isNotNull();
        validate(registry, pointer + "/schema", example);
    }

    private static void validate(SchemaRegistry registry, String pointer, JsonNode value) {
        var schema = registry.getSchema(SchemaLocation.of(DOCUMENT + "#" + pointer));
        assertThat(schema.validate(value.toString(), InputFormat.JSON)).as(pointer).isEmpty();
    }

    private static void verifyRefs(JsonNode document, JsonNode node) {
        if (node.isObject()) {
            if (node.has("$ref")) {
                String ref = node.get("$ref").asString();
                assertThat(ref).startsWith("#/");
                assertThat(document.at(ref.substring(1)).isMissingNode()).as(ref).isFalse();
            }
            node.properties().forEach(entry -> verifyRefs(document, entry.getValue()));
        } else if (node.isArray()) node.forEach(child -> verifyRefs(document, child));
    }

    private static String pointer(String value) {
        return value.replace("~", "~0").replace("/", "~1");
    }
}

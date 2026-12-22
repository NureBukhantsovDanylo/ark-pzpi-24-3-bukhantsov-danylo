package com.nure.rehabequipment.shared.docs;

import com.nure.rehabequipment.events.dto.EventSubmit;
import com.nure.rehabequipment.events.entity.EquipmentEventType;
import com.nure.rehabequipment.events.entity.EventOutcome;
import com.nure.rehabequipment.maintenance.entity.RepairStatus;
import com.nure.rehabequipment.shared.Resource;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.parameters.*;
import io.swagger.v3.oas.models.responses.*;
import io.swagger.v3.oas.models.security.*;
import io.swagger.v3.oas.models.servers.Server;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;

import tools.jackson.databind.json.JsonMapper;

import java.util.*;
import java.util.stream.Collectors;

@Configuration
public class OpenApiConfig {
    private static final String PREFIX = "/api/v1/";
    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";
    private static final String UUID_EXAMPLE = "51cbb939-6f05-467b-8685-7884e4646df4";
    private static final String DATE_EXAMPLE = "2027-01-12T09:00:00Z";

    @Bean
    OpenAPI rehabApi() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("Rehabilitation Equipment API")
                                .version("1.0.0")
                                .description(
                                        "Manage the equipment fleet, staff bookings, device handovers, and maintenance."))
                .servers(List.of(new Server().url("/")))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        "staffBearer",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT"))
                                .addSecuritySchemes(
                                        "deviceKey",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.APIKEY)
                                                .in(SecurityScheme.In.HEADER)
                                                .name("X-Device-Key")));
    }

    @Bean
    OperationCustomizer useControllerMethodNames() {
        return (operation, handler) -> operation.operationId(handler.getMethod().getName());
    }

    @Bean
    OpenApiCustomizer documentApi(JsonMapper json) {
        return api -> {
            var components = api.getComponents();
            ContractSchemas.apply(components);
            for (int status : new int[] {400, 401, 403, 404, 409, 410, 412, 413, 415, 428, 429, 500})
                components.addResponses("Problem" + status, error(status, false));
            components.addResponses("ReservationOverlap", error(409, true));
            api.getPaths()
                    .forEach(
                            (path, item) -> {
                                if (!path.startsWith(PREFIX)) return;
                                item.readOperationsMap()
                                        .forEach(
                                                (method, operation) ->
                                                        document(
                                                                components,
                                                                operation,
                                                                method,
                                                                path,
                                                                json));
                            });
        };
    }

    private void document(
            Components components,
            Operation op,
            PathItem.HttpMethod method,
            String path,
            JsonMapper json) {
        String id = op.getOperationId();
        var notes = ApiOperations.get(id);
        if (notes == null && method != PathItem.HttpMethod.GET)
            throw new IllegalStateException("Missing contract for " + id);
        Resource resource =
                Arrays.stream(Resource.values())
                        .filter(
                                r ->
                                        path.equals(PREFIX + r.path)
                                                || path.equals(
                                                        PREFIX + r.path + "/{" + r.key + "}"))
                        .findFirst()
                        .orElse(null);
        String permission =
                notes == null
                        ? Objects.requireNonNull(resource, "Missing read contract for " + path)
                                .permission
                        : notes.permission();
        String description = notes == null ? op.getSummary() + "." : notes.description();
        if (notes != null) op.setSummary(description.split("\\. ", 2)[0]);
        op.setDescription(
                description
                        + (permission.isEmpty()
                                ? ""
                                : " Required access is `" + permission + "`."));
        op.setTags(List.of(tag(path)));
        op.addExtension("x-required-access", permission.isEmpty() ? "public" : permission);
        op.setSecurity(new ArrayList<>());
        if (!permission.isEmpty() && !id.equals("synchronizeDevice"))
            op.addSecurityItem(new SecurityRequirement().addList("staffBearer"));
        if (Set.of("submitEvent", "ingestEvent", "ingestBatch", "synchronizeDevice").contains(id))
            op.addSecurityItem(new SecurityRequirement().addList("deviceKey"));

        boolean list =
                resource != null
                        && method == PathItem.HttpMethod.GET
                        && path.equals(PREFIX + resource.path);
        if (list) addListParameters(op, resource);
        boolean conditional =
                parameters(op).stream()
                        .filter(p -> "If-Match".equalsIgnoreCase(p.getName()))
                        .peek(
                                p -> {
                                    p.setRequired(true);
                                    p.setDescription(
                                            "Strong ETag from the most recent resource detail response.");
                                    p.setExample("\"0\"");
                                })
                        .findAny()
                        .isPresent();
        op.addParametersItem(
                new HeaderParameter()
                        .name("X-Request-Id")
                        .description("Optional request correlation ID.")
                        .schema(new StringSchema().pattern("[A-Za-z0-9_.-]{1,96}")));
        parameters(op).stream()
                .filter(p -> "path".equals(p.getIn()))
                .forEach(
                        p -> {
                            if (p.getExample() == null) {
                                String example = pathExample(p.getName());
                                p.setExample(
                                        "integer".equals(p.getSchema().getType())
                                                ? Long.parseLong(example)
                                                : example);
                            }
                        });

        var response = op.getResponses() == null ? null : op.getResponses().get("200");
        int success = notes == null ? 200 : notes.success();
        ApiResponses responses = new ApiResponses();
        responses.addApiResponse(
                Integer.toString(success), successResponse(success, response, id, list, resource));
        if (notes != null) {
            for (int status : notes.otherStatuses())
                responses.addApiResponse(
                        Integer.toString(status),
                        status < 400
                                ? successResponse(status, response, id, list, resource)
                                : error(status, id));
        }
        for (int status : new int[] {400, 401, 500})
            responses.addApiResponse(Integer.toString(status), error(status, id));
        if (!permission.isEmpty()) responses.addApiResponse("403", error(403, id));
        if ((!list
                        && !path.matches(".*/auth/(tokens|refresh|tokens/current)$")
                        && path.contains("{"))
                || (list && !resource.parentKey.isEmpty()))
            responses.addApiResponse("404", error(404, id));
        if (conditional) {
            responses.addApiResponse("412", error(412, id));
            responses.addApiResponse("428", error(428, id));
        }
        if (id.equals("uploadDefect")) {
            var fields = new ObjectSchema();
            fields.addProperty("reportId", new UUIDSchema());
            fields.addProperty("equipmentId", new IntegerSchema().format("int64"));
            fields.addProperty("authorId", new IntegerSchema().format("int64"));
            fields.addProperty("timestamp", new DateTimeSchema());
            fields.addProperty("description", new StringSchema().maxLength(65535));
            fields.addProperty("photos", new ArraySchema().items(new BinarySchema()).maxItems(5));
            fields.setRequired(List.of("reportId", "equipmentId", "authorId", "timestamp", "description"));
            parameters(op).removeIf(p -> fields.getProperties().containsKey(p.getName()));
            op.setRequestBody(new RequestBody().required(true).content(
                    new Content().addMediaType("multipart/form-data", new MediaType().schema(fields))));
            responses.addApiResponse("415", error(415, id));
        } else if (op.getRequestBody() != null) {
            responses.addApiResponse("415", error(415, id));
            var request = new MediaType().schema(requestSchema(id, op.getRequestBody()));
            if (notes != null && notes.request() != null)
                request.setExample(json.readValue(notes.request(), Object.class));
            op.getRequestBody().setContent(new Content().addMediaType(JSON, request));
        }
        if (success == 201 && id.startsWith("grant")) responses.get("201").setContent(null);
        op.setResponses(responses);
        op.addExtension(
                "x-curl",
                curl(
                        path,
                        method,
                        id,
                        permission,
                        conditional,
                        notes == null ? null : notes.request()));
    }

    private static Schema<?> requestSchema(String id, RequestBody body) {
        return switch (id) {
            case "submitEvent" -> ContractSchemas.ref(EventSubmit.class.getSimpleName());
            case "reviseRepair" -> ContractSchemas.ref("RepairChangeCreate");
            case "correctHistory" -> ContractSchemas.ref("CorrectionCreate");
            default -> body.getContent().values().iterator().next().getSchema();
        };
    }

    private static List<Parameter> parameters(Operation op) {
        return op.getParameters() == null ? List.of() : op.getParameters();
    }

    private static void addListParameters(Operation op, Resource r) {
        op.addParametersItem(
                query(
                        "page",
                        "Zero-based page number.",
                        new IntegerSchema().minimum(java.math.BigDecimal.ZERO)._default(0)));
        var size =
                new IntegerSchema()
                        .minimum(java.math.BigDecimal.ONE)
                        .maximum(java.math.BigDecimal.valueOf(100));
        size.setDefault(20);
        op.addParametersItem(query("size", "Page size.", size));
        String fields =
                Arrays.stream(r.view.getRecordComponents())
                        .map(c -> c.getName())
                        .sorted()
                        .collect(Collectors.joining(", "));
        op.addParametersItem(
                query(
                        "sort",
                        "Sort as field,asc or field,desc. Allowed fields are " + fields + ".",
                        new StringSchema()
                                .pattern("^[A-Za-z][A-Za-z0-9]*,(asc|desc)$")
                                .example(r.key + ",asc")));
        r.filters.values().stream()
                .sorted(Comparator.comparing(Resource.Filter::name))
                .forEach(
                        f -> {
                            var description =
                                    switch (f.name()) {
                                        case "from", "dueFrom" ->
                                                "Inclusive lower bound. Reservations and usage intervals match overlapping windows.";
                                        case "to", "dueTo" -> "Exclusive upper bound.";
                                        case "at" -> "Return assignments active at this instant.";
                                        default -> "Filter by " + f.name() + ".";
                                    };
                            op.addParametersItem(query(f.name(), description, filter(f.type())));
                        });
    }

    private static Parameter query(String name, String description, Schema<?> schema) {
        return new QueryParameter().name(name).description(description).schema(schema);
    }

    private static Schema<?> filter(String type) {
        return switch (type) {
            case "L" -> new IntegerSchema().format("int64").minimum(java.math.BigDecimal.ONE);
            case "u" -> new UUIDSchema();
            case "b" -> new BooleanSchema();
            case "t" -> new DateTimeSchema();
            case "h" -> new StringSchema().pattern("^(?:[0-9a-f]{2})+$");
            case "EquipmentEventType" -> enumSchema(EquipmentEventType.values());
            case "EventOutcome" -> enumSchema(EventOutcome.values());
            case "RepairStatus" -> enumSchema(RepairStatus.values());
            default -> new StringSchema();
        };
    }

    static StringSchema enumSchema(Enum<?>... values) {
        var schema = new StringSchema();
        schema.setEnum(Arrays.stream(values).map(Enum::name).toList());
        return schema;
    }

    private static ApiResponse successResponse(
            int status, ApiResponse original, String id, boolean list, Resource resource) {
        var result = base(HttpStatus.valueOf(status).getReasonPhrase());
        if (status == 201)
            result.addHeaderObject(
                    "Location",
                    new Header()
                            .description("API path of the new resource.")
                            .schema(new StringSchema()));
        if (status == 204) return result;
        if (id.equals("downloadPhoto"))
            return result.content(new Content()
                    .addMediaType("image/jpeg", new MediaType().schema(new BinarySchema()))
                    .addMediaType("image/png", new MediaType().schema(new BinarySchema())));
        if (list) {
            result.content(
                    new Content()
                            .addMediaType(
                                    JSON,
                                    new MediaType()
                                            .schema(
                                                    ContractSchemas.page(
                                                            resource.view.getSimpleName()))));
            return result;
        }
        if (original != null && original.getContent() != null && !original.getContent().isEmpty()) {
            var schema = original.getContent().values().iterator().next().getSchema();
            result.content(new Content().addMediaType(JSON, new MediaType().schema(schema)));
        }
        if (status == 200
                && result.getContent() != null
                && !Set.of("login", "refresh", "readiness", "getUsageInterval", "getCorrection",
                        "dueInspections", "ingestEvent", "ingestBatch", "synchronizeDevice",
                        "reportDowntime", "reportUsage", "getAuditLog", "getRejectedEvent",
                        "getServerLogs", "getActivitySummary")
                        .contains(id))
            result.addHeaderObject(
                    "ETag",
                    new Header()
                            .description("Version of this representation.")
                            .schema(new StringSchema())
                            .example("\"0\""));
        if (Set.of("login", "refresh", "issueCredential").contains(id))
            result.addHeaderObject(
                    "Cache-Control",
                    new Header()
                            .description("Secret responses use no-store.")
                            .schema(new StringSchema())
                            .example("no-store"));
        return result;
    }

    private static ApiResponse error(int status, String id) {
        String name =
                status == 409 && Set.of("createReservation", "rescheduleReservation").contains(id)
                        ? "ReservationOverlap"
                        : "Problem" + status;
        return new ApiResponse().$ref("#/components/responses/" + name);
    }

    private static ApiResponse error(int status, boolean reservation) {
        var error = HttpStatus.valueOf(status);
        Map<String, Object> example;
        if (reservation) {
            example =
                    Map.of(
                            "type",
                            "urn:rehab:problem:reservation-overlap",
                            "title",
                            "Equipment already reserved",
                            "status",
                            409,
                            "detail",
                            "The equipment already has an overlapping reservation.",
                            "instance",
                            "/api/v1/reservations",
                            "code",
                            "reservation_overlap");
        } else {
            String code =
                    switch (status) {
                        case 400 -> "invalid_request";
                        case 401 -> "unauthorized";
                        case 403 -> "forbidden";
                        case 404 -> "not_found";
                        case 409 -> "integrity_conflict";
                        case 410 -> "deleted_submission";
                        case 412 -> "stale_version";
                        case 415 -> "unsupported_media_type";
                        case 428 -> "precondition_required";
                        case 429 -> "rate_limited";
                        default -> "internal_error";
                    };
            example =
                    Map.of(
                            "type",
                            "urn:rehab:problem:" + code.replace('_', '-'),
                            "title",
                            error.getReasonPhrase(),
                            "status",
                            status,
                            "detail",
                            error.getReasonPhrase(),
                            "instance",
                            "/api/v1/equipment-items/42",
                            "code",
                            code);
        }
        var response =
                base(error.getReasonPhrase())
                        .content(
                                new Content()
                                        .addMediaType(
                                                PROBLEM,
                                                new MediaType()
                                                        .schema(ContractSchemas.ref("Problem"))
                                                        .example(example)));
        if (status == 401)
            response.addHeaderObject(
                    "WWW-Authenticate", new Header().schema(new StringSchema()).example("Bearer"));
        if (status == 429)
            response.addHeaderObject(
                    "Retry-After", new Header().schema(new IntegerSchema()).example(60));
        return response;
    }

    private static ApiResponse base(String description) {
        return new ApiResponse()
                .description(description)
                .addHeaderObject(
                        "X-Request-Id",
                        new Header()
                                .description("Request correlation ID.")
                                .schema(new StringSchema()));
    }

    private static String pathExample(String name) {
        return switch (name) {
            case "uid" -> "0001";
            case "checkoutEventId", "eventId", "reportId" -> UUID_EXAMPLE;
            case "effectiveFrom" -> DATE_EXAMPLE;
            case "equipmentId" -> "42";
            default -> "1";
        };
    }

    private static String tag(String path) {
        return switch (path.substring(PREFIX.length()).split("/", 2)[0]) {
            case "auth", "staff-accounts", "roles", "permissions" -> "Access";
            case "badges", "badge-assignments", "iot-modules", "iot-module-assignments" ->
                    "Inventory";
            case "inspections", "reservations" -> "Scheduling";
            case "equipment-events", "usage-intervals", "events", "devices", "reports" -> "Events";
            case "admin" ->
                    path.startsWith(PREFIX + "admin/corrections")
                            ? "Corrections"
                            : "Administration";
            case "equipment-items" ->
                    path.contains("/readiness") || path.contains("/charge-thresholds")
                            ? "Scheduling"
                            : "Inventory";
            default -> "Maintenance";
        };
    }

    private static String curl(
            String path,
            PathItem.HttpMethod method,
            String id,
            String permission,
            boolean conditional,
            String request) {
        var matcher = java.util.regex.Pattern.compile("\\{(\\w+)\\}").matcher(path);
        var url = matcher.replaceAll(m -> pathExample(m.group(1)));
        var command =
                new StringBuilder("curl -i -X ")
                        .append(method)
                        .append(" \"$BASE_URL")
                        .append(url)
                        .append("\"");
        if (Set.of("submitEvent", "synchronizeDevice").contains(id))
            command.append(" -H \"X-Device-Key: $DEVICE_KEY\"");
        else if (!permission.isEmpty())
            command.append(" -H \"Authorization: Bearer $STAFF_TOKEN\"");
        if (conditional) command.append(" -H 'If-Match: \"0\"'");
        if (id.equals("uploadDefect"))
            command.append(" -F 'reportId=").append(UUID_EXAMPLE)
                    .append("' -F 'equipmentId=42' -F 'authorId=2' -F \"timestamp=$OCCURRED_AT\"")
                    .append(" -F 'description=Loose fastener' -F 'photos=@defect.png'");
        if (Set.of("reportUsage", "reportDowntime").contains(id))
            command.append(" -G --data-urlencode 'from=2026-01-01T00:00:00Z'")
                    .append(" --data-urlencode 'to=2027-01-01T00:00:00Z'");
        if (request != null) {
            String escaped = request.replace("'", "'\\''");
            if (Set.of("submitEvent", "ingestEvent", "ingestBatch").contains(id))
                escaped = escaped.replace(DATE_EXAMPLE, "'\"$OCCURRED_AT\"'");
            command.append(" -H 'Content-Type: application/json' --data '")
                    .append(escaped)
                    .append("'");
        }
        return command.toString();
    }
}

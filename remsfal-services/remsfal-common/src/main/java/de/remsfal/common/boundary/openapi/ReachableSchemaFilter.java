package de.remsfal.common.boundary.openapi;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.Components;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.eclipse.microprofile.openapi.models.PathItem;
import org.eclipse.microprofile.openapi.models.headers.Header;
import org.eclipse.microprofile.openapi.models.media.Content;
import org.eclipse.microprofile.openapi.models.media.Schema;
import org.eclipse.microprofile.openapi.models.parameters.Parameter;
import org.eclipse.microprofile.openapi.models.responses.APIResponse;

import io.quarkus.smallrye.openapi.OpenApiFilter;

/**
 * Keeps only the schemas of an OpenAPI document that its operations reach, directly or through other schemas.
 * <p>
 * All JSON classes live in remsfal-core, so SmallRye adds every schema of every service to the document of each
 * service, e.g. the notification document contained the project and issue schemas of the other services. The filter
 * runs at build time for every document, so the stored specs ({@code target/openapi}) only describe the API of their
 * service.
 * <p>
 * SmallRye's {@code UnusedSchemaFilter} is not enough: it keeps schemas that only reference each other or themselves
 * (e.g. a tree node). Quarkus only picks up a filter class that lists {@link OASFilter} among its own interfaces.
 */
@OpenApiFilter(documentNames = OpenApiFilter.FILTER_RUN_FOR_ANY_DOCUMENT, stages = OpenApiFilter.RunStage.BUILD)
public class ReachableSchemaFilter implements OASFilter {

    private static final String SCHEMA_REF_PREFIX = "#/components/schemas/";

    @Override
    public void filterOpenAPI(final OpenAPI openAPI) {
        final Components components = openAPI.getComponents();
        if (components == null || components.getSchemas() == null) {
            return;
        }
        final Map<String, Schema> schemas = components.getSchemas();
        final Deque<Schema> pending = new ArrayDeque<>();
        if (openAPI.getPaths() != null && openAPI.getPaths().getPathItems() != null) {
            openAPI.getPaths().getPathItems().values().forEach(item -> collect(item, pending));
        }

        final Set<String> reachable = new HashSet<>();
        while (!pending.isEmpty()) {
            final Schema schema = pending.pop();
            final String name = referencedName(schema);
            if (name != null && reachable.add(name) && schemas.containsKey(name)) {
                pending.push(schemas.get(name));
            }
            nestedSchemas(schema.getAll().values(), pending);
        }
        schemas.keySet().stream()
            .filter(name -> !reachable.contains(name))
            .toList()
            .forEach(components::removeSchema);
    }

    private static void collect(final PathItem item, final Deque<Schema> pending) {
        collectParameters(item.getParameters(), pending);
        for (Operation operation : Optional.ofNullable(item.getOperations()).map(Map::values).orElse(List.of())) {
            collectParameters(operation.getParameters(), pending);
            if (operation.getRequestBody() != null) {
                collectContent(operation.getRequestBody().getContent(), pending);
            }
            if (operation.getResponses() != null && operation.getResponses().getAPIResponses() != null) {
                operation.getResponses().getAPIResponses().values()
                    .forEach(response -> collectResponse(response, pending));
            }
        }
    }

    private static void collectResponse(final APIResponse response, final Deque<Schema> pending) {
        collectContent(response.getContent(), pending);
        if (response.getHeaders() != null) {
            for (Header header : response.getHeaders().values()) {
                addSchema(header.getSchema(), pending);
                collectContent(header.getContent(), pending);
            }
        }
    }

    private static void collectParameters(final List<Parameter> parameters, final Deque<Schema> pending) {
        if (parameters != null) {
            for (Parameter parameter : parameters) {
                addSchema(parameter.getSchema(), pending);
                collectContent(parameter.getContent(), pending);
            }
        }
    }

    private static void collectContent(final Content content, final Deque<Schema> pending) {
        if (content != null && content.getMediaTypes() != null) {
            content.getMediaTypes().values().forEach(mediaType -> addSchema(mediaType.getSchema(), pending));
        }
    }

    private static void addSchema(final Schema schema, final Deque<Schema> pending) {
        if (schema != null) {
            pending.push(schema);
        }
    }

    /**
     * Collects the schemas nested in the properties of a schema (properties, items, allOf, ...).
     */
    private static void nestedSchemas(final Collection<?> values, final Deque<Schema> pending) {
        for (Object value : values) {
            if (value instanceof Schema schema) {
                pending.push(schema);
            } else if (value instanceof Map<?, ?> map) {
                nestedSchemas(map.values(), pending);
            } else if (value instanceof Collection<?> collection) {
                nestedSchemas(collection, pending);
            }
        }
    }

    private static String referencedName(final Schema schema) {
        final String ref = schema.getRef();
        return ref != null && ref.startsWith(SCHEMA_REF_PREFIX) ? ref.substring(SCHEMA_REF_PREFIX.length()) : null;
    }

}

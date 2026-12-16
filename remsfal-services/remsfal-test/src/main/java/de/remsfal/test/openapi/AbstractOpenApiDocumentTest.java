package de.remsfal.test.openapi;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.in;
import static org.hamcrest.Matchers.not;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import io.restassured.path.json.JsonPath;

/**
 * Checks the OpenAPI document of a service: it contains every schema its operations reference and no other schema.
 * A service test extends this class and adds {@code @QuarkusTest}; a service with further documents overrides
 * {@link #documentPath()}.
 */
public abstract class AbstractOpenApiDocumentTest {

    private static final Pattern SCHEMA_REF = Pattern.compile("#/components/schemas/([A-Za-z0-9_.-]+)");

    /**
     * @return the path of the OpenAPI document to check
     */
    protected String documentPath() {
        return "/q/openapi";
    }

    @Test
    void openApiDocument_SUCCESS_containsOperations() {
        assertThat(paths(fetch(documentPath())), not(empty()));
    }

    @Test
    void openApiDocument_SUCCESS_resolvesEveryReference() {
        final String body = fetchBody(documentPath());

        assertThat(references(body), everyItem(in(schemas(new JsonPath(body)))));
    }

    @Test
    void openApiDocument_SUCCESS_containsOnlyReachableSchemas() {
        final JsonPath document = fetch(documentPath());

        assertThat(schemas(document), everyItem(in(reachableSchemas(document))));
    }

    protected static JsonPath fetch(final String path) {
        return new JsonPath(fetchBody(path));
    }

    protected static String fetchBody(final String path) {
        return given()
            .queryParam("format", "json")
            .when()
            .get(path)
            .then()
            .statusCode(200)
            .extract()
            .asString();
    }

    protected static Set<String> paths(final JsonPath document) {
        final Map<String, Object> paths = document.getMap("paths");
        return paths == null ? Set.of() : new TreeSet<>(paths.keySet());
    }

    protected static Set<String> schemas(final JsonPath document) {
        final Map<String, Object> schemas = document.getMap("components.schemas");
        return schemas == null ? Set.of() : new TreeSet<>(schemas.keySet());
    }

    /**
     * Follows the references from the operations through the schemas. The references are searched in the string
     * form of the parsed JSON maps.
     */
    private static Set<String> reachableSchemas(final JsonPath document) {
        final Map<String, Object> schemas = document.getMap("components.schemas");
        final Deque<String> pending = new ArrayDeque<>(references(String.valueOf(document.getMap("paths"))));
        final Set<String> reachable = new HashSet<>();
        while (!pending.isEmpty()) {
            final String name = pending.pop();
            if (reachable.add(name) && schemas != null && schemas.containsKey(name)) {
                pending.addAll(references(String.valueOf(schemas.get(name))));
            }
        }
        return reachable;
    }

    private static Set<String> references(final String text) {
        final Set<String> references = new TreeSet<>();
        final Matcher matcher = SCHEMA_REF.matcher(text);
        while (matcher.find()) {
            references.add(matcher.group(1));
        }
        return references;
    }

}

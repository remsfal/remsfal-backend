package de.remsfal.ticketing.boundary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import de.remsfal.core.api.ticketing.manager.ActivityFeedEndpoint;

/**
 * Guards the read-only mode of projects in the ticketing service: every write endpoint is either below an issue
 * ({@code issueId} in the path, checked by {@link ReadOnlyProjectFilter}), checks the project itself with
 * {@link AbstractTicketingResource#requireWritableProject(java.util.UUID)}, or is explicitly exempted. A new write
 * endpoint without classification fails this test.
 */
class ReadOnlyProjectFilterContractTest {

    /** Write endpoints without {@code issueId} in the path that call {@code requireWritableProject}. */
    private static final Set<String> CHECKED_BY_RESOURCE = Set.of(
        "IssueEndpoint#createIssue",
        "TenantIssueEndpoint#createIssueWithAttachments",
        "QuotationRequestEndpoint#updateQuotationRequest",
        "QuotationRequestEndpoint#createQuotation",
        "OrderPlacementEndpoint#updateOrderPlacement");

    /** Endpoints that do not change project data. */
    private static final Set<Class<?>> EXEMPTED_ENDPOINTS = Set.of(
        // read status and deletion only affect the personal activity feed of the user
        ActivityFeedEndpoint.class);

    private static final List<Class<? extends Annotation>> WRITE_METHODS =
        List.of(POST.class, PUT.class, PATCH.class, DELETE.class);

    private static final List<Class<? extends Annotation>> HTTP_METHODS =
        List.of(GET.class, HEAD.class, OPTIONS.class, POST.class, PUT.class, PATCH.class, DELETE.class);

    private static final JavaClasses BOUNDARY = new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("de.remsfal.ticketing.boundary");

    @Test
    void everyWriteEndpoint_isClassified() {
        final List<String> violations = new ArrayList<>();
        for (Map.Entry<Method, Boolean> entry : writeMethods().entrySet()) {
            final Method method = entry.getKey();
            final boolean belowIssue = entry.getValue() || hasPathParameter(method, ReadOnlyProjectFilter.ISSUE_ID);
            if (!belowIssue && !CHECKED_BY_RESOURCE.contains(name(method))
                && !EXEMPTED_ENDPOINTS.contains(method.getDeclaringClass())) {
                violations.add(name(method));
            }
        }
        assertEquals(List.of(), violations, "Write endpoints without '" + ReadOnlyProjectFilter.ISSUE_ID
            + "' in the path must call requireWritableProject (CHECKED_BY_RESOURCE) or be exempted");
    }

    @Test
    void checkedByResource_callsRequireWritableProject() {
        final Set<String> found = new TreeSet<>();
        for (Method method : writeMethods().keySet()) {
            if (!CHECKED_BY_RESOURCE.contains(name(method))) {
                continue;
            }
            found.add(name(method));
            final JavaMethod implementation = implementationOf(method);
            assertTrue(implementation.getMethodCallsFromSelf().stream()
                .anyMatch(call -> "requireWritableProject".equals(call.getTarget().getName())),
                implementation.getFullName() + " must call requireWritableProject");
        }
        assertEquals(new TreeSet<>(CHECKED_BY_RESOURCE), found, "Stale entries in CHECKED_BY_RESOURCE");
    }

    /** Write methods of all endpoints of the ticketing service, with whether a locator path contains issueId. */
    private static Map<Method, Boolean> writeMethods() {
        final Map<Method, Boolean> result = new LinkedHashMap<>();
        final Set<Class<?>> visited = new HashSet<>();
        final Deque<Map.Entry<Class<?>, Boolean>> queue = new ArrayDeque<>();
        rootEndpoints().forEach(root -> queue.add(Map.entry(root, false)));
        while (!queue.isEmpty()) {
            final Map.Entry<Class<?>, Boolean> next = queue.poll();
            final Class<?> endpoint = next.getKey();
            if (!visited.add(endpoint)) {
                continue;
            }
            for (Method method : endpoint.getDeclaredMethods()) {
                final Path path = method.getAnnotation(Path.class);
                if (WRITE_METHODS.stream().anyMatch(method::isAnnotationPresent)) {
                    result.put(method, next.getValue());
                } else if (path != null && !isHttpMethod(method) && method.getReturnType().isInterface()) {
                    final boolean belowIssue = next.getValue()
                        || path.value().contains("{" + ReadOnlyProjectFilter.ISSUE_ID + "}");
                    queue.add(Map.entry(method.getReturnType(), belowIssue));
                }
            }
        }
        assertTrue(result.size() > 20, "Write endpoints not found: " + result.keySet());
        return result;
    }

    /** Endpoint interfaces with a class-level path implemented by the ticketing resources. */
    private static Set<Class<?>> rootEndpoints() {
        final Set<Class<?>> result = new HashSet<>();
        for (JavaClass javaClass : BOUNDARY) {
            for (Class<?> iface : javaClass.reflect().getInterfaces()) {
                if (iface.isAnnotationPresent(Path.class)) {
                    result.add(iface);
                }
            }
        }
        return result;
    }

    private static JavaMethod implementationOf(final Method method) {
        for (JavaClass javaClass : BOUNDARY) {
            if (!javaClass.isInterface() && method.getDeclaringClass().isAssignableFrom(javaClass.reflect())) {
                for (JavaMethod candidate : javaClass.getMethods()) {
                    if (candidate.getName().equals(method.getName())
                        && candidate.getRawParameterTypes().size() == method.getParameterCount()) {
                        return candidate;
                    }
                }
            }
        }
        throw new AssertionError("No implementation of " + name(method));
    }

    private static boolean isHttpMethod(final Method method) {
        return HTTP_METHODS.stream().anyMatch(method::isAnnotationPresent);
    }

    private static boolean hasPathParameter(final Method method, final String name) {
        for (Parameter parameter : method.getParameters()) {
            final PathParam pathParam = parameter.getAnnotation(PathParam.class);
            if (pathParam != null && name.equals(pathParam.value())) {
                return true;
            }
        }
        return false;
    }

    private static String name(final Method method) {
        return method.getDeclaringClass().getSimpleName() + "#" + method.getName();
    }

}

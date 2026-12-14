package de.remsfal.ticketing.boundary;

import java.util.Set;
import java.util.UUID;

import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

import org.jboss.logging.Logger;

import de.remsfal.common.authentication.RemsfalPrincipal;
import de.remsfal.core.model.ticketing.IssueModel;
import de.remsfal.ticketing.control.IssueController;

/**
 * Blocks write requests on the issues of read-only projects (claim {@code read_only_projects} of the access token,
 * see {@code projects.read_only}).
 * <p>
 * All write endpoints below an issue have the path parameter {@code issueId} (manager, tenant and contractor
 * endpoints). For {@code POST}, {@code PUT}, {@code PATCH} and {@code DELETE} requests with this parameter the issue
 * is loaded and the request is rejected with {@code 403} if its project is read-only for the user. Write endpoints
 * without {@code issueId} check the project themselves with
 * {@link AbstractTicketingResource#requireWritableProject(UUID)}; {@code ReadOnlyProjectFilterContractTest} keeps
 * both lists complete.
 */
@Provider
@Priority(Priorities.USER)
public class ReadOnlyProjectFilter implements ContainerRequestFilter {

    /** Path parameter of all write endpoints below an issue. */
    public static final String ISSUE_ID = "issueId";

    /** Message of the 403 response for read-only projects. */
    public static final String READ_ONLY_MESSAGE = "Project is read-only";

    /** HTTP methods that do not change data. */
    public static final Set<String> READ_METHODS = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);

    @Inject
    Logger logger;

    @Inject
    RemsfalPrincipal principal;

    @Inject
    IssueController issueController;

    @Override
    public void filter(final ContainerRequestContext requestContext) {
        if (READ_METHODS.contains(requestContext.getMethod()) || principal.getReadOnlyProjects().isEmpty()) {
            return;
        }
        final UUID issueId = issueId(requestContext);
        if (issueId == null) {
            return;
        }
        final IssueModel issue;
        try {
            issue = issueController.getIssue(issueId);
        } catch (NotFoundException e) {
            // answered by the resource
            return;
        }
        if (principal.isProjectReadOnly(issue.getProjectId())) {
            logger.infov("Rejected write request on read-only project (projectId={0}, issueId={1}, {2} {3})",
                issue.getProjectId(), issueId, requestContext.getMethod(), requestContext.getUriInfo().getPath());
            requestContext.abortWith(Response.status(Response.Status.FORBIDDEN)
                .entity(READ_ONLY_MESSAGE)
                .build());
        }
    }

    private static UUID issueId(final ContainerRequestContext requestContext) {
        final String value = requestContext.getUriInfo().getPathParameters().getFirst(ISSUE_ID);
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            // invalid ids are rejected by the resource
            return null;
        }
    }

}

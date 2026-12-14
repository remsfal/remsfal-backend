package de.remsfal.common.authentication;

import java.security.Principal;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;

import org.eclipse.microprofile.jwt.JsonWebToken;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.OrganizationEmployeeModel.EmployeeRole;
import de.remsfal.core.model.project.ProjectMemberModel.MemberRole;

@RequestScoped
public class RemsfalPrincipal implements Principal, UserModel {

    @Inject
    JsonWebToken jwt;

    @Override
    public UUID getId() {
        return jwt != null && jwt.getSubject() != null ? UUID.fromString(jwt.getSubject()) : null;
    }

    @Override
    public String getEmail() {
        return jwt != null ? jwt.getClaim("email") : null;
    }

    @Override
    public String getName() {
        return jwt != null ? jwt.getClaim("name") : null;
    }

    @Override
    public Boolean isActive() {
        return jwt != null ? jwt.getClaim("active") : null;
    }

    public JsonWebToken getJwt() {
        return jwt;
    }

    public MemberRole getProjectRole(final UUID projectId) {
        Map<UUID, MemberRole> roles = getProjectRoles();
        return roles.get(projectId);
    }

    public EmployeeRole getOrganizationRole(final UUID organizationId) {
        Map<UUID, EmployeeRole> roles = getOrganizationRoles();
        return roles.get(organizationId);
    }

    public UUID getTenancyProject(final UUID tenancyId) {
        Map<UUID, UUID> tenancyProjects = getTenancyProjects();
        return tenancyProjects.get(tenancyId);
    }

    public Map<UUID, MemberRole> getProjectRoles() {
        return getClaimMap("project_roles").entrySet().stream()
            .collect(Collectors.toMap(
                e -> UUID.fromString(e.getKey()),
                e -> MemberRole.valueOf(e.getValue().trim())));
    }

    public Map<UUID, EmployeeRole> getOrganizationRoles() {
        return getClaimMap("organization_roles").entrySet().stream()
            .collect(Collectors.toMap(
                e -> UUID.fromString(e.getKey()),
                e -> EmployeeRole.valueOf(e.getValue().trim())));
    }

    public Map<UUID, UUID> getTenancyProjects() {
        return getClaimMap("tenancy_projects").entrySet().stream()
            .collect(Collectors.toMap(
                e -> UUID.fromString(e.getKey()),
                e -> UUID.fromString(e.getValue())));
    }

    /**
     * Projects of the user whose write access is blocked (claim {@code read_only_projects}). The claim reflects
     * the state when the access token was issued.
     *
     * @return the project ids, empty if the claim is missing
     */
    public Set<UUID> getReadOnlyProjects() {
        final Object claim = jwt != null ? jwt.getClaim(JWTManager.READ_ONLY_PROJECTS_CLAIM) : null;
        if (!(claim instanceof Collection<?> values)) {
            return Collections.emptySet();
        }
        final Set<UUID> result = new HashSet<>();
        for (Object value : values) {
            if (value != null) {
                String id = value instanceof JsonString json ? json.getString() : value.toString();
                // Remove surrounding quotes if present
                if (id.length() > 1 && id.startsWith("\"") && id.endsWith("\"")) {
                    id = id.substring(1, id.length() - 1);
                }
                result.add(UUID.fromString(id));
            }
        }
        return Set.copyOf(result);
    }

    /** Whether write access to the project is blocked according to the access token. */
    public boolean isProjectReadOnly(final UUID projectId) {
        return projectId != null && getReadOnlyProjects().contains(projectId);
    }

    public Map<String, String> getClaimMap(String claimName) {
        if (jwt == null) {
            return Collections.emptyMap();
        }

        Object claim = jwt.getClaim(claimName);
        if (claim == null) {
            return Collections.emptyMap();
        }

        if (claim instanceof Map<?, ?> map) {
            Map<String, String> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    String value = entry.getValue().toString();
                    // Remove surrounding quotes if present
                    if (value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")) {
                        value = value.substring(1, value.length() - 1);
                    }
                    result.put(entry.getKey().toString(), value);
                }
            }
            return Map.copyOf(result); // immutable and safe
        } else if (claim instanceof JsonObject json) {
            Map<String, String> result = new LinkedHashMap<>();
            for (String key : json.keySet()) {
                result.put(key, json.getString(key));
            }
            return Map.copyOf(result);
        }
        return Collections.emptyMap();
    }

}

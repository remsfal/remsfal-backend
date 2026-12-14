package de.remsfal.service.control;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkus.test.junit.QuarkusTest;

import de.remsfal.common.authentication.JWTManager;
import de.remsfal.service.AbstractServiceTest;
import de.remsfal.service.boundary.authentication.SessionManager;
import de.remsfal.test.TestData;

/**
 * The claim {@code read_only_projects}: read-only projects of the user via direct membership, organization,
 * tenancy and contractor organization, but no other projects.
 */
@QuarkusTest
class AuthorizationControllerReadOnlyTest extends AbstractServiceTest {

    @Inject
    AuthorizationController authorizationController;

    @Inject
    SessionManager sessionManager;

    @BeforeEach
    void setUpTestData() {
        setupTestUsers();
        insertProject(TestData.PROJECT_ID_1, TestData.PROJECT_TITLE_1);
        insertProject(TestData.PROJECT_ID_2, TestData.PROJECT_TITLE_2);
        insertProject(TestData.PROJECT_ID_3, TestData.PROJECT_TITLE_3);
        insertProject(TestData.PROJECT_ID_4, TestData.PROJECT_TITLE_4);
        insertProject(TestData.PROJECT_ID_5, TestData.PROJECT_TITLE_5);
        insertOrganization(TestData.ORGANIZATION_ID_1, TestData.ORGANIZATION_NAME_1, null,
            TestData.ORGANIZATION_EMAIL_1, null, null);
        insertEmployee(TestData.ORGANIZATION_ID_1, TestData.USER_ID_1, "STAFF");

        // project 1: direct member
        insertProjectMember(TestData.PROJECT_ID_1, TestData.USER_ID_1, "MANAGER");
        // project 2: through the organization
        insertProjectOrganization(TestData.PROJECT_ID_2, TestData.ORGANIZATION_ID_1, "PROPRIETOR");
        // project 3: tenant of a rental agreement
        insertRentalAgreement(TestData.AGREEMENT_ID_1, TestData.PROJECT_ID_3);
        insertTenant(UUID.randomUUID(), TestData.AGREEMENT_ID_1, TestData.PROJECT_ID_3, TestData.USER_ID_1,
            TestData.USER_FIRST_NAME_1, TestData.USER_LAST_NAME_1, TestData.USER_EMAIL_1);
        // project 4: the organization is a contractor of the project
        insertContractor(UUID.randomUUID(), TestData.PROJECT_ID_4, TestData.ORGANIZATION_NAME_1,
            TestData.ORGANIZATION_ID_1);
        // project 5: no relation to the user
    }

    @Test
    void readOnlyProjects_noReadOnlyProject_isEmpty() {
        assertEquals(Set.of(), readOnlyProjects());
    }

    @Test
    void readOnlyProjects_containsAllRelatedReadOnlyProjects() {
        setReadOnly(TestData.PROJECT_ID_1, TestData.PROJECT_ID_2, TestData.PROJECT_ID_3, TestData.PROJECT_ID_4,
            TestData.PROJECT_ID_5);

        assertEquals(Set.of(TestData.PROJECT_ID_1.toString(), TestData.PROJECT_ID_2.toString(),
            TestData.PROJECT_ID_3.toString(), TestData.PROJECT_ID_4.toString()), readOnlyProjects());
    }

    @Test
    void readOnlyProjects_onlyReadOnlyProjects() {
        setReadOnly(TestData.PROJECT_ID_3);

        assertEquals(Set.of(TestData.PROJECT_ID_3.toString()), readOnlyProjects());
    }

    @Test
    void generateAccessToken_containsClaim() throws Exception {
        setReadOnly(TestData.PROJECT_ID_4);

        final String jwt = sessionManager.generateAccessToken(TestData.USER_ID_1, TestData.USER_EMAIL_1).getValue();
        final String payload = new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]),
            StandardCharsets.UTF_8);
        final Map<String, Object> claims = new ObjectMapper().readValue(payload, new TypeReference<>() { });

        assertEquals(List.of(TestData.PROJECT_ID_4.toString()), claims.get(JWTManager.READ_ONLY_PROJECTS_CLAIM));
    }

    private Set<String> readOnlyProjects() {
        return authorizationController.getReadOnlyProjectAuthorization(
            authorizationController.getProjectAuthorization(TestData.USER_ID_1),
            authorizationController.getOrganizationAuthorization(TestData.USER_ID_1),
            authorizationController.getTenancyAuthorization(TestData.USER_ID_1));
    }

    private void setReadOnly(final UUID... projectIds) {
        runInTransaction(() -> entityManager
            .createNativeQuery("UPDATE projects SET read_only = true WHERE id IN (:ids)")
            .setParameter("ids", List.of(projectIds))
            .executeUpdate());
    }

}

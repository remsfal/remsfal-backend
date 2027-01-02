package de.remsfal.service.boundary;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;

import jakarta.inject.Inject;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response.Status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.remsfal.common.entity.storage.FileStorage;
import de.remsfal.service.control.UserController;
import de.remsfal.test.TestData;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.mockito.InjectSpy;
import io.restassured.http.Cookie;

@QuarkusTest
class UserAvatarResourceTest extends AbstractResourceTest {

    private static final String ACCOUNT_PATH = "/api/v1/user";
    private static final String UPLOAD_PATH = ACCOUNT_PATH + "/avatar";
    private static final String DOWNLOAD_PATH = "/api/v1/users/" + TestData.USER_ID + "/avatar";
    private static final List<Integer> SIZES = List.of(64, 128, 512);
    private static final String WEBP = "image/webp";

    @InjectSpy
    FileStorage storage;

    @Inject
    UserController userController;

    private final Set<String> uploadedPrefixes = new HashSet<>();
    private Cookie owner;

    @BeforeEach
    void setUp() {
        setupTestUsers();
        owner = buildManagerCookie();
    }

    @AfterEach
    void cleanAvatarObjects() {
        for (String prefix : uploadedPrefixes) {
            for (int size : SIZES) {
                storage.deleteFile(objectKey(prefix, size));
            }
        }
    }

    @Test
    void putAvatar_storesAndServesThreeWebpVariants() throws IOException {
        final String prefix = uploadAvatar(createPng(Color.BLUE)).prefix();

        for (int size : SIZES) {
            final byte[] response = readAvatar(size);

            try (InputStream stored = storage.downloadFile(objectKey(prefix, size))) {
                assertArrayEquals(response, stored.readAllBytes());
            }
            assertEquals("WEBP", new String(response, 8, 4, StandardCharsets.US_ASCII));
            final BufferedImage variant = ImageIO.read(new ByteArrayInputStream(response));
            assertNotNull(variant);
            assertEquals(size, variant.getWidth());
            assertEquals(size, variant.getHeight());
            assertTrue(new Color(variant.getRGB(0, size / 2)).getBlue() > 200,
                "the center crop should remove the black side borders");
        }
    }

    @Test
    void replaceAndDeleteAvatar_changesTheVersionAndClearsTheUrl() throws IOException {
        assertNull(profileAvatarUrl());
        final UploadedAvatar first = uploadAvatar(createPng(Color.RED));
        assertEquals(first.url(), profileAvatarUrl());
        final byte[] previous = readAvatar(128);

        final UploadedAvatar replacement = uploadAvatar(createPng(Color.GREEN));
        assertNotEquals(first.prefix(), replacement.prefix());
        assertNotEquals(first.url(), replacement.url());
        assertEquals(replacement.url(), profileAvatarUrl());

        final byte[] current = given().cookie(owner)
            .when().get(replacement.url())
            .then().statusCode(Status.OK.getStatusCode()).contentType(WEBP)
            .extract().asByteArray();
        assertArrayEquals(readAvatar(128), current);
        assertFalse(Arrays.equals(previous, current));
        try (InputStream stored = storage.downloadFile(objectKey(replacement.prefix(), 128))) {
            assertArrayEquals(stored.readAllBytes(), current);
        }

        given().cookie(owner)
            .when().delete(UPLOAD_PATH)
            .then().statusCode(Status.NO_CONTENT.getStatusCode());
        assertNull(activeAvatarKey());
        assertNull(profileAvatarUrl());
        assertAvatarObjectsRemoved(replacement.prefix());
        given().cookie(owner).queryParam("size", 128)
            .when().get(DOWNLOAD_PATH)
            .then().statusCode(Status.NOT_FOUND.getStatusCode());
    }

    @Test
    void deleteUser_removesAllAvatarObjects() throws IOException {
        final String prefix = uploadAvatar(createPng(Color.BLUE)).prefix();

        given().cookie(owner)
            .when().delete(ACCOUNT_PATH)
            .then().statusCode(Status.NO_CONTENT.getStatusCode());

        final long remainingUsers = entityManager.createQuery(
                "SELECT count(u) FROM UserEntity u WHERE u.id = :userId", Long.class)
            .setParameter("userId", TestData.USER_ID)
            .getSingleResult();
        assertEquals(0, remainingUsers);
        assertAvatarObjectsRemoved(prefix);
    }

    @Test
    void deleteUser_rollbackKeepsAllAvatarObjects() throws IOException {
        final String prefix = uploadAvatar(createPng(Color.BLUE)).prefix();
        final IllegalStateException rollback = new IllegalStateException("Roll back account deletion");

        final IllegalStateException failure = assertThrows(IllegalStateException.class,
            () -> QuarkusTransaction.requiringNew().run(() -> {
                assertTrue(userController.deleteUser(ACTING_USER));
                throw rollback;
            }));

        assertSame(rollback, failure);
        assertEquals(prefix, activeAvatarKey());
        for (int size : SIZES) {
            assertTrue(storage.fileExists(objectKey(prefix, size)), "Missing avatar variant of size " + size);
        }
    }

    @Test
    void getAvatar_requiresAuthenticationAndSharedContext() throws IOException {
        uploadAvatar(createPng(Color.BLACK));

        given().queryParam("size", 64)
            .when().get(DOWNLOAD_PATH)
            .then().statusCode(Status.UNAUTHORIZED.getStatusCode());
        assertViewerStatus(Status.NOT_FOUND);
    }

    @Test
    void getAvatar_allowsTenantOfSameProjectOnly() throws IOException {
        uploadAvatar(createPng(Color.BLUE));
        insertProject(TestData.PROJECT_ID, TestData.PROJECT_TITLE);
        insertProjectMember(TestData.PROJECT_ID, TestData.USER_ID, "MANAGER");
        insertProject(TestData.PROJECT_ID_2, TestData.PROJECT_TITLE_2);
        insertRentalAgreement(TestData.AGREEMENT_ID_2, TestData.PROJECT_ID_2);
        insertTenant(TestData.TENANT_ID_2, TestData.AGREEMENT_ID_2, TestData.PROJECT_ID_2,
            TestData.USER_ID_2, TestData.USER_FIRST_NAME_2, TestData.USER_LAST_NAME_2, TestData.USER_EMAIL_2);
        assertViewerStatus(Status.NOT_FOUND);

        insertRentalAgreement(TestData.AGREEMENT_ID_1, TestData.PROJECT_ID);
        insertTenant(TestData.TENANT_ID_1, TestData.AGREEMENT_ID_1, TestData.PROJECT_ID,
            TestData.USER_ID_2, TestData.USER_FIRST_NAME_2, TestData.USER_LAST_NAME_2, TestData.USER_EMAIL_2);
        assertViewerStatus(Status.OK);
    }

    @Test
    void getAvatar_managerCanViewTenantOfSameProject() throws IOException {
        uploadAvatar(createPng(Color.GREEN));
        insertProject(TestData.PROJECT_ID, TestData.PROJECT_TITLE);
        insertProjectMember(TestData.PROJECT_ID, TestData.USER_ID_2, "MANAGER");
        insertRentalAgreement(TestData.AGREEMENT_ID_1, TestData.PROJECT_ID);
        insertTenant(TestData.TENANT_ID_1, TestData.AGREEMENT_ID_1, TestData.PROJECT_ID,
            TestData.USER_ID, TestData.USER_FIRST_NAME_1, TestData.USER_LAST_NAME_1, TestData.USER_EMAIL);
        assertViewerStatus(Status.OK);
    }

    @Test
    void getAvatar_allowsMembershipThroughProjectOrganization() throws IOException {
        uploadAvatar(createPng(Color.BLUE));
        setupTestProjects();
        setupTestOrganizations();
        assertViewerStatus(Status.NOT_FOUND);
        insertProjectOrganization(TestData.PROJECT_ID, TestData.ORGANIZATION_ID_3, "MANAGER");
        assertViewerStatus(Status.OK);
    }

    @Test
    void getAvatar_allowsMembersOfSameProject() throws IOException {
        uploadAvatar(createPng(Color.BLUE));
        setupTestProjects();
        insertProjectMember(TestData.PROJECT_ID, TestData.USER_ID_2, "STAFF");
        assertViewerStatus(Status.OK);
    }

    @Test
    void putAvatar_failedSecondWriteKeepsThePreviousAvatar() throws IOException {
        final UploadedAvatar active = uploadAvatar(createPng(Color.BLUE));
        final byte[] previous = readAvatar(64);

        final AtomicInteger attempts = new AtomicInteger();
        doAnswer(invocation -> {
            if (attempts.incrementAndGet() == 2) {
                throw new InternalServerErrorException("Simulated S3 write failure");
            }
            return invocation.callRealMethod();
        }).when(storage).putFile(anyString(), any(byte[].class), any(MediaType.class));

        given().cookie(owner).multiPart("file", "avatar.png", createPng(Color.MAGENTA), "image/png")
            .when().put(UPLOAD_PATH)
            .then().statusCode(Status.INTERNAL_SERVER_ERROR.getStatusCode());

        assertEquals(2, attempts.get());
        assertEquals(active.prefix(), activeAvatarKey());
        assertEquals(active.url(), profileAvatarUrl());
        assertArrayEquals(previous, readAvatar(64));
    }

    @Test
    void putAvatar_rejectsMissingFileAndUnsupportedImage() {
        given().cookie(owner).multiPart("description", "No file attached")
            .when().put(UPLOAD_PATH)
            .then().statusCode(Status.BAD_REQUEST.getStatusCode());
        given().cookie(owner)
            .multiPart("file", "avatar.png", "Not an image".getBytes(StandardCharsets.UTF_8), "image/png")
            .when().put(UPLOAD_PATH)
            .then().statusCode(Status.UNSUPPORTED_MEDIA_TYPE.getStatusCode());
    }

    private void assertViewerStatus(final Status status) {
        final Cookie viewer = buildAccessTokenCookie(TestData.USER_ID_2, TestData.USER_EMAIL_2,
            Duration.ofMinutes(10));
        given().cookie(viewer).queryParam("size", 128)
            .when().get(DOWNLOAD_PATH)
            .then().statusCode(status.getStatusCode());
    }

    private String profileAvatarUrl() {
        return given().cookie(owner)
            .when().get(ACCOUNT_PATH)
            .then().statusCode(Status.OK.getStatusCode())
            .extract().path("avatarUrl");
    }

    private record UploadedAvatar(String prefix, String url) {
    }

    private UploadedAvatar uploadAvatar(final byte[] image) {
        final String url = given().cookie(owner).multiPart("file", "avatar.png", image, "image/png")
            .when().put(UPLOAD_PATH)
            .then().statusCode(Status.OK.getStatusCode())
            .extract().path("avatarUrl");
        final String prefix = activeAvatarKey();
        assertNotNull(prefix);
        assertTrue(prefix.matches("users/" + TestData.USER_ID + "/avatar/[^/]+"));
        uploadedPrefixes.add(prefix);
        assertNotNull(url);
        assertTrue(url.matches(DOWNLOAD_PATH + "\\?size=128&v=[0-9]+"));
        return new UploadedAvatar(prefix, url);
    }

    private String activeAvatarKey() {
        return entityManager.createQuery("SELECT u.avatarKey FROM UserEntity u WHERE u.id = :userId", String.class)
            .setParameter("userId", TestData.USER_ID)
            .getSingleResult();
    }

    private byte[] readAvatar(final int size) {
        return given().cookie(owner).queryParam("size", size)
            .when().get(DOWNLOAD_PATH)
            .then().statusCode(Status.OK.getStatusCode()).contentType(WEBP)
            .extract().asByteArray();
    }

    private void assertAvatarObjectsRemoved(final String prefix) {
        for (int size : SIZES) {
            assertFalse(storage.fileExists(objectKey(prefix, size)), "Avatar variant still exists for size " + size);
        }
    }

    private static String objectKey(final String prefix, final int size) {
        return prefix + "-" + size + ".webp";
    }

    private static byte[] createPng(final Color color) throws IOException {
        final BufferedImage image = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(100, 0, 600, 600);
        graphics.dispose();

        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, "png", output));
        return output.toByteArray();
    }

}

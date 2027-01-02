package de.remsfal.service.control;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;
import jakarta.ws.rs.NotFoundException;

import org.jboss.logging.Logger;

import de.remsfal.common.entity.storage.FileStorage;
import de.remsfal.common.image.ImageProcessor;
import de.remsfal.common.image.ProcessedImage;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.model.UserModel;
import de.remsfal.service.control.event.UserEvent;
import de.remsfal.service.entity.dao.ProjectRepository;
import de.remsfal.service.entity.dao.UserRepository;
import de.remsfal.service.entity.dto.UserEntity;
import io.quarkus.narayana.jta.QuarkusTransaction;

@ApplicationScoped
public class UserAvatarController {

    private static final int[] SIZES = {64, 128, 512};

    @Inject
    ImageProcessor imageProcessor;

    @Inject
    FileStorage storage;

    @Inject
    UserRepository users;

    @Inject
    ProjectRepository projectRepository;

    @Inject
    Event<UserEvent> userEvent;

    @Inject
    Event<AvatarCleanup> avatarCleanup;

    @Inject
    Logger logger;

    public UserJson replaceAvatar(final UserModel user, final InputStream input) {
        final List<ProcessedImage> variants = imageProcessor.processSquareWebp(input, SIZES);
        final String prefix = "users/" + user.getId() + "/avatar/" + UUID.randomUUID();
        final AvatarChange change;
        try {
            change = QuarkusTransaction.requiringNew().call(() -> {
                final UserEntity entity = lockUser(user.getId());
                final String previousPrefix = entity.getAvatarKey();
                for (final ProcessedImage variant : variants) {
                    storage.putFile(key(prefix, variant.size(), variant.fileExtension()), variant.content(),
                        variant.contentType());
                }
                return new AvatarChange(changeAvatar(user, entity, prefix), previousPrefix);
            });
        } catch (RuntimeException failure) {
            deleteInactiveVariants(user.getId(), prefix);
            throw failure;
        }
        deleteInactiveVariants(user.getId(), change.previousPrefix());
        return change.profile();
    }

    public InputStream getAvatar(final UserModel user, final UUID userId, final int size) {
        if (!userId.equals(user.getId()) && !projectRepository.shareProject(user.getId(), userId)) {
            throw new NotFoundException();
        }
        final UserEntity entity = users.findByIdOptional(userId).orElseThrow(NotFoundException::new);
        if (entity.getAvatarKey() == null) {
            throw new NotFoundException();
        }
        return storage.downloadFile(key(entity.getAvatarKey(), size, "webp"));
    }

    @Transactional(TxType.REQUIRES_NEW)
    public void deleteAvatar(final UserModel user) {
        final UserEntity entity = lockUser(user.getId());
        final String prefix = entity.getAvatarKey();
        if (prefix != null) {
            changeAvatar(user, entity, null);
        }
        deleteAvatarAfterCommit(prefix);
    }

    void deleteAvatarAfterCommit(final String prefix) {
        if (prefix != null) {
            avatarCleanup.fire(new AvatarCleanup(prefix));
        }
    }

    void onAvatarCleanup(@Observes(during = TransactionPhase.AFTER_SUCCESS) final AvatarCleanup event) {
        deleteVariants(event.prefix());
    }

    private UserEntity lockUser(final UUID userId) {
        return users.findByIdOptional(userId, LockModeType.PESSIMISTIC_WRITE).orElseThrow(NotFoundException::new);
    }

    private UserJson changeAvatar(final UserModel user, final UserEntity entity, final String prefix) {
        entity.setAvatarKey(prefix);
        entity.setAvatarUpdatedAt(nextAvatarTimestamp(entity.getAvatarUpdatedAt()));
        final UserJson profile = UserJson.valueOf(entity);
        userEvent.fire(new UserEvent.Updated(profile, UserJson.valueOf(user)));
        return profile;
    }

    private static LocalDateTime nextAvatarTimestamp(final LocalDateTime previous) {
        final LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
        // The URL must change even when two uploads finish in the same millisecond.
        if (previous != null && !now.isAfter(previous)) {
            return previous.plus(1, ChronoUnit.MILLIS);
        }
        return now;
    }

    private void deleteInactiveVariants(final UUID userId, final String prefix) {
        if (prefix == null) {
            return;
        }
        try {
            QuarkusTransaction.requiringNew().run(() -> {
                final UserEntity entity = users.findById(userId, LockModeType.PESSIMISTIC_WRITE);
                if (entity == null || !prefix.equals(entity.getAvatarKey())) {
                    deleteVariants(prefix);
                }
            });
        } catch (RuntimeException failure) {
            logger.warnv(failure, "Could not remove inactive avatar variants at {0}", prefix);
        }
    }

    private void deleteVariants(final String prefix) {
        for (final int size : SIZES) {
            final String objectKey = key(prefix, size, "webp");
            try {
                storage.deleteFile(objectKey);
            } catch (RuntimeException failure) {
                logger.warnv(failure, "Could not remove inactive avatar variant {0}", objectKey);
            }
        }
    }

    private static String key(final String prefix, final int size, final String extension) {
        return prefix + "-" + size + "." + extension;
    }

    private record AvatarChange(UserJson profile, String previousPrefix) {
    }

    record AvatarCleanup(String prefix) {
    }
}

package de.remsfal.service.control;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.ws.rs.NotFoundException;

import org.jboss.logging.Logger;

import de.remsfal.common.entity.storage.FileStorage;
import de.remsfal.common.image.ImageProcessor;
import de.remsfal.common.image.ProcessedImage;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.model.UserModel;
import de.remsfal.service.control.event.UserEvent;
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
    Event<UserEvent> userEvent;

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
        if (!userId.equals(user.getId())) {
            throw new NotFoundException();
        }
        final UserEntity entity = users.findByIdOptional(userId).orElseThrow(NotFoundException::new);
        if (entity.getAvatarKey() == null) {
            throw new NotFoundException();
        }
        return storage.downloadFile(key(entity.getAvatarKey(), size, "webp"));
    }

    public void deleteAvatar(final UserModel user) {
        final String previousPrefix = QuarkusTransaction.requiringNew().call(() -> {
            final UserEntity entity = lockUser(user.getId());
            final String prefix = entity.getAvatarKey();
            if (prefix != null) {
                changeAvatar(user, entity, null);
            }
            return prefix;
        });
        deleteInactiveVariants(user.getId(), previousPrefix);
    }

    private UserEntity lockUser(final UUID userId) {
        return users.findByIdOptional(userId, LockModeType.PESSIMISTIC_WRITE).orElseThrow(NotFoundException::new);
    }

    private UserJson changeAvatar(final UserModel user, final UserEntity entity, final String prefix) {
        entity.setAvatarKey(prefix);
        entity.setAvatarUpdatedAt(LocalDateTime.now());
        final UserJson profile = UserJson.valueOf(entity);
        userEvent.fire(new UserEvent.Updated(profile, UserJson.valueOf(user)));
        return profile;
    }

    private void deleteInactiveVariants(final UUID userId, final String prefix) {
        if (prefix == null) {
            return;
        }
        try {
            QuarkusTransaction.requiringNew().run(() -> {
                final UserEntity entity = users.findById(userId, LockModeType.PESSIMISTIC_WRITE);
                if (entity == null || !prefix.equals(entity.getAvatarKey())) {
                    for (final int size : SIZES) {
                        storage.deleteFile(key(prefix, size, "webp"));
                    }
                }
            });
        } catch (RuntimeException failure) {
            logger.warnv(failure, "Could not remove inactive avatar variants at {0}", prefix);
        }
    }

    private static String key(final String prefix, final int size, final String extension) {
        return prefix + "-" + size + "." + extension;
    }

    private record AvatarChange(UserJson profile, String previousPrefix) {
    }
}

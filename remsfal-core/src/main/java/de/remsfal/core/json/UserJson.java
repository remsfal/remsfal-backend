package de.remsfal.core.json;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import de.remsfal.core.validation.PostValidation;
import jakarta.annotation.Nullable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.CustomerModel;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.validation.PhoneNumber;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Immutable
@ImmutableStyle
@Schema(description = "User information globally")
@JsonDeserialize(as = ImmutableUserJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public abstract class UserJson implements CustomerModel {

    @Null(groups = PostValidation.class)
    @Nullable
    @Schema(readOnly = true, required = true)
    @Override
    public abstract UUID getId();

    @Null
    @Nullable
    @Schema(readOnly = true)
    public abstract Set<UserContext> getUserContexts();

    @Null
    @Nullable
    @Schema(readOnly = true, description = "Versioned URL of the current 128 px avatar, if available")
    @Override
    public abstract String getAvatarUrl();

    @Email
    @Nullable
    @Size(max = 255, message = "The email cannot be longer than 255 characters")
    @Schema(readOnly = true, required = true, examples = {"user@example.com"})
    @Override
    public abstract String getEmail();

    @Nullable
    @Size(min = 3, max = 255, message = "The name must be between 3 and 255 characters")
    @Override
    public abstract String getFirstName();

    @Nullable
    @Size(min = 3, max = 255, message = "The name must be between 3 and 255 characters")
    @Override
    public abstract String getLastName();

    @Valid
    @Nullable
    @Override
    public abstract AddressJson getAddress();

    @Nullable
    @Override
    @PhoneNumber
    public abstract String getMobilePhoneNumber();

    @Nullable
    @Override
    @PhoneNumber
    public abstract String getBusinessPhoneNumber();

    @Nullable
    @Override
    @PhoneNumber
    public abstract String getPrivatePhoneNumber();

    @Size(max = 2, message = "Locale must be 2 characters long")
    @Nullable
    @Override
    public abstract String getLocale();

    @Nullable
    @Size(max = 255, message = "Place of birth cannot be longer than 255 characters")
    @Schema(examples = {"Berlin"})
    @Override
    public abstract String getPlaceOfBirth();

    @Nullable
    @Schema(examples = {"1990-01-01"})
    @Override
    public abstract LocalDate getDateOfBirth();

    @Nullable
    @Schema(examples = {"[\"test@example.com\", \"info@example.com\"]"})
    @Override
    public abstract List<
        @Email
        @Size(max = 255, message = "Each email cannot be longer than 255 characters")
        String> getAdditionalEmails();

    @Nullable
    @Null
    @Schema(readOnly = true, examples = {"[\"test@example.com\"]"})
    @Override
    public abstract List<String> getVerifiedAdditionalEmails();

    @Nullable
    @Null
    @Schema(readOnly = true)
    @Override
    public abstract LocalDate getRegisteredDate();

    @Nullable
    @Null
    @Schema(readOnly = true)
    @Override
    public abstract LocalDateTime getLastLoginDate();

    public static ImmutableUserJson valueOf(final CustomerModel model) {
        return ImmutableUserJson.builder()
                .id(model.getId())
                .email(model.getEmail())
                .active(model.isActive())
                .avatarUrl(model.getAvatarUrl())
                .firstName(model.getFirstName())
                .lastName(model.getLastName())
                .address(AddressJson.valueOf(model.getAddress()))
                .mobilePhoneNumber(model.getMobilePhoneNumber())
                .businessPhoneNumber(model.getBusinessPhoneNumber())
                .privatePhoneNumber(model.getPrivatePhoneNumber())
                .locale(model.getLocale())
                .placeOfBirth(model.getPlaceOfBirth())
                .dateOfBirth(model.getDateOfBirth())
                .additionalEmails(model.getAdditionalEmails())
                .verifiedAdditionalEmails(model.getVerifiedAdditionalEmails())
                .registeredDate(model.getRegisteredDate())
                .lastLoginDate(model.getLastLoginDate())
                .build();
    }

    public static UserJson valueOf(final CustomerModel model, final Set<UserContext> userContexts) {
        return UserJson.valueOf(model)
            .withUserContexts(userContexts);
    }

    /**
     * Builds a slim UserJson from a plain {@link UserModel}, which only exposes id, email and a
     * single combined name (split here into first/last) - unlike {@link #valueOf(CustomerModel)},
     * no address, phone numbers, or other profile fields are available to populate. A {@link CustomerModel}
     * passed as {@link UserModel} contributes its first and last name directly, still without the profile fields.
     * Returns null if no model is given, e.g. for the acting user of a system action.
     */
    public static UserJson valueOf(final UserModel model) {
        if (model == null) {
            return null;
        }
        if (model instanceof CustomerModel customer) {
            return ImmutableUserJson.builder()
                .id(customer.getId())
                .email(customer.getEmail())
                .firstName(customer.getFirstName())
                .lastName(customer.getLastName())
                .build();
        }
        final ImmutableUserJson.Builder builder = ImmutableUserJson.builder();
        if (model.getId() != null) {
            builder.id(model.getId());
        }
        if (model.getEmail() != null) {
            builder.email(model.getEmail());
        }
        final String name = model.getName();
        if (name != null) {
            final String[] parts = name.split(" ", 2);
            builder.firstName(parts[0]);
            if (parts.length > 1) {
                builder.lastName(parts[1]);
            }
        }
        return builder.build();
    }

}

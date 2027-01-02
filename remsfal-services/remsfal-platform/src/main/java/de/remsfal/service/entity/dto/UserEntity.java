package de.remsfal.service.entity.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import java.util.Objects;
import java.util.Collections;
import java.util.Set;
import java.util.List;
import java.util.HashSet;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;

import org.hibernate.annotations.Formula;

import de.remsfal.core.model.CustomerModel;
import de.remsfal.service.entity.dto.superclass.AbstractEntity;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@NamedQuery(name = "UserEntity.updateAuthenticatedAt",
    query = "update UserEntity user set user.authenticatedAt = :timestamp where user.id = :id")
@NamedQuery(name = "UserEntity.deleteById",
    query = "delete from UserEntity user where user.id = :id")
@NamedQuery(name = "UserEntity.findByIdWithAdditionalEmails",
    query = "select u from UserEntity u left join fetch u.additionalEmails where u.id = :id ")
@Entity
@Table(name = "users")
public class UserEntity extends AbstractEntity implements CustomerModel {

    /** A user is active as soon as at least one external identity is linked (see AccountLinking.md). */
    @Formula("(exists (select 1 from user_identities ui where ui.user_id = id))")
    private boolean active;

    @Email
    @Column(name = "email", nullable = false, unique = true)
    private String email;

    @Column(name = "authenticated_at")
    private LocalDateTime authenticatedAt;

    /** Shared storage prefix of the active avatar, without a size or file extension. */
    @Column(name = "avatar_key")
    private String avatarKey;

    /** Time of the last avatar change, including removal. */
    @Column(name = "avatar_updated_at")
    private LocalDateTime avatarUpdatedAt;

    @Column(name = "first_name")
    private String firstName;

    @Column(name = "last_name")
    private String lastName;

    @OneToOne(cascade = CascadeType.ALL, fetch = FetchType.EAGER)
    @JoinColumn(name = "address_id", referencedColumnName = "id", columnDefinition = "uuid")
    private AddressEntity address;

    @Column(name = "mobile_phone_number")
    private String mobilePhoneNumber;

    @Column(name = "business_phone_number")
    private String businessPhoneNumber;

    @Column(name = "private_phone_number")
    private String privatePhoneNumber;

    @Column(name = "locale")
    private String locale;

    @Column(name = "place_of_birth")
    private String placeOfBirth;

    @Column(name = "date_of_birth", columnDefinition = "date")
    private LocalDate dateOfBirth;

    @OneToMany(mappedBy = "user")
    private Set<ProjectMembershipEntity> memberships;

    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<AdditionalEmailEntity> additionalEmails = new HashSet<>();

    @Override
    public Boolean isActive() {
        return active;
    }

    /**
     * Marks this already loaded entity as active after an identity has been linked to it.
     * The formula is only evaluated when the entity is loaded from the database.
     */
    public void markActive() {
        this.active = true;
    }

    @Override
    public String getEmail() {
        return email;
    }

    public void setEmail(final String email) {
        this.email = email == null ? null : email.trim().toLowerCase();
    }

    public LocalDateTime getAuthenticatedAt() {
        return authenticatedAt;
    }

    public void setAuthenticatedAt(final LocalDateTime authenticatedAt) {
        this.authenticatedAt = authenticatedAt;
    }

    public String getAvatarKey() {
        return avatarKey;
    }

    public void setAvatarKey(final String avatarKey) {
        this.avatarKey = avatarKey;
    }

    public LocalDateTime getAvatarUpdatedAt() {
        return avatarUpdatedAt;
    }

    public void setAvatarUpdatedAt(final LocalDateTime avatarUpdatedAt) {
        this.avatarUpdatedAt = avatarUpdatedAt;
    }

    @Override
    public String getAvatarUrl() {
        if (avatarKey == null || avatarUpdatedAt == null) {
            return null;
        }
        final long version = avatarUpdatedAt.toInstant(ZoneOffset.UTC).toEpochMilli();
        return "/api/v1/users/" + getId() + "/avatar?size=128&v=" + version;
    }

    @Override
    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    @Override
    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    @Override
    public AddressEntity getAddress() {
        return address;
    }

    public void setAddress(AddressEntity address) {
        this.address = address;
    }

    @Override
    public String getMobilePhoneNumber() {
        return mobilePhoneNumber;
    }

    public void setMobilePhoneNumber(String mobilePhoneNumber) {
        if (mobilePhoneNumber != null && mobilePhoneNumber.isBlank()) {
            this.mobilePhoneNumber = null;
        } else {
            this.mobilePhoneNumber = mobilePhoneNumber;
        }
    }

    @Override
    public String getBusinessPhoneNumber() {
        return businessPhoneNumber;
    }

    public void setBusinessPhoneNumber(String businessPhoneNumber) {
        if (businessPhoneNumber != null && businessPhoneNumber.isBlank()) {
            this.businessPhoneNumber = null;
        } else {
            this.businessPhoneNumber = businessPhoneNumber;
        }
    }

    @Override
    public String getPrivatePhoneNumber() {
        return privatePhoneNumber;
    }

    public void setPrivatePhoneNumber(String privatePhoneNumber) {
        if (privatePhoneNumber != null && privatePhoneNumber.isBlank()) {
            this.privatePhoneNumber = null;
        } else {
            this.privatePhoneNumber = privatePhoneNumber;
        }
    }

    @Override
    public String getLocale() {
        return locale;
    }

    public void setLocale(String locale) {
        this.locale = locale;
    }

    @Override
    public String getPlaceOfBirth() {
        return placeOfBirth;
    }

    public void setPlaceOfBirth(String placeOfBirth) {
        this.placeOfBirth = placeOfBirth;
    }

    @Override
    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public Set<ProjectMembershipEntity> getMemberships() {
        return memberships;
    }

    public void setMemberships(final Set<ProjectMembershipEntity> memberships) {
        this.memberships = memberships;
    }

    @Override
    public LocalDate getRegisteredDate() {
        return this.getCreatedAt().toLocalDate();
    }

    @Override
    public LocalDateTime getLastLoginDate() {
        return authenticatedAt;
    }

    public void setAdditionalEmails(Set<AdditionalEmailEntity> additionalEmails) {
        this.additionalEmails = additionalEmails;
    }

    @Override
    public List<String> getAdditionalEmails() {
        if (additionalEmails == null || additionalEmails.isEmpty()) {
            return Collections.emptyList();
        }
        return additionalEmails.stream()
                .map(AdditionalEmailEntity::getEmail)
                .toList();
    }

    @Override
    public List<String> getVerifiedAdditionalEmails() {
        if (additionalEmails == null || additionalEmails.isEmpty()) {
            return Collections.emptyList();
        }
        return additionalEmails.stream()
                .filter(AdditionalEmailEntity::isVerified)
                .map(AdditionalEmailEntity::getEmail)
                .toList();
    }

    public Set<AdditionalEmailEntity> getAdditionalEmailEntities() {
        return additionalEmails;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o instanceof UserEntity e) {
            return super.equals(e)
                && Objects.equals(email, e.email)
                && Objects.equals(firstName, e.firstName)
                && Objects.equals(lastName, e.lastName)
                && Objects.equals(address, e.address)
                && Objects.equals(mobilePhoneNumber, e.mobilePhoneNumber)
                && Objects.equals(businessPhoneNumber, e.businessPhoneNumber)
                && Objects.equals(privatePhoneNumber, e.privatePhoneNumber)
                && Objects.equals(locale, e.locale);
        }
        return false;
    }

}

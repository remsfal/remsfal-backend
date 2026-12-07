package de.remsfal.service.entity.dto;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.NamedStatement;
import jakarta.persistence.Table;
import de.remsfal.core.model.project.ProjectMemberModel;
import de.remsfal.service.entity.dto.embeddable.ProjectMembershipKey;
import de.remsfal.common.entity.MetaDataEntity;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Entity
@NamedQuery(name = "ProjectMembershipEntity.findByUserId",
    query = "SELECT m FROM ProjectMembershipEntity m WHERE m.user.id = :userId")
@NamedQuery(name = "ProjectMembershipEntity.findByProjectIdAndUserId",
    query = "SELECT m FROM ProjectMembershipEntity m WHERE m.project.id = :projectId AND m.user.id = :userId")
@NamedQuery(name = "ProjectMembershipEntity.countByUserId",
    query = "SELECT count(m) FROM ProjectMembershipEntity m WHERE m.user.id = :userId")
@NamedStatement(name = "ProjectMembershipEntity.removeByProjectIdAndUserId",
    statement = "DELETE FROM ProjectMembershipEntity m WHERE m.project.id = :projectId AND m.user.id = :userId")
@Table(name = "project_memberships")
public class ProjectMembershipEntity extends MetaDataEntity implements ProjectMemberModel {

    @EmbeddedId
    private ProjectMembershipKey id = new ProjectMembershipKey();

    @ManyToOne
    @MapsId("projectId")
    @JoinColumn(name = "project_id", columnDefinition = "uuid")
    ProjectEntity project;
    
    @ManyToOne
    @MapsId("userId")
    @JoinColumn(name = "user_id", columnDefinition = "uuid")
    UserEntity user;
    
    @Column(name = "member_role")
    @Enumerated(EnumType.STRING)
    private MemberRole role;

    @Override
    public UUID getId() {
        return user.getId();
    }

    public ProjectEntity getProject() {
        return project;
    }

    public void setProject(ProjectEntity project) {
        this.project = project;
    }

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
    }

    @Override
    public MemberRole getRole() {
        return role;
    }

    public void setRole(MemberRole role) {
        this.role = role;
    }

    @Override
    public String getEmail() {
        return user.getEmail();
    }

    @Override
    public String getName() {
        return user.getName();
    }

    @Override
    public Boolean isActive() {
        return user.isActive();
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        if (!(o instanceof ProjectMembershipEntity)) {
            return false;
        }
        final ProjectMembershipEntity entity = (ProjectMembershipEntity) o;
        return Objects.equals(project, entity.project) &&
            Objects.equals(user, entity.user) &&
            Objects.equals(role, entity.role);
    }

    public String toString() {
        final StringBuilder sb = new StringBuilder("ProjectMembershipEntity: {");
        sb.append("id=").append(getId()).append(", ");
        sb.append("email=").append(getEmail()).append(", ");
        sb.append("name=").append(getName()).append(", ");
        sb.append("role=").append(getRole());
        return sb.append("}").toString();
    }

}

package com.softmax.convo.repository;

import com.softmax.convo.model.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WorkspaceRepository extends JpaRepository<Workspace, Long> {

    Optional<Workspace> findByWorkspaceCodeIgnoreCase(String workspaceCode);

    boolean existsByWorkspaceCodeIgnoreCase(String workspaceCode);

    List<Workspace> findByIdInOrderByUpdatedAtDesc(Collection<Long> ids);

    List<Workspace> findByWorkspaceCodeContainingIgnoreCaseOrNameContainingIgnoreCaseOrCategoryContainingIgnoreCaseOrLocationContainingIgnoreCase(
            String code,
            String name,
            String category,
            String location
    );

    List<Workspace> findByLatitudeIsNotNullAndLongitudeIsNotNullOrderByUpdatedAtDesc();

    List<Workspace> findByIsPublicTrueAndShowOnMapTrueAndLatitudeIsNotNullAndLongitudeIsNotNullOrderByUpdatedAtDesc();
}

package com.sems.repository;

import com.sems.entity.MlModelMetadata;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MlModelMetadataRepository extends JpaRepository<MlModelMetadata, Long> {

    Optional<MlModelMetadata> findTopByOrganizationIdAndBranchIdAndModelTypeAndStatusOrderByModelVersionDesc(
            Long organizationId, Long branchId, String modelType, MlModelMetadata.ModelStatus status);

    Optional<MlModelMetadata> findTopByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
            Long organizationId, Long branchId, String modelType);

    List<MlModelMetadata> findByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
            Long organizationId, Long branchId, String modelType);

    List<MlModelMetadata> findByOrganizationIdAndModelTypeAndStatusOrderByLastTrainedAtDesc(
            Long organizationId, String modelType, MlModelMetadata.ModelStatus status);
}

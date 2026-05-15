package com.example.mqdemo.domain.repository;

import com.example.mqdemo.domain.entity.BusinessFacilityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BusinessFacilityRepository extends JpaRepository<BusinessFacilityEntity, UUID> {

    List<BusinessFacilityEntity> findAllByExternalFacilityIdIn(Collection<String> externalFacilityIds);

    Optional<BusinessFacilityEntity> findByExternalFacilityId(String externalFacilityId);
}

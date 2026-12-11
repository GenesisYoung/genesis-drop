package com.genesis_young.genesis_drop.user.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.genesis_young.genesis_drop.user.entity.PairingRequest;

public interface PairingRequestRepository extends JpaRepository<PairingRequest, String> {

    Optional<PairingRequest> findByCodeHash(String codeHash);

    @Modifying
    @Query("delete from PairingRequest p where p.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}

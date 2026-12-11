package com.genesis_young.genesis_drop.user.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;

public interface PasskeyCredentialRepository extends JpaRepository<PasskeyCredential, String> {

    List<PasskeyCredential> findByUserIdOrderByCreatedAtAsc(Long userId);

    /** A device may be linked to several credentials (or none). */
    List<PasskeyCredential> findByDeviceId(String deviceId);

    Optional<PasskeyCredential> findByCredentialIdAndUserId(String credentialId, Long userId);

    boolean existsByUserId(Long userId);

    long countByUserId(Long userId);

    /** Unlink (not delete) credentials from a revoked device: passkeys are account-level. */
    @Modifying
    @Query("update PasskeyCredential c set c.deviceId = null where c.deviceId = :deviceId")
    int unlinkDevice(@Param("deviceId") String deviceId);
}

package com.genesis_young.genesis_drop.user.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.genesis_young.genesis_drop.user.entity.RecoveryCode;

public interface RecoveryCodeRepository extends JpaRepository<RecoveryCode, Long> {

    List<RecoveryCode> findByUserIdAndUsedAtIsNull(Long userId);

    long countByUserIdAndUsedAtIsNull(Long userId);

    List<RecoveryCode> findByUserIdOrderByCreatedAtDesc(Long userId);

    @Modifying
    @Query("delete from RecoveryCode r where r.userId = :userId")
    int deleteAllForUser(@Param("userId") Long userId);
}

package com.genesis_young.genesis_drop.user.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.user.entity.AuditEvent;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    List<AuditEvent> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);
}

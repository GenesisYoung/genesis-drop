package com.genesis_young.genesis_drop.user.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;

public interface PasskeyCredentialRepository extends JpaRepository<PasskeyCredential, String> {

    List<PasskeyCredential> findByUserId(Long userId);

    Optional<PasskeyCredential> findByDeviceId(String deviceId);

    boolean existsByUserId(Long userId);

    void deleteByDeviceId(String deviceId);
}

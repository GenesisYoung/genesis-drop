package com.genesis_young.genesis_drop.storage.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.storage.entity.IncommingTransfer;

public interface ImcommingTransferRepository extends JpaRepository<IncommingTransfer, Long> {

    Optional<IncommingTransfer> findByToDeviceIdAndFileName(String deviceId, String fileName);

}

package com.genesis_young.genesis_drop.transfer.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.transfer.entity.TransferRecord;

public interface TransferRecordRepository extends JpaRepository<TransferRecord, Long> {

    List<TransferRecord> findByUserIdOrderByStartTimeDesc(Long userId);

    Optional<TransferRecord> findByIncomingTransferId(Long incomingTransferId);
}

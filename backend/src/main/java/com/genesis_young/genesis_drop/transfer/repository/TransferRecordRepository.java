package com.genesis_young.genesis_drop.transfer.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.transfer.entity.TransferRecord;

public interface TransferRecordRepository extends JpaRepository<TransferRecord, Long> {

}

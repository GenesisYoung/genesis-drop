package com.genesis_young.genesis_drop.transfer.entity;

/**
 * TransferStatus
 */
public enum TransferStatus {
    PENDING(0),
    IN_PROGRESS(1),
    COMPLETED(2),
    FAILED(3),
    CANCELED(4);

    private final int value;

    public int getValue() {
        return value;
    }

    TransferStatus(int value) {
        this.value = value;
    }
}

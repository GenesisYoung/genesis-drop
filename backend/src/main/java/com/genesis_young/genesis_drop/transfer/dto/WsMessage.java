package com.genesis_young.genesis_drop.transfer.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class WsMessage {
    /** Message type: PING, PONG, DEVICE_PRESENCE, TRANSFER_META, TRANSFER_ABORT, TRANSFER_COMPLETE, PENDING_TRANSFERS, SYSTEM */
    private String type;
    /** Target device id for point-to-point pushes */
    private String toDeviceId;
    /** Business payload */
    private Object data;

    public static WsMessage of(String type, Object data) {
        return new WsMessage(type, null, data);
    }

    public static WsMessage of(String type, String toDeviceId, Object data) {
        return new WsMessage(type, toDeviceId, data);
    }
}

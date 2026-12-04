package com.genesis_young.genesis_drop.transfer.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class WsMessage {
    /** 消息类型：PING, PONG, CHAT, SYSTEM 等 */
    private String type;
    /** 目标用户ID（点对点推送时使用） */
    private String toUserId;
    /** 实际业务载荷 */
    private Object data;
}

package com.genesis_young.genesis_drop.transfer.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.transfer.service.WsTicketService;
import com.genesis_young.genesis_drop.transfer.service.WsTicketService.IssuedTicket;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.security.DeviceProofInterceptor;
import com.genesis_young.genesis_drop.user.security.RequireDeviceProof;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/ws")
public class WsTicketController {
    private final WsTicketService ticketService;

    public WsTicketController(WsTicketService ticketService) {
        this.ticketService = ticketService;
    }

    /** A 30-second, single-use ticket for {@code /ws?ticket=...}. Needs a device proof. */
    @PostMapping("/ticket")
    @RequireDeviceProof
    public IssuedTicket ticket(HttpServletRequest request) {
        return ticketService.issue(AuthInterceptor.requirePrincipal(request).userId(),
                DeviceProofInterceptor.provenDeviceId(request));
    }
}

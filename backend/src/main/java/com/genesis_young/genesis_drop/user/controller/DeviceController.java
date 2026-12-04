package com.genesis_young.genesis_drop.user.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.genesis_young.genesis_drop.user.dto.DeviceRequest;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;
import com.genesis_young.genesis_drop.user.service.DeviceService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @GetMapping
    public List<DeviceResponse> list(HttpServletRequest request) {
        User user = AuthInterceptor.requireUser(request);
        return deviceService.listForUser(user.getId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DeviceResponse register(HttpServletRequest request, @Valid @RequestBody DeviceRequest body) {
        User user = AuthInterceptor.requireUser(request);
        return deviceService.register(user.getId(), body);
    }

    @DeleteMapping("/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(HttpServletRequest request, @PathVariable String deviceId) {
        User user = AuthInterceptor.requireUser(request);
        deviceService.deleteOwnedDevice(deviceId, user.getId());
    }
}

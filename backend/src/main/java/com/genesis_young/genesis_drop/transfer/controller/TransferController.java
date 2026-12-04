package com.genesis_young.genesis_drop.transfer.controller;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.genesis_young.genesis_drop.transfer.dto.TransferResponse;
import com.genesis_young.genesis_drop.transfer.service.TransferService;
import com.genesis_young.genesis_drop.transfer.service.TransferService.DownloadPayload;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.security.AuthInterceptor;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TransferResponse transfer(
            HttpServletRequest request,
            @RequestParam String fromDeviceId,
            @RequestParam String toDeviceId,
            @RequestParam("file") MultipartFile file) throws IOException {
        User user = AuthInterceptor.requireUser(request);
        return transferService.transfer(user.getId(), fromDeviceId, toDeviceId, file);
    }

    @GetMapping("/pending")
    public List<TransferResponse> pending(
            HttpServletRequest request,
            @RequestParam String deviceId) {
        User user = AuthInterceptor.requireUser(request);
        return transferService.listPendingForDevice(user.getId(), deviceId);
    }

    @GetMapping("/history")
    public List<TransferResponse> history(HttpServletRequest request) {
        User user = AuthInterceptor.requireUser(request);
        return transferService.listHistory(user.getId());
    }

    @GetMapping("/incoming/{incomingId}/download")
    public ResponseEntity<Resource> download(
            HttpServletRequest request,
            @PathVariable Long incomingId) throws IOException {
        User user = AuthInterceptor.requireUser(request);
        DownloadPayload payload = transferService.downloadIncoming(user.getId(), incomingId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.fileName() + "\"")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .contentLength(payload.contentLength())
                .body(payload.resource());
    }

    @PostMapping("/incoming/{incomingId}/push")
    public Map<String, String> push(
            HttpServletRequest request,
            @PathVariable Long incomingId) throws IOException {
        User user = AuthInterceptor.requireUser(request);
        transferService.pushIncomingOverSocket(user.getId(), incomingId);
        return Map.of("status", "pushed");
    }

    @DeleteMapping("/incoming/{incomingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteIncoming(HttpServletRequest request, @PathVariable Long incomingId) {
        User user = AuthInterceptor.requireUser(request);
        transferService.deleteIncoming(user.getId(), incomingId);
    }

    @DeleteMapping("/history/{recordId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteHistory(HttpServletRequest request, @PathVariable Long recordId) {
        User user = AuthInterceptor.requireUser(request);
        transferService.deleteHistoryRecord(user.getId(), recordId);
    }
}

package com.genesis_young.genesis_drop.transfer.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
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
import com.genesis_young.genesis_drop.user.security.DeviceProofInterceptor;
import com.genesis_young.genesis_drop.user.security.RequireDeviceProof;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    /** The sender is the device proven by X-Device-Proof; fromDeviceId (if sent) must match it. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequireDeviceProof
    public TransferResponse transfer(
            HttpServletRequest request,
            @RequestParam(required = false) String fromDeviceId,
            @RequestParam String toDeviceId,
            @RequestParam("file") MultipartFile file) throws IOException {
        User user = AuthInterceptor.requireUser(request);
        String proven = provenDevice(request, fromDeviceId);
        return transferService.transfer(user.getId(), proven, toDeviceId, file);
    }

    @GetMapping("/pending")
    @RequireDeviceProof
    public List<TransferResponse> pending(
            HttpServletRequest request,
            @RequestParam(required = false) String deviceId) {
        User user = AuthInterceptor.requireUser(request);
        return transferService.listPendingForDevice(user.getId(), provenDevice(request, deviceId));
    }

    @GetMapping("/history")
    public List<TransferResponse> history(HttpServletRequest request) {
        User user = AuthInterceptor.requireUser(request);
        return transferService.listHistory(user.getId());
    }

    @GetMapping("/incoming/{incomingId}/download")
    @RequireDeviceProof
    public ResponseEntity<Resource> download(
            HttpServletRequest request,
            @PathVariable Long incomingId) throws IOException {
        User user = AuthInterceptor.requireUser(request);
        DownloadPayload payload = transferService.downloadIncoming(user.getId(),
                DeviceProofInterceptor.provenDeviceId(request), incomingId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(payload.fileName(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .contentLength(payload.contentLength())
                .body(payload.resource());
    }

    @PostMapping("/incoming/{incomingId}/push")
    @RequireDeviceProof
    public Map<String, String> push(
            HttpServletRequest request,
            @PathVariable Long incomingId) throws IOException {
        User user = AuthInterceptor.requireUser(request);
        transferService.pushIncomingOverSocket(user.getId(), DeviceProofInterceptor.provenDeviceId(request),
                incomingId);
        return Map.of("status", "pushed");
    }

    @DeleteMapping("/incoming/{incomingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteIncoming(HttpServletRequest request, @PathVariable Long incomingId) {
        User user = AuthInterceptor.requireUser(request);
        transferService.deleteIncoming(user.getId(), incomingId);
    }

    private static String provenDevice(HttpServletRequest request, String claimed) {
        String proven = DeviceProofInterceptor.provenDeviceId(request);
        if (claimed != null && !claimed.isBlank() && !claimed.equals(proven)) {
            throw new IllegalArgumentException("Device id does not match the device proof");
        }
        return proven;
    }

    @DeleteMapping("/history/{recordId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteHistory(HttpServletRequest request, @PathVariable Long recordId) {
        User user = AuthInterceptor.requireUser(request);
        transferService.deleteHistoryRecord(user.getId(), recordId);
    }
}

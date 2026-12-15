package com.genesis_young.genesis_drop.transfer.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.genesis_young.genesis_drop.config.TransferProperties;
import com.genesis_young.genesis_drop.storage.entity.IncommingTransfer;
import com.genesis_young.genesis_drop.storage.repository.ImcommingTransferRepository;
import com.genesis_young.genesis_drop.transfer.dto.TransferResponse;
import com.genesis_young.genesis_drop.transfer.dto.WsMessage;
import com.genesis_young.genesis_drop.transfer.entity.TransferRecord;
import com.genesis_young.genesis_drop.transfer.entity.TransferStatus;
import com.genesis_young.genesis_drop.transfer.repository.TransferRecordRepository;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.service.DeviceService;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class TransferService {
    private final DeviceService deviceService;
    private final ImcommingTransferRepository incomingTransferRepository;
    private final TransferRecordRepository transferRecordRepository;
    private final SocketService socketService;
    private final TransferProperties transferProperties;
    /**
     * One live delivery at a time per receiving device. META, the binary frame and
     * COMPLETE/ABORT stay together, so two files cannot be saved under each other's names.
     */
    private final ConcurrentHashMap<String, Object> liveLocks = new ConcurrentHashMap<>();

    public TransferService(
            DeviceService deviceService,
            ImcommingTransferRepository incomingTransferRepository,
            TransferRecordRepository transferRecordRepository,
            SocketService socketService,
            TransferProperties transferProperties) {
        this.deviceService = deviceService;
        this.incomingTransferRepository = incomingTransferRepository;
        this.transferRecordRepository = transferRecordRepository;
        this.socketService = socketService;
        this.transferProperties = transferProperties;
    }

    @PostConstruct
    void ensureTempDir() throws IOException {
        Files.createDirectories(transferProperties.tempDir());
    }

    @Transactional
    public TransferResponse transfer(Long userId, String fromDeviceId, String toDeviceId, MultipartFile file)
            throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File is required");
        }
        Device from = deviceService.requireOwnedDevice(fromDeviceId, userId);
        Device to = deviceService.requireOwnedDevice(toDeviceId, userId);
        if (from.getId().equals(to.getId())) {
            throw new IllegalArgumentException("Cannot transfer a file to the same device");
        }

        String fileName = sanitizeFileName(file.getOriginalFilename());
        Instant now = Instant.now();

        boolean online = socketService.isOnline(to.getId());
        if (online && fitsRealtime(file.getSize())) {
            return deliverRealtime(userId, from, to, file, fileName, now);
        }
        TransferResponse staged = stageOffline(userId, from, to, file, fileName, now);
        if (online) {
            // Too large to push through the socket: tell the receiver it is waiting.
            socketService.sendPendingTransfers(to.getId(), incomingTransferRepository
                    .findByToDeviceIdAndDeliveredFalseAndExpiresAtAfter(to.getId(), Instant.now()));
        }
        return staged;
    }

    private boolean fitsRealtime(long size) {
        return size <= transferProperties.realtimeMaxSize().toBytes();
    }

    private TransferResponse deliverRealtime(
            Long userId, Device from, Device to, MultipartFile file, String fileName, Instant now) throws IOException {
        byte[] bytes = file.getBytes();
        TransferRecord saved = transferRecordRepository.save(TransferRecord.builder()
                .userId(userId)
                .fileName(fileName)
                .fileSize(file.getSize())
                .sourceDeviceId(from.getId())
                .targetDeviceId(to.getId())
                .transferStatus(TransferStatus.IN_PROGRESS)
                .deliveryMode("realtime")
                .startTime(now)
                .build());

        Map<String, Object> meta = Map.of(
                "transferId", saved.getId(),
                "fileName", fileName,
                "fileSize", file.getSize(),
                "contentType", file.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE
                        : file.getContentType(),
                "fromDeviceId", from.getId(),
                "fromDeviceName", from.getDeviceName());

        boolean delivered = pushLive(to.getId(), meta, bytes, () -> {
            saved.setTransferStatus(TransferStatus.COMPLETED);
            saved.setEndTime(Instant.now());
            transferRecordRepository.save(saved);
        });
        if (delivered) {
            return TransferResponse.from(saved, null);
        }

        // Receiver dropped mid-flight — fall back to staged storage.
        log.warn("Realtime delivery to {} failed; staging file", to.getId());
        return stageOffline(userId, from, to, file, fileName, now, saved);
    }

    /**
     * Sends one live file as TRANSFER_META, bytes, then TRANSFER_COMPLETE, without
     * another live file to the same device slipping between them. When the bytes
     * cannot be sent, TRANSFER_ABORT is sent before the lock is released.
     */
    private boolean pushLive(String deviceId, Map<String, Object> meta, byte[] bytes, Runnable beforeComplete) {
        Object transferId = meta.get("transferId");
        String fileName = String.valueOf(meta.get("fileName"));
        synchronized (liveLock(deviceId)) {
            if (!socketService.sendToDevice(deviceId, WsMessage.of("TRANSFER_META", meta))) {
                return false;
            }
            if (!socketService.sendBinaryToDevice(deviceId, bytes)) {
                socketService.sendToDevice(deviceId,
                        WsMessage.of("TRANSFER_ABORT", framePayload(transferId, fileName)));
                return false;
            }
            beforeComplete.run();
            socketService.sendToDevice(deviceId,
                    WsMessage.of("TRANSFER_COMPLETE", framePayload(transferId, fileName)));
            return true;
        }
    }

    private static Map<String, Object> framePayload(Object transferId, String fileName) {
        if (transferId == null) {
            return Map.of("fileName", fileName);
        }
        return Map.of("transferId", transferId, "fileName", fileName);
    }

    private Object liveLock(String deviceId) {
        return liveLocks.computeIfAbsent(deviceId, id -> new Object());
    }

    private TransferResponse stageOffline(
            Long userId, Device from, Device to, MultipartFile file, String fileName, Instant now) throws IOException {
        return stageOffline(userId, from, to, file, fileName, now, null);
    }

    private TransferResponse stageOffline(
            Long userId,
            Device from,
            Device to,
            MultipartFile file,
            String fileName,
            Instant now,
            TransferRecord existing) throws IOException {
        Path stored = storeMultipart(file);
        Instant expiresAt = now.plus(transferProperties.retention());

        IncommingTransfer incoming = IncommingTransfer.builder()
                .fromDeviceId(from.getId())
                .toDeviceId(to.getId())
                .fileName(fileName)
                .fileSize(file.getSize())
                .filePath(stored.toAbsolutePath().toString())
                .contentType(file.getContentType())
                .createdAt(now)
                .expiresAt(expiresAt)
                .delivered(false)
                .build();
        incoming = incomingTransferRepository.save(incoming);

        TransferRecord record = existing != null ? existing
                : TransferRecord.builder()
                        .userId(userId)
                        .fileName(fileName)
                        .fileSize(file.getSize())
                        .sourceDeviceId(from.getId())
                        .targetDeviceId(to.getId())
                        .startTime(now)
                        .build();
        record.setDeliveryMode("staged");
        record.setTransferStatus(TransferStatus.PENDING);
        record.setIncomingTransferId(incoming.getId());
        record.setEndTime(null);
        record = transferRecordRepository.save(record);

        return TransferResponse.from(record, expiresAt);
    }

    @Transactional(readOnly = true)
    public List<TransferResponse> listPendingForDevice(Long userId, String deviceId) {
        deviceService.requireOwnedDevice(deviceId, userId);
        return incomingTransferRepository
                .findByToDeviceIdAndDeliveredFalseAndExpiresAtAfter(deviceId, Instant.now())
                .stream()
                .map(TransferResponse::pending)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TransferResponse> listHistory(Long userId) {
        return transferRecordRepository.findByUserIdOrderByStartTimeDesc(userId).stream()
                .map(record -> TransferResponse.from(record, null))
                .toList();
    }

    public record DownloadPayload(Resource resource, String fileName, String contentType, long contentLength) {
    }

    /** Only the receiving device (proven by its device key) may download a staged file. */
    @Transactional
    public DownloadPayload downloadIncoming(Long userId, String deviceId, Long incomingId) throws IOException {
        IncommingTransfer incoming = requireIncomingFor(userId, deviceId, incomingId);
        if (incoming.isDelivered()) {
            throw new IllegalArgumentException("Transfer already delivered");
        }
        if (incoming.getExpiresAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("Transfer has expired");
        }

        Path path = Path.of(incoming.getFilePath());
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("Stored file is missing");
        }

        incoming.setDelivered(true);
        incomingTransferRepository.save(incoming);
        transferRecordRepository.findByIncomingTransferId(incoming.getId()).ifPresent(record -> {
            record.setTransferStatus(TransferStatus.COMPLETED);
            record.setEndTime(Instant.now());
            transferRecordRepository.save(record);
        });

        String contentType = incoming.getContentType() == null
                ? MediaType.APPLICATION_OCTET_STREAM_VALUE
                : incoming.getContentType();
        return new DownloadPayload(
                new FileSystemResource(path),
                incoming.getFileName(),
                contentType,
                incoming.getFileSize());
    }

    /** Push a staged file over the live socket when the receiver is online. */
    @Transactional
    public void pushIncomingOverSocket(Long userId, String deviceId, Long incomingId) throws IOException {
        IncommingTransfer incoming = requireIncomingFor(userId, deviceId, incomingId);
        if (!socketService.isOnline(incoming.getToDeviceId())) {
            throw new IllegalStateException("Receiving device is offline");
        }
        if (incoming.getExpiresAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("Transfer has expired");
        }
        if (!fitsRealtime(incoming.getFileSize())) {
            throw new IllegalArgumentException("This file is too large to push; download it instead");
        }

        byte[] bytes = Files.readAllBytes(Path.of(incoming.getFilePath()));
        Map<String, Object> meta = Map.of(
                "transferId", incoming.getId(),
                "incomingTransferId", incoming.getId(),
                "fileName", incoming.getFileName(),
                "fileSize", incoming.getFileSize(),
                "contentType", incoming.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE
                        : incoming.getContentType(),
                "fromDeviceId", incoming.getFromDeviceId(),
                "staged", true);

        boolean delivered = pushLive(incoming.getToDeviceId(), meta, bytes, () -> {
            incoming.setDelivered(true);
            incomingTransferRepository.save(incoming);
            transferRecordRepository.findByIncomingTransferId(incoming.getId()).ifPresent(record -> {
                record.setTransferStatus(TransferStatus.COMPLETED);
                record.setEndTime(Instant.now());
                transferRecordRepository.save(record);
            });
        });
        if (!delivered) {
            throw new IllegalStateException("Failed to push file over websocket");
        }
        try {
            Files.deleteIfExists(Path.of(incoming.getFilePath()));
        } catch (IOException e) {
            log.warn("Could not delete staged file {}", incoming.getFilePath(), e);
        }
    }

    @Transactional
    public void deleteIncoming(Long userId, Long incomingId) {
        IncommingTransfer incoming = incomingTransferRepository.findById(incomingId)
                .orElseThrow(() -> new IllegalArgumentException("Incoming transfer not found"));
        deviceService.requireOwnedDevice(incoming.getToDeviceId(), userId);
        try {
            Files.deleteIfExists(Path.of(incoming.getFilePath()));
        } catch (IOException e) {
            log.warn("Failed deleting staged file {}", incoming.getFilePath(), e);
        }
        transferRecordRepository.findByIncomingTransferId(incoming.getId()).ifPresent(record -> {
            if (record.getTransferStatus() == TransferStatus.PENDING) {
                record.setTransferStatus(TransferStatus.CANCELED);
                record.setEndTime(Instant.now());
                transferRecordRepository.save(record);
            }
        });
        incomingTransferRepository.delete(incoming);
    }

    @Transactional
    public void deleteHistoryRecord(Long userId, Long recordId) {
        TransferRecord record = transferRecordRepository.findById(recordId)
                .orElseThrow(() -> new IllegalArgumentException("Transfer record not found"));
        if (!record.getUserId().equals(userId)) {
            throw new AuthenticationException("Transfer record not found for this account");
        }
        if (record.getIncomingTransferId() != null) {
            incomingTransferRepository.findById(record.getIncomingTransferId()).ifPresent(incoming -> {
                try {
                    Files.deleteIfExists(Path.of(incoming.getFilePath()));
                } catch (IOException e) {
                    log.warn("Failed deleting staged file {}", incoming.getFilePath(), e);
                }
                incomingTransferRepository.delete(incoming);
            });
        }
        transferRecordRepository.delete(record);
    }

    @Transactional
    public int purgeExpired() {
        List<IncommingTransfer> expired = incomingTransferRepository.findByExpiresAtBefore(Instant.now());
        for (IncommingTransfer incoming : expired) {
            try {
                Files.deleteIfExists(Path.of(incoming.getFilePath()));
            } catch (IOException e) {
                log.warn("Failed deleting expired file {}", incoming.getFilePath(), e);
            }
            transferRecordRepository.findByIncomingTransferId(incoming.getId()).ifPresent(record -> {
                if (record.getTransferStatus() == TransferStatus.PENDING) {
                    record.setTransferStatus(TransferStatus.CANCELED);
                    record.setEndTime(Instant.now());
                    transferRecordRepository.save(record);
                }
            });
            incomingTransferRepository.delete(incoming);
        }
        return expired.size();
    }

    private Path storeMultipart(MultipartFile file) throws IOException {
        Path dir = transferProperties.tempDir();
        Files.createDirectories(dir);
        String storedName = UUID.randomUUID() + "-" + sanitizeFileName(file.getOriginalFilename());
        Path target = dir.resolve(storedName);
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target);
        }
        return target;
    }

    private static String sanitizeFileName(String original) {
        if (original == null || original.isBlank()) {
            return "unnamed-file";
        }
        String name = Path.of(original).getFileName().toString().replaceAll("[\\\\/]+", "_");
        return name.isBlank() ? "unnamed-file" : name;
    }

    private IncommingTransfer requireIncomingFor(Long userId, String deviceId, Long incomingId) {
        IncommingTransfer incoming = incomingTransferRepository.findById(incomingId)
                .orElseThrow(() -> new IllegalArgumentException("Incoming transfer not found"));
        deviceService.requireOwnedDevice(incoming.getToDeviceId(), userId);
        if (!incoming.getToDeviceId().equals(deviceId)) {
            throw new IllegalArgumentException("This file was sent to another device");
        }
        return incoming;
    }
}

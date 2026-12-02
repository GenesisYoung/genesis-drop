package com.genesis_young.genesis_drop.transfer.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.socket.BinaryMessage;

import com.genesis_young.genesis_drop.storage.entity.IncommingTransfer;
import com.genesis_young.genesis_drop.storage.repository.ImcommingTransferRepository;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;

@Service
public class TransferService {
    private final DeviceRepository deviceRepository;
    private final ImcommingTransferRepository incommingTransferRepository;
    private final String temporaryFilePath = System.getenv("TEMPORARY_FILE_PATH") != null
            ? System.getenv("TEMPORARY_FILE_PATH")
            : "/tmp/genesis-drop";

    public TransferService(DeviceRepository deviceRepository, ImcommingTransferRepository incommingTransferRepository) {
        this.deviceRepository = deviceRepository;
        this.incommingTransferRepository = incommingTransferRepository;
    }

    public void download(String deviceId, String fileName) {
        IncommingTransfer incommingTransfer = incommingTransferRepository
                .findByToDeviceIdAndFileName(deviceId, fileName)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No incoming transfer found for device: " + deviceId + " and file: " + fileName));

        // Implement the logic to send the file to the device
        // This could involve reading the file from the temporaryFilePath and sending it
        // over a WebSocket or other means
    }

    public void transfer(String fromDeviceId, String toDeviceId, MultipartFile file) {
        String toSessionId = SocketService.deviceIdToSessionIdMap.get(toDeviceId);

        if (toSessionId == null) {
            deviceRepository.findById(toDeviceId)
                    .orElseThrow(() -> new IllegalArgumentException("Device not found: " + toDeviceId));
            IncommingTransfer incommingTransfer = IncommingTransfer.builder()
                    .fromDeviceId(fromDeviceId)
                    .toDeviceId(toDeviceId)
                    .fileName(file.getOriginalFilename())
                    .fileSize(file.getSize())
                    .filePath(temporaryFilePath + "/" + file.getOriginalFilename())
                    .build();
            incommingTransferRepository.save(incommingTransfer);
        } else {
            new Thread(() -> {
                try {
                    SocketService.sessions.stream()
                            .filter(session -> session.getId().equals(toSessionId))
                            .findFirst()
                            .ifPresent(session -> {
                                try {
                                    session.sendMessage(new BinaryMessage(file.getBytes()));
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                            });
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }).start();
        }

    }
}

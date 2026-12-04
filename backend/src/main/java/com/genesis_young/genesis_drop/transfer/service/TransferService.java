package com.genesis_young.genesis_drop.transfer.service;

import java.nio.file.Files;
import java.nio.file.Paths;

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
    private final String permanentFilePath = System.getenv("PERMANENT_FILE_PATH") != null
            ? System.getenv("PERMANENT_FILE_PATH")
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
        String toSessionId = SocketService.deviceIdToSessionIdMap.get(deviceId);
        SocketService.sessions.values().stream()
                .filter(session -> session.getId().equals(toSessionId))
                .findFirst()
                .ifPresent(session -> {
                    try {
                        String filepath = incommingTransfer.getFilePath();
                        new Thread(() -> {
                            try {
                                byte[] fileBytes = Files.readAllBytes(Paths.get(filepath));
                                session.sendMessage(new BinaryMessage(fileBytes));
                            } catch (Exception e) {
                                e.printStackTrace();
                            }
                        }).start();
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
        incommingTransferRepository.delete(incommingTransfer);
    }

    public boolean saveFile(MultipartFile file) {
        try {
            new Thread(() -> {
                try {
                    String filePath = permanentFilePath + "/" + file.getOriginalFilename();
                    Files.write(Paths.get(filePath), file.getBytes());

                } catch (Exception e) {
                    e.printStackTrace();
                }
            }).start();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean deleteFile(String fileName) {
        try {
            new Thread(() -> {
                try {
                    String filePath = permanentFilePath + "/" + fileName;
                    Files.deleteIfExists(Paths.get(filePath));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }).start();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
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
                    SocketService.sessions
                            .values().stream()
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

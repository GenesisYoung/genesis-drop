package com.genesis_young.genesis_drop.transfer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;

import com.genesis_young.genesis_drop.config.TransferProperties;
import com.genesis_young.genesis_drop.storage.entity.IncommingTransfer;
import com.genesis_young.genesis_drop.storage.repository.ImcommingTransferRepository;
import com.genesis_young.genesis_drop.transfer.dto.TransferResponse;
import com.genesis_young.genesis_drop.transfer.entity.TransferRecord;
import com.genesis_young.genesis_drop.transfer.entity.TransferStatus;
import com.genesis_young.genesis_drop.transfer.repository.TransferRecordRepository;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.service.DeviceService;

class TransferServiceTest {

    @TempDir
    Path tempDir;

    private DeviceService deviceService;
    private ImcommingTransferRepository incomingRepo;
    private TransferRecordRepository recordRepo;
    private SocketService socketService;
    private TransferService transferService;

    @BeforeEach
    void setUp() {
        deviceService = Mockito.mock(DeviceService.class);
        incomingRepo = Mockito.mock(ImcommingTransferRepository.class);
        recordRepo = Mockito.mock(TransferRecordRepository.class);
        socketService = Mockito.mock(SocketService.class);
        transferService = new TransferService(
                deviceService,
                incomingRepo,
                recordRepo,
                socketService,
                new TransferProperties(Duration.ofHours(24), tempDir));
    }

    private Device device(String id, String name) {
        return Device.builder().id(id).deviceName(name).deviceType(1).active(true).userId(1L).build();
    }

    @Test
    void stagesFileWhenReceiverOffline() throws Exception {
        when(deviceService.requireOwnedDevice("from", 1L)).thenReturn(device("from", "Laptop"));
        when(deviceService.requireOwnedDevice("to", 1L)).thenReturn(device("to", "Phone"));
        when(socketService.isOnline("to")).thenReturn(false);
        when(incomingRepo.save(any())).thenAnswer(inv -> {
            IncommingTransfer t = inv.getArgument(0);
            t.setId(9L);
            return t;
        });
        when(recordRepo.save(any())).thenAnswer(inv -> {
            TransferRecord r = inv.getArgument(0);
            r.setId(3L);
            return r;
        });

        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        TransferResponse response = transferService.transfer(1L, "from", "to", file);

        assertThat(response.deliveryMode()).isEqualTo("staged");
        assertThat(response.status()).isEqualTo(TransferStatus.PENDING);
        assertThat(response.expiresAt()).isAfter(Instant.now().plus(Duration.ofHours(23)));

        ArgumentCaptor<IncommingTransfer> captor = ArgumentCaptor.forClass(IncommingTransfer.class);
        verify(incomingRepo).save(captor.capture());
        assertThat(Files.readString(Path.of(captor.getValue().getFilePath()))).isEqualTo("hello");
        verify(socketService, never()).sendBinaryToDevice(eq("to"), any());
    }

    @Test
    void deliversRealtimeWhenReceiverOnline() throws Exception {
        when(deviceService.requireOwnedDevice("from", 1L)).thenReturn(device("from", "Laptop"));
        when(deviceService.requireOwnedDevice("to", 1L)).thenReturn(device("to", "Phone"));
        when(socketService.isOnline("to")).thenReturn(true);
        when(socketService.sendToDevice(eq("to"), any())).thenReturn(true);
        when(socketService.sendBinaryToDevice(eq("to"), any())).thenReturn(true);
        when(recordRepo.save(any())).thenAnswer(inv -> {
            TransferRecord r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(5L);
            }
            return r;
        });

        MockMultipartFile file = new MockMultipartFile(
                "file", "photo.bin", "application/octet-stream", new byte[] { 1, 2, 3 });

        TransferResponse response = transferService.transfer(1L, "from", "to", file);

        assertThat(response.deliveryMode()).isEqualTo("realtime");
        assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
        verify(incomingRepo, never()).save(any());
        verify(socketService).sendBinaryToDevice(eq("to"), any());
    }

    @Test
    void largeFileIsStagedEvenWhenReceiverIsOnline() throws Exception {
        transferService = new TransferService(deviceService, incomingRepo, recordRepo, socketService,
                new TransferProperties(Duration.ofHours(24), tempDir, org.springframework.util.unit.DataSize.ofBytes(4)));
        when(deviceService.requireOwnedDevice("from", 1L)).thenReturn(device("from", "Laptop"));
        when(deviceService.requireOwnedDevice("to", 1L)).thenReturn(device("to", "Phone"));
        when(socketService.isOnline("to")).thenReturn(true);
        when(incomingRepo.save(any())).thenAnswer(inv -> {
            IncommingTransfer t = inv.getArgument(0);
            t.setId(11L);
            return t;
        });
        when(recordRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile file = new MockMultipartFile("file", "big.bin", "application/octet-stream",
                new byte[] { 1, 2, 3, 4, 5 });
        TransferResponse response = transferService.transfer(1L, "from", "to", file);

        assertThat(response.deliveryMode()).isEqualTo("staged");
        verify(socketService, never()).sendBinaryToDevice(eq("to"), any());
        verify(socketService).sendPendingTransfers(eq("to"), any());
    }
}

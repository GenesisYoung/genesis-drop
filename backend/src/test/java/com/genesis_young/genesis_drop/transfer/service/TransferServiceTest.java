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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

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
import com.genesis_young.genesis_drop.transfer.dto.WsMessage;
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

    @Test
    void realtimeDeliveriesToTheSameDeviceDoNotInterleave() throws Exception {
        when(deviceService.requireOwnedDevice("from", 1L)).thenReturn(device("from", "Laptop"));
        when(deviceService.requireOwnedDevice("to", 1L)).thenReturn(device("to", "Phone"));
        when(socketService.isOnline("to")).thenReturn(true);
        AtomicLong ids = new AtomicLong();
        when(recordRepo.save(any())).thenAnswer(inv -> {
            TransferRecord record = inv.getArgument(0);
            if (record.getId() == null) {
                record.setId(ids.incrementAndGet());
            }
            return record;
        });
        List<String> wire = Collections.synchronizedList(new ArrayList<>());
        when(socketService.sendToDevice(eq("to"), any())).thenAnswer(inv -> {
            WsMessage message = inv.getArgument(1);
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) message.getData();
            wire.add(message.getType() + ":" + data.get("fileName"));
            return true;
        });
        when(socketService.sendBinaryToDevice(eq("to"), any())).thenAnswer(inv -> {
            byte[] payload = inv.getArgument(1);
            wire.add("BINARY:" + new String(payload, StandardCharsets.UTF_8));
            Thread.sleep(40);
            return true;
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<TransferResponse> first = pool.submit(() -> transferService.transfer(1L, "from", "to",
                    new MockMultipartFile("file", "aaa", "text/plain", "aaa".getBytes(StandardCharsets.UTF_8))));
            Future<TransferResponse> second = pool.submit(() -> transferService.transfer(1L, "from", "to",
                    new MockMultipartFile("file", "bbbb", "text/plain", "bbbb".getBytes(StandardCharsets.UTF_8))));
            assertThat(first.get(5, TimeUnit.SECONDS).deliveryMode()).isEqualTo("realtime");
            assertThat(second.get(5, TimeUnit.SECONDS).deliveryMode()).isEqualTo("realtime");
        } finally {
            pool.shutdownNow();
        }

        assertThat(wire).isNotEmpty();
        String open = null;
        for (String frame : wire) {
            int split = frame.indexOf(':');
            String type = frame.substring(0, split);
            String name = frame.substring(split + 1);
            if ("TRANSFER_META".equals(type)) {
                assertThat(open).as("live frames interleaved: %s", wire).isNull();
                open = name;
            } else if ("BINARY".equals(type) || "TRANSFER_COMPLETE".equals(type)) {
                assertThat(open).as("live frames interleaved: %s", wire).isEqualTo(name);
                if ("TRANSFER_COMPLETE".equals(type)) {
                    open = null;
                }
            } else {
                assertThat(type).as("unexpected frame %s", frame).isIn("TRANSFER_META", "BINARY", "TRANSFER_COMPLETE");
            }
        }
        assertThat(open).isNull();
    }

    @Test
    void abortsLiveMetadataWhenTheBinaryFrameCannotBeSent() throws Exception {
        when(deviceService.requireOwnedDevice("from", 1L)).thenReturn(device("from", "Laptop"));
        when(deviceService.requireOwnedDevice("to", 1L)).thenReturn(device("to", "Phone"));
        when(socketService.isOnline("to")).thenReturn(true);
        when(socketService.sendToDevice(eq("to"), any())).thenReturn(true);
        when(socketService.sendBinaryToDevice(eq("to"), any())).thenReturn(false);
        when(incomingRepo.save(any())).thenAnswer(inv -> {
            IncommingTransfer incoming = inv.getArgument(0);
            incoming.setId(9L);
            return incoming;
        });
        when(recordRepo.save(any())).thenAnswer(inv -> {
            TransferRecord record = inv.getArgument(0);
            if (record.getId() == null) {
                record.setId(4L);
            }
            return record;
        });

        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));
        TransferResponse response = transferService.transfer(1L, "from", "to", file);

        assertThat(response.deliveryMode()).isEqualTo("staged");
        ArgumentCaptor<WsMessage> captor = ArgumentCaptor.forClass(WsMessage.class);
        verify(socketService, Mockito.times(2)).sendToDevice(eq("to"), captor.capture());
        assertThat(captor.getAllValues()).extracting(WsMessage::getType)
                .containsExactly("TRANSFER_META", "TRANSFER_ABORT");
    }
}

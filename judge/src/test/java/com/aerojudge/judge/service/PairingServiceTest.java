package com.aerojudge.judge.service;

import com.aerojudge.judge.dto.CompDTO;
import com.aerojudge.judge.dto.ManagerAnnouncement;
import com.aerojudge.judge.dto.PairingReply;
import com.aerojudge.judge.dto.PairingRequest;
import com.aerojudge.judge.dto.PairingSubmission;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PairingServiceTest {
    private static final String MANAGER = "manager-a";
    private PairingStore store;
    private ManagerAddressService address;
    private DeviceIdentityService identity;
    private CompService comp;
    private FakePairing pairing;
    private static class FakePairing extends PairingService {
        long time;
        int wakes;
        boolean wakeFails;
        FakePairing(PairingStore store, ManagerAddressService address,
                DeviceIdentityService identity, CompService comp) {
            super(store, address, identity, comp);
        }
        @Override protected long nanoTime() { return time; }
        @Override protected void runWakeCommand() throws IOException {
            wakes++;
            if (wakeFails) throw new IOException("xset failed");
        }
        void advanceSeconds(long seconds) { time += TimeUnit.SECONDS.toNanos(seconds); }
    }

    @BeforeEach void setUp() throws Exception {
        Path file = Files.createTempDirectory(Path.of("target"), "pairing-test-").resolve("pairing.json");
        store = new PairingStore(file);
        identity = mock(DeviceIdentityService.class);
        when(identity.getDeviceId()).thenReturn(Optional.of("DPG-131"));
        comp = mock(CompService.class);
        address = new ManagerAddressService(store);
        pairing = new FakePairing(store, address, identity, comp);
    }

    @Test void localViewIncludesRecentManagerEvents() throws Exception {
        assertTrue(pairing.getView().managers().isEmpty());
        address.recordManager(MANAGER, "1599", InetAddress.getByName("192.168.8.10"));
        assertTrue(pairing.getView().managers().contains(new ManagerAnnouncement(MANAGER, "1599")));
    }

    private PairingSubmission submission(String code, String event) {
        return new PairingSubmission(code, MANAGER, "Laptop", event, "Nationals");
    }

    @Test void requestValidationWrongCodeAndCodeExpiry() {
        assertEquals("Invalid pairing request.", pairing.submit(submission("", "1599")).message());
        assertEquals("Invalid pairing request.", pairing.submit(new PairingSubmission("1234", "", "Laptop", "1599", "Nationals")).message());
        assertEquals("Invalid pairing request.", pairing.submit(submission("1234", null)).message());
        assertEquals("No pairing code is displayed.", pairing.submit(submission("1234", "1599")).message());
        String code = pairing.startPairing().code();
        assertEquals("Code does not match.", pairing.submit(submission("x", "1599")).message());
        pairing.advanceSeconds(89);
        assertEquals("code", pairing.getView().phase());
        assertEquals(code, pairing.getView().code());
        pairing.advanceSeconds(1);
        assertEquals("idle", pairing.getView().phase());
        assertFalse(pairing.isCodeDisplayed());
        assertTrue(store.get().isEmpty());
    }

    @Test void noIdentityNeverCreatesCode() {
        when(identity.getDeviceId()).thenReturn(Optional.empty());
        assertEquals("idle", pairing.startPairing().phase());
        pairing.receiveRequest(new PairingRequest(MANAGER, "Laptop", "1599", "Nationals"));
        assertNotNull(pairing.getView().pendingRequest());
        pairing.clearPendingRequest();
        assertEquals("idle", pairing.startPairing().phase());
        assertEquals("No pairing code is displayed.", pairing.submit(submission("1234", "1599")).message());
        assertTrue(store.get().isEmpty());
    }

    @Test void newEventContinueSavesAndSecondSubmissionIsRejected() throws Exception {
        String code = pairing.startPairing().code();
        CompletableFuture<PairingReply> first = CompletableFuture.supplyAsync(() -> pairing.submit(submission(code, "1599")));
        awaitConfirm();
        assertFalse(pairing.isCodeDisplayed());
        assertFalse(pairing.getView().sameEvent());
        assertEquals("Another pairing is waiting for confirmation on the device.",
                pairing.submit(submission(code, "1599")).message());
        assertThrows(IllegalArgumentException.class, () -> pairing.confirm(PairingService.Choice.KEEP));
        pairing.confirm(PairingService.Choice.CONTINUE);
        assertEquals("ok", first.get(2, TimeUnit.SECONDS).result());
        assertEquals("DPG-131", first.get().deviceId());
        assertEquals("1599", store.get().orElseThrow().eventId());
        assertEquals("idle", pairing.getView().phase());
    }

    @Test void sameEventKeepReloadAndCancel() throws Exception {
        when(comp.isCurrentComp()).thenReturn(true);
        when(comp.getComp()).thenReturn(new CompDTO().setComp_id(1599));
        for (PairingService.Choice choice : new PairingService.Choice[] {
                PairingService.Choice.KEEP, PairingService.Choice.RELOAD }) {
            String code = pairing.startPairing().code();
            CompletableFuture<PairingReply> reply = CompletableFuture.supplyAsync(() -> pairing.submit(submission(code, "1599")));
            awaitConfirm();
            assertTrue(pairing.getView().sameEvent());
            pairing.confirm(choice);
            assertEquals("ok", reply.get(2, TimeUnit.SECONDS).result());
        }
        String code = pairing.startPairing().code();
        CompletableFuture<PairingReply> cancelled = CompletableFuture.supplyAsync(() -> pairing.submit(submission(code, "1599")));
        awaitConfirm();
        pairing.cancelPairing();
        assertEquals("Cancelled on the device.", cancelled.get(2, TimeUnit.SECONDS).message());
    }

    @Test void confirmationTimeoutAndPendingRequestExpiry() throws Exception {
        String code = pairing.startPairing().code();
        CompletableFuture<PairingReply> reply = CompletableFuture.supplyAsync(() -> pairing.submit(submission(code, "1599")));
        awaitConfirm();
        pairing.advanceSeconds(90);
        assertEquals("idle", pairing.getView().phase());
        assertEquals("No response on the device.", reply.get(2, TimeUnit.SECONDS).message());
        assertTrue(store.get().isEmpty());
        pairing.receiveRequest(new PairingRequest("first", "First", "1", "One"));
        pairing.receiveRequest(new PairingRequest("second", "Second", "2", "Two"));
        assertEquals("second", pairing.getView().pendingRequest().managerId());
        pairing.wakeScreen();
        assertEquals(1, pairing.wakes);
        pairing.wakeFails = true;
        pairing.wakeScreen();
        assertEquals(2, pairing.wakes);
        pairing.advanceSeconds(120);
        assertNull(pairing.getView().pendingRequest());
        pairing.wakeScreen();
        assertEquals(2, pairing.wakes);
    }

    @Test void codeCancelAndConfirmationCancelDoNotSave() throws Exception {
        pairing.startPairing();
        pairing.cancelPairing();
        assertEquals("idle", pairing.getView().phase());
        assertTrue(store.get().isEmpty());
        String code = pairing.startPairing().code();
        CompletableFuture<PairingReply> reply = CompletableFuture.supplyAsync(() -> pairing.submit(submission(code, "1599")));
        awaitConfirm();
        pairing.confirm(PairingService.Choice.CANCEL);
        assertEquals("Cancelled on the device.", reply.get(2, TimeUnit.SECONDS).message());
        assertTrue(store.get().isEmpty());
    }

    @Test void failedPairingWriteRejectsAndDoesNotChangePairing() throws Exception {
        Path missingParent = Files.createTempDirectory(Path.of("target"), "pairing-write-test-")
                .resolve("missing").resolve("pairing.json");
        PairingStore unwritable = new PairingStore(missingParent);
        FakePairing service = new FakePairing(unwritable, new ManagerAddressService(unwritable), identity, comp);
        String code = service.startPairing().code();
        CompletableFuture<PairingReply> reply = CompletableFuture.supplyAsync(() -> service.submit(submission(code, "1599")));
        for (int i = 0; i < 100 && !"confirm".equals(service.getView().phase()); i++) Thread.sleep(10);
        assertEquals("confirm", service.getView().phase());
        assertThrows(IOException.class, () -> service.confirm(PairingService.Choice.CONTINUE));
        assertEquals("Could not save the pairing on the device.", reply.get(2, TimeUnit.SECONDS).message());
        assertTrue(unwritable.get().isEmpty());
    }

    private void awaitConfirm() throws InterruptedException {
        for (int i = 0; i < 100 && !"confirm".equals(pairing.getView().phase()); i++)
            Thread.sleep(10);
        assertEquals("confirm", pairing.getView().phase());
    }
}

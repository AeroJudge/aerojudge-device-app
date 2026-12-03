package com.aerojudge.judge.service;

import com.aerojudge.judge.dto.CompDTO;
import com.aerojudge.judge.dto.PairingRecord;
import com.aerojudge.judge.dto.PairingReply;
import com.aerojudge.judge.dto.PairingRequest;
import com.aerojudge.judge.dto.PairingSubmission;
import com.aerojudge.judge.dto.PairingView;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PairingService {
    public enum Choice { CONTINUE, KEEP, RELOAD, CANCEL }
    private enum Phase { IDLE, CODE, CONFIRM }
    private static final Logger logger = LoggerFactory.getLogger(PairingService.class);
    private static final long CODE_NANOS = TimeUnit.SECONDS.toNanos(90);
    private static final long CONFIRM_NANOS = TimeUnit.SECONDS.toNanos(90);
    private static final long REQUEST_NANOS = TimeUnit.MINUTES.toNanos(2);
    private final PairingStore pairingStore;
    private final ManagerAddressService managerAddress;
    private final DeviceIdentityService identity;
    private final CompService compService;
    private final SecureRandom random = new SecureRandom();
    private Phase phase = Phase.IDLE;
    private String code;
    private long phaseDeadline;
    private PairingSubmission submission;
    private boolean sameEvent;
    private CompletableFuture<PairingReply> waiting;
    private PairingRequest pendingRequest;
    private long requestDeadline;

    public PairingService(PairingStore pairingStore, ManagerAddressService managerAddress,
            DeviceIdentityService identity, CompService compService) {
        this.pairingStore = pairingStore;
        this.managerAddress = managerAddress;
        this.identity = identity;
        this.compService = compService;
    }

    public synchronized PairingView getView() {
        expire();
        String id = identity.getDeviceId().orElse(null);
        int seconds = phase == Phase.IDLE ? 0 :
                (int) Math.max(0, TimeUnit.NANOSECONDS.toSeconds(phaseDeadline - nanoTime()) + 1);
        return new PairingView(phase.name().toLowerCase(), id, phase == Phase.CODE ? code : null, seconds,
                phase == Phase.CONFIRM ? submission.managerName() : null,
                phase == Phase.CONFIRM ? submission.eventName() : null,
                phase == Phase.CONFIRM ? sameEvent : null,
                pairingStore.get().orElse(null), pendingRequest, managerAddress.recentManagers());
    }

    public synchronized PairingView startPairing() {
        expire();
        if (phase == Phase.IDLE && identity.getDeviceId().isPresent()) {
            code = String.format("%04d", random.nextInt(10000));
            phase = Phase.CODE;
            phaseDeadline = nanoTime() + CODE_NANOS;
        }
        return getView();
    }

    public synchronized void cancelPairing() {
        expire();
        if (phase == Phase.CONFIRM) finish(PairingReply.rejected("Cancelled on the device."));
        else if (phase == Phase.CODE) clear();
    }

    public synchronized boolean isCodeDisplayed() { expire(); return phase == Phase.CODE; }

    public PairingReply submit(PairingSubmission incoming) {
        CompletableFuture<PairingReply> reply;
        synchronized (this) {
            expire();
            if (incoming == null || blank(incoming.code()) || blank(incoming.managerId()) || blank(incoming.eventId()))
                return PairingReply.rejected("Invalid pairing request.");
            if (phase == Phase.CONFIRM)
                return PairingReply.rejected("Another pairing is waiting for confirmation on the device.");
            if (phase == Phase.IDLE) return PairingReply.rejected("No pairing code is displayed.");
            if (!code.equals(incoming.code())) return PairingReply.rejected("Code does not match.");
            CompDTO comp = compService.isCurrentComp() ? compService.getComp() : null;
            sameEvent = comp != null && Integer.toString(comp.getComp_id()).equals(incoming.eventId());
            submission = incoming;
            code = null;
            phase = Phase.CONFIRM;
            phaseDeadline = nanoTime() + CONFIRM_NANOS;
            waiting = new CompletableFuture<>();
            reply = waiting;
        }
        try {
            return reply.get(90, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            synchronized (this) {
                if (waiting == reply) finish(PairingReply.rejected("No response on the device."));
            }
            return reply.getNow(PairingReply.rejected("No response on the device."));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            synchronized (this) {
                if (waiting == reply) finish(PairingReply.rejected("No response on the device."));
            }
            return reply.getNow(PairingReply.rejected("No response on the device."));
        } catch (Exception e) {
            return PairingReply.rejected("Could not save the pairing on the device.");
        }
    }

    public synchronized void confirm(Choice choice) throws IOException {
        expire();
        if (phase != Phase.CONFIRM) throw new IllegalStateException("No pairing is waiting for confirmation.");
        if (choice == Choice.CANCEL) {
            finish(PairingReply.rejected("Cancelled on the device."));
            return;
        }
        if ((sameEvent && choice == Choice.CONTINUE) || (!sameEvent && choice != Choice.CONTINUE))
            throw new IllegalArgumentException("This choice is not available.");
        try {
            pairingStore.save(new PairingRecord(submission.managerId(), submission.managerName(),
                    submission.eventId(), submission.eventName()));
            finish(PairingReply.ok(identity.getDeviceId().orElseThrow()));
        } catch (IOException e) {
            finish(PairingReply.rejected("Could not save the pairing on the device."));
            throw e;
        }
    }

    public synchronized void receiveRequest(PairingRequest request) {
        pendingRequest = request;
        requestDeadline = nanoTime() + REQUEST_NANOS;
    }

    public synchronized void clearPendingRequest() { pendingRequest = null; }

    public void wakeScreen() {
        synchronized (this) {
            expire();
            if (pendingRequest == null) return;
        }
        try { runWakeCommand(); }
        catch (IOException e) { logger.warn("Could not wake the display: {}", e.getMessage()); }
    }

    protected void runWakeCommand() throws IOException {
        ProcessBuilder command = new ProcessBuilder("xset", "s", "reset");
        command.environment().put("DISPLAY", ":0");
        command.environment().put("XAUTHORITY", "/home/judge/.Xauthority");
        Process process = command.start();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("xset timed out");
            }
            if (process.exitValue() != 0) throw new IOException("xset exited with status " + process.exitValue());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("xset wait interrupted", e);
        }
    }

    protected long nanoTime() { return System.nanoTime(); }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    private void expire() {
        long now = nanoTime();
        if (pendingRequest != null && now - requestDeadline >= 0) pendingRequest = null;
        if (phase != Phase.IDLE && now - phaseDeadline >= 0) {
            if (phase == Phase.CONFIRM) finish(PairingReply.rejected("No response on the device."));
            else clear();
        }
    }

    private void finish(PairingReply reply) {
        CompletableFuture<PairingReply> completed = waiting;
        clear();
        if (completed != null) completed.complete(reply);
    }

    private void clear() {
        phase = Phase.IDLE;
        code = null;
        submission = null;
        waiting = null;
        sameEvent = false;
    }
}

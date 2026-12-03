package com.aerojudge.judge.controller;

import com.aerojudge.judge.dto.PairingReply;
import com.aerojudge.judge.dto.PairingRequest;
import com.aerojudge.judge.dto.PairingSubmission;
import com.aerojudge.judge.dto.PairingView;
import com.aerojudge.judge.service.PairingService;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PairingController {
    private final PairingService pairing;

    public PairingController(PairingService pairing) { this.pairing = pairing; }

    @PostMapping("/api/pairing")
    public ResponseEntity<PairingReply> pair(@RequestBody PairingSubmission submission) {
        return ResponseEntity.ok(pairing.submit(submission));
    }

    @PostMapping("/api/pairing/request")
    public ResponseEntity<Map<String, String>> requestPairing(@RequestBody PairingRequest request) {
        if (request == null || blank(request.managerId()) || blank(request.eventId()))
            return ResponseEntity.badRequest().build();
        pairing.receiveRequest(request);
        return ResponseEntity.ok(Map.of("result", "received"));
    }

    @GetMapping("/api/pairing/local/state")
    public PairingView state() { return pairing.getView(); }

    @PostMapping("/api/pairing/local/start")
    public ResponseEntity<?> start() { return ResponseEntity.ok(pairing.startPairing()); }

    @PostMapping("/api/pairing/local/cancel")
    public PairingView cancel() { pairing.cancelPairing(); return pairing.getView(); }

    @PostMapping("/api/pairing/local/confirm")
    public ResponseEntity<?> confirm(@RequestBody Map<String, String> body) {
        try {
            String text = body == null ? null : body.get("choice");
            PairingService.Choice choice = switch (text == null ? "" : text) {
                case "continue" -> PairingService.Choice.CONTINUE;
                case "keep" -> PairingService.Choice.KEEP;
                case "reload" -> PairingService.Choice.RELOAD;
                case "cancel" -> PairingService.Choice.CANCEL;
                default -> throw new IllegalArgumentException("Invalid choice.");
            };
            pairing.confirm(choice);
            return ResponseEntity.ok(pairing.getView());
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Could not save the pairing on the device."));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/api/pairing/local/request/dismiss")
    public PairingView dismissRequest() { pairing.clearPendingRequest(); return pairing.getView(); }

    @PostMapping("/api/pairing/local/wake")
    public ResponseEntity<Void> wake() { pairing.wakeScreen(); return ResponseEntity.ok().build(); }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
}

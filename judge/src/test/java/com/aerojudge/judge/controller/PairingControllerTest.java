package com.aerojudge.judge.controller;

import com.aerojudge.judge.dto.PairingReply;
import com.aerojudge.judge.dto.PairingRequest;
import com.aerojudge.judge.dto.PairingSubmission;
import com.aerojudge.judge.service.PairingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PairingControllerTest {
    @Test void emRoutesHaveExactBodiesAndStatuses() throws Exception {
        PairingService service = mock(PairingService.class);
        PairingController controller = new PairingController(service);
        PairingSubmission submission = new PairingSubmission("1234", "manager", "Laptop", "1599", "Nationals");
        ObjectMapper json = new ObjectMapper();
        when(service.submit(submission)).thenReturn(PairingReply.ok("DPG-131"),
                PairingReply.rejected("Code does not match."));
        var ok = controller.pair(submission);
        assertEquals(200, ok.getStatusCode().value());
        assertEquals("{\"result\":\"ok\",\"deviceId\":\"DPG-131\"}", json.writeValueAsString(ok.getBody()));
        var rejected = controller.pair(submission);
        assertEquals(200, rejected.getStatusCode().value());
        assertEquals("{\"result\":\"rejected\",\"message\":\"Code does not match.\"}",
                json.writeValueAsString(rejected.getBody()));
        var request = new PairingRequest("manager", "Laptop", "1599", "Nationals");
        var received = controller.requestPairing(request);
        assertEquals(200, received.getStatusCode().value());
        assertEquals("{\"result\":\"received\"}", json.writeValueAsString(received.getBody()));
        verify(service).receiveRequest(request);
        assertEquals(400, controller.requestPairing(new PairingRequest("", "Laptop", "1599", "Nationals"))
                .getStatusCode().value());
        assertEquals(400, controller.requestPairing(new PairingRequest("manager", "Laptop", null, "Nationals"))
                .getStatusCode().value());
    }

    @Test void malformedJsonUsesSpringBadRequestOnBothRoutes() throws Exception {
        PairingController controller = new PairingController(mock(PairingService.class));
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(post("/api/pairing").contentType(MediaType.APPLICATION_JSON).content("{bad"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/pairing/request").contentType(MediaType.APPLICATION_JSON).content("{bad"))
                .andExpect(status().isBadRequest());
    }
}

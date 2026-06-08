package com.demo.upimesh.controller;

import com.demo.upimesh.model.MeshPacket;
import com.demo.upimesh.service.BridgeIngestionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * MockMvc integration test for BridgeController.
 * Verifies the HTTP layer (request mapping, headers, serialization)
 * without starting a full server.
 */
@WebMvcTest(BridgeController.class)
class BridgeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private BridgeIngestionService bridgeIngestionService;

    private MeshPacket buildPacket() {
        MeshPacket p = new MeshPacket();
        p.setPacketId("test-packet-001");
        p.setTtl(3);
        p.setCreatedAt(Instant.now().toEpochMilli());
        p.setCiphertext("dGVzdC1jaXBoZXJ0ZXh0LWJhc2U2NA=="); // base64("test-ciphertext-base64")
        return p;
    }

    @Test
    @DisplayName("POST /api/bridge/ingest with SETTLED result → 200 OK with outcome=SETTLED")
    void ingestSettled() throws Exception {
        BridgeIngestionService.IngestResult settled =
                BridgeIngestionService.IngestResult.settled("hash-abc",
                        buildSettledTransaction());

        when(bridgeIngestionService.ingest(any(), anyString(), anyInt()))
                .thenReturn(settled);

        mockMvc.perform(post("/api/bridge/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Bridge-Node-Id", "bridge-test")
                        .header("X-Hop-Count", "2")
                        .content(objectMapper.writeValueAsString(buildPacket())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("SETTLED"));
    }

    @Test
    @DisplayName("POST /api/bridge/ingest with DUPLICATE_DROPPED → 200 OK with outcome=DUPLICATE_DROPPED")
    void ingestDuplicate() throws Exception {
        BridgeIngestionService.IngestResult dup =
                BridgeIngestionService.IngestResult.duplicate("hash-dup");

        when(bridgeIngestionService.ingest(any(), anyString(), anyInt()))
                .thenReturn(dup);

        mockMvc.perform(post("/api/bridge/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildPacket())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("DUPLICATE_DROPPED"));
    }

    @Test
    @DisplayName("POST /api/bridge/ingest missing body → 400 Bad Request")
    void ingestMissingBody() throws Exception {
        mockMvc.perform(post("/api/bridge/ingest")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Default bridge node id header is 'unknown' when not provided")
    void defaultBridgeNodeId() throws Exception {
        BridgeIngestionService.IngestResult dup =
                BridgeIngestionService.IngestResult.duplicate("hash-xyz");

        when(bridgeIngestionService.ingest(any(), eq("unknown"), anyInt()))
                .thenReturn(dup);

        mockMvc.perform(post("/api/bridge/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildPacket())))
                .andExpect(status().isOk());
    }

    // --- helpers ---

    private com.demo.upimesh.model.Transaction buildSettledTransaction() {
        com.demo.upimesh.model.Transaction tx = new com.demo.upimesh.model.Transaction();
        tx.setStatus(com.demo.upimesh.model.Transaction.Status.SETTLED);
        return tx;
    }
}

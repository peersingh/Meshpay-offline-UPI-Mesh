package com.demo.upimesh.service;

import com.demo.upimesh.crypto.HybridCryptoService;
import com.demo.upimesh.model.MeshPacket;
import com.demo.upimesh.model.PaymentInstruction;
import com.demo.upimesh.model.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for BridgeIngestionService.
 * Stubs all collaborators (crypto, idempotency, settlement) to test
 * the orchestration logic in isolation.
 *
 * All mock hashes are 64-char hex strings (matching real SHA-256 output)
 * because production logging calls packetHash.substring(0, 12).
 */
@ExtendWith(MockitoExtension.class)
class BridgeIngestionServiceTest {

    @Mock private HybridCryptoService crypto;
    @Mock private IdempotencyService idempotency;
    @Mock private SettlementService settlement;

    @InjectMocks
    private BridgeIngestionService bridgeIngestionService;

    // SHA-256 produces 64-char hex — use realistic values so substring(0,12) never throws.
    private static final String HASH_SETTLED   = "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2";
    private static final String HASH_DUPLICATE = "b2c3d4e5f6a7b2c3d4e5f6a7b2c3d4e5f6a7b2c3d4e5f6a7b2c3d4e5f6a7b2c3";
    private static final String HASH_BAD       = "c3d4e5f6a7b8c3d4e5f6a7b8c3d4e5f6a7b8c3d4e5f6a7b8c3d4e5f6a7b8c3d4";
    private static final String HASH_STALE     = "d4e5f6a7b8c9d4e5f6a7b8c9d4e5f6a7b8c9d4e5f6a7b8c9d4e5f6a7b8c9d4e5";
    private static final String HASH_FUTURE    = "e5f6a7b8c9d0e5f6a7b8c9d0e5f6a7b8c9d0e5f6a7b8c9d0e5f6a7b8c9d0e5f6";

    private MeshPacket freshPacket;
    private PaymentInstruction freshInstruction;

    @BeforeEach
    void setUp() {
        // Set maxAgeSeconds via reflection (normally injected by @Value)
        ReflectionTestUtils.setField(bridgeIngestionService, "maxAgeSeconds", 86400L);

        freshPacket = new MeshPacket();
        freshPacket.setPacketId("test-packet-id");
        freshPacket.setTtl(3);
        freshPacket.setCreatedAt(Instant.now().toEpochMilli());
        freshPacket.setCiphertext("mock-ciphertext-base64");

        freshInstruction = new PaymentInstruction(
                "alice@demo", "bob@demo",
                new BigDecimal("100.00"), "hashed-pin",
                "nonce-xyz", Instant.now().toEpochMilli()
        );
    }

    @Test
    @DisplayName("Valid, fresh, unique packet → SETTLED")
    void validPacketIsSettled() throws Exception {
        when(crypto.hashCiphertext(anyString())).thenReturn(HASH_SETTLED);
        when(idempotency.claim(HASH_SETTLED)).thenReturn(true);
        when(crypto.decrypt(anyString())).thenReturn(freshInstruction);
        Transaction tx = new Transaction();
        tx.setStatus(Transaction.Status.SETTLED);
        when(settlement.settle(any(), anyString(), anyString(), anyInt(), anyString())).thenReturn(tx);

        BridgeIngestionService.IngestResult result =
                bridgeIngestionService.ingest(freshPacket, "bridge-1", 2);

        assertThat(result.outcome()).isEqualTo("SETTLED");
        assertThat(result.transactionId()).isNull(); // tx.getId() is null in mock
    }

    @Test
    @DisplayName("Duplicate packet (idempotency cache hit) → DUPLICATE_DROPPED")
    void duplicatePacketIsDropped() throws Exception {
        when(crypto.hashCiphertext(anyString())).thenReturn(HASH_DUPLICATE);
        when(idempotency.claim(HASH_DUPLICATE)).thenReturn(false); // already claimed

        BridgeIngestionService.IngestResult result =
                bridgeIngestionService.ingest(freshPacket, "bridge-2", 1);

        assertThat(result.outcome()).isEqualTo("DUPLICATE_DROPPED");
        verifyNoInteractions(settlement);
    }

    @Test
    @DisplayName("Decryption failure → INVALID with reason=decryption_failed")
    void decryptionFailureIsRejected() throws Exception {
        when(crypto.hashCiphertext(anyString())).thenReturn(HASH_BAD);
        when(idempotency.claim(HASH_BAD)).thenReturn(true);
        when(crypto.decrypt(anyString())).thenThrow(new RuntimeException("bad key"));

        BridgeIngestionService.IngestResult result =
                bridgeIngestionService.ingest(freshPacket, "bridge-3", 1);

        assertThat(result.outcome()).isEqualTo("INVALID");
        assertThat(result.reason()).isEqualTo("decryption_failed");
        verifyNoInteractions(settlement);
    }

    @Test
    @DisplayName("Stale packet (signedAt too old) → INVALID with reason=stale_packet")
    void stalePacketIsRejected() throws Exception {
        // Make the instruction appear to be from 48 hours ago
        long twoDaysAgo = Instant.now().minusSeconds(48 * 3600).toEpochMilli();
        PaymentInstruction staleInstruction = new PaymentInstruction(
                "alice@demo", "bob@demo",
                new BigDecimal("50.00"), "pin", "nonce-old", twoDaysAgo
        );

        when(crypto.hashCiphertext(anyString())).thenReturn(HASH_STALE);
        when(idempotency.claim(HASH_STALE)).thenReturn(true);
        when(crypto.decrypt(anyString())).thenReturn(staleInstruction);

        BridgeIngestionService.IngestResult result =
                bridgeIngestionService.ingest(freshPacket, "bridge-4", 4);

        assertThat(result.outcome()).isEqualTo("INVALID");
        assertThat(result.reason()).isEqualTo("stale_packet");
        verifyNoInteractions(settlement);
    }

    @Test
    @DisplayName("Future-dated packet (signedAt > now + tolerance) → INVALID with reason=future_dated")
    void futureDatedPacketIsRejected() throws Exception {
        long farFuture = Instant.now().plusSeconds(600).toEpochMilli(); // 10 min in future
        PaymentInstruction futureInstruction = new PaymentInstruction(
                "alice@demo", "bob@demo",
                new BigDecimal("50.00"), "pin", "nonce-future", farFuture
        );

        when(crypto.hashCiphertext(anyString())).thenReturn(HASH_FUTURE);
        when(idempotency.claim(HASH_FUTURE)).thenReturn(true);
        when(crypto.decrypt(anyString())).thenReturn(futureInstruction);

        BridgeIngestionService.IngestResult result =
                bridgeIngestionService.ingest(freshPacket, "bridge-5", 1);

        assertThat(result.outcome()).isEqualTo("INVALID");
        assertThat(result.reason()).isEqualTo("future_dated");
        verifyNoInteractions(settlement);
    }
}

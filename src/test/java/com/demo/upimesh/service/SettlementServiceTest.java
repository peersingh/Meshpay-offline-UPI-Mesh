package com.demo.upimesh.service;

import com.demo.upimesh.model.Account;
import com.demo.upimesh.model.PaymentInstruction;
import com.demo.upimesh.model.Transaction;
import com.demo.upimesh.repository.AccountRepository;
import com.demo.upimesh.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for SettlementService using Mockito to stub repositories.
 * Tests the ledger update logic without needing a real database.
 */
@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {

    @Mock
    private AccountRepository accountRepo;

    @Mock
    private TransactionRepository transactionRepo;

    @InjectMocks
    private SettlementService settlementService;

    private Account alice;
    private Account bob;
    private PaymentInstruction instruction;

    @BeforeEach
    void setUp() {
        // PIN for test accounts is "correct-pin" (pre-hashed)
        String pinHash = "correct-pin-hash";
        alice = new Account("alice@demo", "Alice", new BigDecimal("1000.00"), pinHash);
        bob   = new Account("bob@demo",   "Bob",   new BigDecimal("500.00"),  pinHash);

        // Instruction uses the SAME pinHash — simulates correct PIN entry
        instruction = new PaymentInstruction(
                "alice@demo",
                "bob@demo",
                new BigDecimal("200.00"),
                pinHash,           // matches alice.pinHash → should pass verification
                "nonce-001",
                Instant.now().toEpochMilli()
        );
    }

    @Test
    @DisplayName("Happy path: balance debited from sender, credited to receiver, SETTLED status")
    void successfulSettlement() {
        when(accountRepo.findById("alice@demo")).thenReturn(Optional.of(alice));
        when(accountRepo.findById("bob@demo")).thenReturn(Optional.of(bob));
        Transaction savedTx = new Transaction();
        savedTx.setStatus(Transaction.Status.SETTLED);
        when(transactionRepo.save(any())).thenReturn(savedTx);

        Transaction result = settlementService.settle(instruction, "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2", "bridge-1", 3,
                "phone-alice|OFFLINE|1000 → phone-stranger1|OFFLINE|1001 → phone-bridge|ONLINE|1002");

        assertThat(result.getStatus()).isEqualTo(Transaction.Status.SETTLED);
        assertThat(alice.getBalance()).isEqualByComparingTo("800.00");
        assertThat(bob.getBalance()).isEqualByComparingTo("700.00");
        verify(accountRepo, times(2)).save(any(Account.class));
    }

    @Test
    @DisplayName("Wrong PIN: returns REJECTED with reason WRONG_PIN, balances unchanged")
    void wrongPinReturnsRejected() {
        Account aliceWithCorrectPin = new Account("alice@demo", "Alice", new BigDecimal("1000.00"), "correct-pin-hash");
        when(accountRepo.findById("alice@demo")).thenReturn(Optional.of(aliceWithCorrectPin));
        when(accountRepo.findById("bob@demo")).thenReturn(Optional.of(bob));
        Transaction rejectedTx = new Transaction();
        rejectedTx.setStatus(Transaction.Status.REJECTED);
        rejectedTx.setRejectionReason("WRONG_PIN");
        when(transactionRepo.save(any())).thenReturn(rejectedTx);

        // Instruction has a WRONG pinHash
        PaymentInstruction wrongPinInstruction = new PaymentInstruction(
                "alice@demo", "bob@demo", new BigDecimal("200.00"),
                "wrong-pin-hash", "nonce-wp", Instant.now().toEpochMilli());

        Transaction result = settlementService.settle(wrongPinInstruction, "f1f2f3f4f5f6f1f2f3f4f5f6f1f2f3f4f5f6f1f2f3f4f5f6f1f2f3f4f5f6f1f2",
                "bridge-1", 2, "phone-alice|OFFLINE|1000 → phone-bridge|ONLINE|1001");

        assertThat(result.getStatus()).isEqualTo(Transaction.Status.REJECTED);
        assertThat(result.getRejectionReason()).isEqualTo("WRONG_PIN");
        verify(accountRepo, never()).save(any(Account.class)); // no balance mutation
    }

    @Test
    @DisplayName("Insufficient funds: returns REJECTED transaction, balances unchanged")
    void insufficientFundsReturnsRejected() {
        alice = new Account("alice@demo", "Alice", new BigDecimal("50.00"), "correct-pin-hash"); // only ₹50
        when(accountRepo.findById("alice@demo")).thenReturn(Optional.of(alice));
        when(accountRepo.findById("bob@demo")).thenReturn(Optional.of(bob));
        Transaction rejectedTx = new Transaction();
        rejectedTx.setStatus(Transaction.Status.REJECTED);
        when(transactionRepo.save(any())).thenReturn(rejectedTx);

        Transaction result = settlementService.settle(instruction, "b2c3d4e5f6a7b2c3d4e5f6a7b2c3d4e5f6a7b2c3d4e5f6a7b2c3d4e5f6a7b2c3", "bridge-1", 2,
                "phone-alice|OFFLINE|1000 → phone-bridge|ONLINE|1001");

        assertThat(result.getStatus()).isEqualTo(Transaction.Status.REJECTED);
        // Balances must be unchanged
        assertThat(alice.getBalance()).isEqualByComparingTo("50.00");
        assertThat(bob.getBalance()).isEqualByComparingTo("500.00");
        // accounts.save should NOT be called (no balance mutation)
        verify(accountRepo, never()).save(any(Account.class));
    }

    @Test
    @DisplayName("Unknown sender VPA throws IllegalArgumentException")
    void unknownSenderThrows() {
        when(accountRepo.findById("alice@demo")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                settlementService.settle(instruction, "c3d4e5f6a7b8c3d4e5f6a7b8c3d4e5f6a7b8c3d4e5f6a7b8c3d4e5f6a7b8c3d4", "bridge-1", 1, "phone-alice|OFFLINE|1000"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("alice@demo");
    }

    @Test
    @DisplayName("Unknown receiver VPA throws IllegalArgumentException")
    void unknownReceiverThrows() {
        when(accountRepo.findById("alice@demo")).thenReturn(Optional.of(alice));
        when(accountRepo.findById("bob@demo")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                settlementService.settle(instruction, "d4e5f6a7b8c9d4e5f6a7b8c9d4e5f6a7b8c9d4e5f6a7b8c9d4e5f6a7b8c9d4e5", "bridge-1", 1, "phone-alice|OFFLINE|1000"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("bob@demo");
    }

    @Test
    @DisplayName("Zero amount throws IllegalArgumentException")
    void zeroAmountThrows() {
        instruction = new PaymentInstruction(
                "alice@demo", "bob@demo",
                BigDecimal.ZERO, "pin", "nonce-002",
                Instant.now().toEpochMilli()
        );
        when(accountRepo.findById("alice@demo")).thenReturn(Optional.of(alice));
        when(accountRepo.findById("bob@demo")).thenReturn(Optional.of(bob));

        assertThatThrownBy(() ->
                settlementService.settle(instruction, "e5f6a7b8c9d0e5f6a7b8c9d0e5f6a7b8c9d0e5f6a7b8c9d0e5f6a7b8c9d0e5f6", "bridge-1", 1, "phone-alice|OFFLINE|1000"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Minimum");
    }
}

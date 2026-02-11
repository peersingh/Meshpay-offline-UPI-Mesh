package com.demo.upimesh.exception;

/**
 * Thrown when a sender does not have enough balance to complete a payment.
 */
public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(String senderVpa, String balance, String required) {
        super(String.format("Insufficient funds for %s: balance ₹%s, required ₹%s",
                senderVpa, balance, required));
    }
}

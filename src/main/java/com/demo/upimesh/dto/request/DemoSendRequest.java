package com.demo.upimesh.dto.request;

import java.math.BigDecimal;

/**
 * Request body for POST /api/demo/send.
 * Extracted from ApiController to keep DTOs in a dedicated layer.
 */
public class DemoSendRequest {
    public String senderVpa;
    public String receiverVpa;
    public BigDecimal amount;
    public String pin;
    public Integer ttl;
    public String startDevice;
}

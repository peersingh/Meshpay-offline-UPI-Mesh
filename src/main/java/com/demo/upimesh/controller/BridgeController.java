package com.demo.upimesh.controller;

import com.demo.upimesh.model.MeshPacket;
import com.demo.upimesh.service.BridgeIngestionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * THE PRODUCTION ENDPOINT.
 *
 * In a real deployment, the Android app's bridge logic POSTs here whenever
 * the device has internet and is holding mesh packets.
 *
 * POST /api/bridge/ingest
 */
@RestController
@RequestMapping("/api/bridge")
public class BridgeController {

    @Autowired
    private BridgeIngestionService bridge;

    @PostMapping("/ingest")
    public ResponseEntity<?> ingest(
            @RequestBody MeshPacket packet,
            @RequestHeader(value = "X-Bridge-Node-Id", defaultValue = "unknown") String bridgeNodeId,
            @RequestHeader(value = "X-Hop-Count", defaultValue = "0") int hopCount) {

        BridgeIngestionService.IngestResult result = bridge.ingest(packet, bridgeNodeId, hopCount);
        return ResponseEntity.ok(result);
    }
}

package com.demo.upimesh.controller;

import com.demo.upimesh.crypto.ServerKeyHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Exposes the server's RSA public key so simulated sender devices can
 * encrypt payment packets before injecting them into the mesh.
 */
@RestController
@RequestMapping("/api")
public class KeyController {

    @Autowired
    private ServerKeyHolder serverKey;

    @GetMapping("/server-key")
    public Map<String, String> getServerPublicKey() {
        return Map.of(
                "publicKey", serverKey.getPublicKeyBase64(),
                "algorithm", "RSA-2048 / OAEP-SHA256",
                "hybridScheme", "RSA-OAEP encrypts an AES-256-GCM session key"
        );
    }
}

package com.demo.upimesh.exception;

/**
 * Thrown when a MeshPacket's ciphertext cannot be decrypted — either
 * it was tampered with in transit, or it was encrypted with a different key.
 */
public class PacketDecryptionException extends RuntimeException {
    public PacketDecryptionException(String packetId, String cause) {
        super(String.format("Failed to decrypt packet [%s]: %s", packetId, cause));
    }
}

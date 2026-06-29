# MeshPay - Offline UPI Mesh Payment System

> **UPI payments that work without internet** -- payments hop phone-to-phone via Bluetooth mesh and settle the moment any device in the chain reaches connectivity.

---

## Demo Recording

> Full flow: inject payment -> gossip rounds -> settlement -> wrong PIN rejection

![MeshPay Demo](assets/demo.png)

*Alice pays Bob Rs.750 offline. The packet gossips through 5 devices, settles the moment the bridge phone gets 4G, and leaves a permanent proof-of-offline hop trail in the ledger. A second payment with PIN 9999 is correctly rejected.*

---

## The Problem

UPI fails the moment you lose internet -- underground metros, rural villages, stadium crowds, or network outages. Yet the money is right there in the account. The infrastructure exists. Only the last-mile connectivity is missing.

---

## The Solution

MeshPay treats a payment as an **encrypted packet** that gossips through nearby phones like an epidemic, and settles exactly once when any phone in the chain gets internet -- similar to how WhatsApp messages queue and deliver, but applied to financial transactions with strong cryptographic guarantees.

```
  Alice's Phone           Stranger's Phone        Bridge Phone (4G)
  ─────────────           ────────────────        ─────────────────
  ┌──────────┐            ┌──────────┐            ┌──────────┐
  │ OFFLINE  │──BLE──────>│ OFFLINE  │──BLE──────>│  ONLINE  │──HTTP──> Bank Server
  │          │            │          │            │          │          (Settlement)
  │ Encrypts │            │  Relays  │            │ Uploads  │
  │  packet  │            │ blindly  │            │  packet  │
  └──────────┘            └──────────┘            └──────────┘
```

**Key insight:** Intermediate phones relay the encrypted packet without ever being able to read it. Only the bank's server has the private key to decrypt.

---

## Architecture

```
┌─────────────────────────────────────────────────────────┐
│                    Spring Boot Backend                   │
│                                                         │
│  ┌─────────────┐   ┌──────────────┐   ┌─────────────┐  │
│  │  Mesh Layer │   │  Ingestion   │   │ Settlement  │  │
│  │             │   │  Pipeline    │   │  Service    │  │
│  │VirtualDevice│   │              │   │             │  │
│  │ (simulates  │   │ 1. Hash      │   │ 1. Verify   │  │
│  │  BLE phone) │   │ 2. Idempotency   │    PIN hash │  │
│  │             │   │ 3. Decrypt   │   │ 2. Check    │  │
│  │MeshSimulator│   │ 4. Freshness │   │    balance  │  │
│  │  Service    │   │ 5. ─────────>│   │ 3. Debit /  │  │
│  └─────────────┘   └──────────────┘   │    Credit   │  │
│                                       │ 4. Persist  │  │
│                                       └─────────────┘  │
│                                                         │
│  ┌──────────────────────────────────────────────────┐   │
│  │             H2 In-Memory Database                │   │
│  │         accounts  |  transactions                │   │
│  └──────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────┘
```

### Key Components

| Component | Package | Role |
|---|---|---|
| `HybridCryptoService` | `crypto/` | RSA-OAEP + AES-256-GCM encryption/decryption |
| `VirtualDevice` | `mesh/` | Simulates a phone holding packets (BLE layer) |
| `MeshSimulatorService` | `service/` | Gossip protocol, bridge flush |
| `BridgeIngestionService` | `service/` | Full pipeline: hash -> idempotency -> decrypt -> freshness -> settle |
| `SettlementService` | `service/` | PIN check, amount validation, atomic debit/credit |
| `IdempotencyService` | `service/` | ConcurrentHashMap-based dedup (Redis equivalent) |

---

## Security Design

| Threat | Defence |
|---|---|
| **Eavesdropping** | AES-256-GCM encryption -- relay phones see only opaque bytes |
| **Tampering** | GCM authentication tag -- any single-bit change breaks decryption |
| **Replay attack** | `signedAt` timestamp -- packet rejected if > 24 hours old |
| **Double spend** | SHA-256(ciphertext) as idempotency key -- `ConcurrentHashMap.putIfAbsent` is atomic, exactly one of N concurrent bridge uploads settles |
| **Wrong PIN** | SHA-256(PIN) stored per-account, verified at settlement -- wrong PIN -> `REJECTED (WRONG_PIN)` in ledger |
| **Concurrent balance corruption** | `@Version` on `Account` -- JPA optimistic locking throws on conflicting concurrent updates |

### Why SHA-256(ciphertext) and not packet ID as the idempotency key?

A malicious relay could rewrite `packetId`. But the ciphertext is authenticated by AES-GCM -- any modification causes decryption failure. Two legitimate copies of the same packet produce **identical ciphertexts**, hence identical hashes -> exactly-once delivery even across multiple bridges uploading in parallel.

---

## Tech Stack

- **Java 17** + **Spring Boot 3.3**
- **Spring Data JPA** + **H2** in-memory database (swap to PostgreSQL for production)
- **Thymeleaf** live demo dashboard
- **JUnit 5** + **Mockito** -- 24 passing tests
- Self-contained fat JAR, no external dependencies needed to run

---

## Quick Start

**Prerequisites:** Java 17+

```bash
# Clone
git clone https://github.com/peersingh/Meshpay-offline-UPI-Mesh.git
cd Meshpay-offline-UPI-Mesh

# Run (downloads dependencies on first run ~2 min)
./mvnw spring-boot:run
# Windows:
mvnw.cmd spring-boot:run
```

Open **http://localhost:8080**

**Or run the pre-built JAR:**
```bash
java -jar upi-offline-mesh-0.0.1-SNAPSHOT.jar
```

---

## Demo Walkthrough

The dashboard walks you through the full flow in 3 steps:

### Step 1 -- Inject Payment (Offline)
Select sender, receiver, enter amount and PIN -> click **Inject into Mesh**

The backend simulates the sender phone:
1. Builds `PaymentInstruction` (VPA pair, amount, SHA-256(PIN), UUID nonce, timestamp)
2. Generates a fresh per-packet AES-256 key
3. Encrypts the instruction with AES-GCM
4. Wraps the AES key with RSA-OAEP (server's public key, cached from a prior online session)
5. Injects the opaque blob at the sender's device -- relay phones will never be able to read it

### Step 2 -- Gossip (Offline)
Click **Run Gossip Round** one or more times.

Simulates Bluetooth range exchange -- every offline device shares its packets with nearby devices, TTL decrements each hop. The bridge device (the stranger with 4G outside) accumulates the packet.

### Step 3 -- Bridge Settles (Online)
Click **Bridges Upload to Backend**

Bridge phones upload in **parallel** to `/api/bridge/ingest`. The server pipeline:
1. SHA-256 hashes the ciphertext
2. Atomically claims the hash -- only 1 of N parallel uploads proceeds
3. Decrypts with private key (any tampering detected here)
4. Checks freshness (rejects if > 24h old)
5. Verifies PIN hash against stored account hash
6. Checks balance
7. Atomically debits sender + credits receiver in a single DB transaction
8. Records the **Proof of Offline Trail** in the ledger

### The Proof
The Transaction Ledger shows exactly which devices the payment traveled through:

```
[OFFLINE] phone-alice -> [OFFLINE] phone-bob -> [OFFLINE] phone-carol -> [ONLINE] phone-bridge
```

Every `[OFFLINE]` badge = a device with no internet. The `[ONLINE]` badge = the bridge that finally had internet. This chain is stored permanently in the DB.

---

## REST API

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/demo/send` | Simulate sender phone creating + injecting a packet |
| `GET` | `/api/mesh/state` | Device state + idempotency cache size |
| `POST` | `/api/mesh/gossip` | Run one gossip round |
| `POST` | `/api/mesh/flush` | Bridge nodes upload to backend (triggers settlement) |
| `POST` | `/api/mesh/reset` | Clear mesh + cache |
| `GET` | `/api/accounts` | All account balances |
| `GET` | `/api/transactions` | Latest 20 transactions |
| `GET` | `/api/transactions?vpa=alice@demo` | Transaction history for a specific user |
| `GET` | `/api/keys/public` | Server RSA public key (what phones cache) |

### Example: Send Payment
```json
POST /api/demo/send
{
  "senderVpa":   "alice@demo",
  "receiverVpa": "bob@demo",
  "amount":      500.00,
  "pin":         "1234",
  "ttl":         5,
  "startDevice": "phone-alice"
}
```

---

## Tests

```bash
./mvnw test
```

**24 tests, 0 failures:**

| Test Class | Tests | Covers |
|---|---|---|
| `SettlementServiceTest` | 6 | Happy path, wrong PIN, insufficient funds, unknown VPA, amount limits |
| `IdempotencyServiceTest` | 6 | Claim once, duplicate drops, TTL eviction |
| `BridgeIngestionServiceTest` | 5 | Full pipeline: valid, duplicate, stale, tampered |
| `IdempotencyConcurrencyTest` | 3 | 100 threads race on same hash -- exactly 1 settles |
| `BridgeControllerTest` | 4 | HTTP layer + validation |

---

## Demo Accounts

Default PIN for all accounts: **1234**

| VPA | Holder | Starting Balance |
|---|---|---|
| alice@demo | Alice | Rs. 5,000 |
| bob@demo | Bob | Rs. 1,000 |
| carol@demo | Carol | Rs. 2,500 |
| dave@demo | Dave | Rs. 500 |

Limits: **Rs. 1 minimum - Rs. 1,00,000 maximum** per transaction (RBI UPI limits)

> Note: H2 database is in-memory -- balances reset on every server restart. This is intentional for demos.

---

## Production Considerations

| Item | This Demo | Production |
|---|---|---|
| Database | H2 in-memory | PostgreSQL / MySQL |
| Idempotency cache | `ConcurrentHashMap` | Redis `SETNX` + TTL |
| BLE transport | Simulated in-process | Android BLE GATT |
| Key management | Generated at startup | HSM / AWS KMS |
| Authentication | None | OAuth2 / bank JWT |

---

## License

MIT
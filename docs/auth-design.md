# Authentication and device design

How Genesis Drop signs people in, decides which browser is which device, and
lets people add new devices or recover access. For deployment see
[`deploy/README.md`](../deploy/README.md).

## Three separate ideas

| Concept | What it is | Where it lives | Proves |
|---|---|---|---|
| **Account** | username and password | `user_tb` (BCrypt hash) | who you are (weakly) |
| **Passkey** | a WebAuthn credential. One account can have many, in a password manager, on a phone, on a security key or in the OS. | `passkey_credential_tb` (public key only) | who you are (strongly) |
| **Device** | one browser profile that can send and receive files. It holds a **device key**: an ECDSA P-256 key pair created by WebCrypto with the private half non-extractable, kept in IndexedDB. | `device_tb` (public key only) | which browser is making the request |

The old design merged passkey and device: one passkey per device, enforced with
a unique `device_id`. That broke when one passkey was used on several browsers
(synced passkeys, phone via QR code), and on Linux, where there is often no
built-in authenticator. Now:

- passkeys are only **login credentials**; an account can have any number, and
  so can a device (`device_id` on a passkey only records where it was created);
- a **device** is identified by possession of its device key, proven on every
  request that acts as that device.

```mermaid
erDiagram
    user_tb ||--o{ passkey_credential_tb : "signs in with"
    user_tb ||--o{ device_tb : owns
    device_tb |o--o{ passkey_credential_tb : "created on (optional)"
    user_tb ||--o{ recovery_code_tb : "has (hashed)"
    user_tb ||--o{ pairing_request_tb : "approves"
    user_tb ||--o{ audit_event_tb : "history"
    device_tb ||--o{ transfer_record_tb : "sends / receives"
```

## Sessions and tokens

Access tokens are HMAC-signed JWTs (`JWT_SECRET`), 1 hour by default (`JWT_TTL`).

| Claim | Meaning |
|---|---|
| `sub` | user id |
| `username` | for display |
| `amr` | how the session started: `pwd`, `passkey`, `pairing` or `recovery` |
| `did` | device id. Present only once this browser has proven its device key. |

A token with `did` is **bound**. It stops working at once when that device is
revoked: every request checks that the device still exists and is not revoked,
and revoking a device also closes its WebSocket. A bound browser renews its
token before expiry with `POST /api/devices/resume`, which needs a device proof.

## Device proofs

Requests that act as a device (send a file, list or download incoming files,
get a WebSocket ticket, resume a session) carry a proof of possession:

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser (device key in IndexedDB)
    participant S as Server
    B->>S: POST /api/devices/challenge {deviceId}
    S-->>B: challenge (random, single use, 2 minutes)
    Note over B: sign "genesis-drop/device-proof/v1\n" + deviceId + "\n" + challenge<br/>ECDSA P-256 / SHA-256, IEEE P1363 signature
    B->>S: request + header X-Device-Proof: deviceId.challenge.signature
    S->>S: challenge exists, unused, same user and device?<br/>device not revoked? signature valid for the stored public key?<br/>token's did (if any) equals deviceId?
    S-->>B: response
```

A copied token alone cannot act as a device: the attacker also needs the device
key, which page scripts cannot export. The old `?deviceId=` query parameter is
gone. The WebSocket uses a 30-second single-use ticket from
`POST /api/ws/ticket` (itself device-proven) instead of putting the JWT in the URL.

## Ways to set up a browser

After a password sign-in on a browser that is not a device yet, the user sees
**Set up this browser** with four options:

```mermaid
flowchart TD
    start([Password sign-in on a new browser]) --> known{Device key in this<br/>browser that the<br/>server still knows?}
    known -- yes --> resume[POST /api/devices/resume<br/>with device proof] --> ready([Ready])
    known -- no --> setup[[Set up this browser]]
    setup --> create[Create a passkey<br/>this device, phone via QR,<br/>or password manager]
    setup --> existing[Use an existing passkey]
    setup --> pair[Approve from another<br/>signed-in device]
    setup --> recovery[Use a recovery code]
    create --> bind[Server stores the new device's<br/>public key; token gets did]
    existing --> bind
    pair --> bind
    recovery --> bind
    bind --> ready
```

Passkey sign-in on the login page (username optional, discoverable credentials)
also binds the browser in the same request.

### Passkey ceremonies

- Registration options: attestation `none`, `residentKey: preferred`,
  `userVerification: preferred`, algorithms ES256 and RS256. There is **no
  `authenticatorAttachment`**, so browsers offer every kind of authenticator
  (platform, phone via QR/hybrid, security key, password manager). That was the
  Linux fix.
- `excludeCredentials` and `allowCredentials` carry ids only, no `transports`;
  restricting transports can hide the QR option.
- Verification: user presence required, user verification preferred (required
  only for approving a new device), origin must be in `WEBAUTHN_ORIGINS`,
  RP ID from that origin (`WEBAUTHN_RP_ID=auto`). `X-Forwarded-*` headers are not
  used for WebAuthn.
- Signature counter: synced passkeys always report 0, which is accepted. Once a
  credential has reported a counter above 0, a value that does not increase is
  rejected as a possible clone.
- Stored per passkey: label, created/last used, backup eligible/backed up (the
  UI shows "synced" or "on one device"), UV, AAGUID, transports.
- Challenges are random, single use and expire after 5 minutes.

### Approve from another device (pairing)

```mermaid
sequenceDiagram
    autonumber
    participant N as New browser (password session)
    participant S as Server
    participant O as Signed-in device
    N->>N: create device key
    N->>S: POST /api/devices/pairing {public key, name}
    S-->>N: code XXXX-XXXX, pollToken, approveUrl (5 minutes)
    Note over N: shows the code and a QR code of<br/>https://host/approve?c=CODE (rendered locally)
    loop every 2.5 s
        N->>S: POST /pairing/claim {pairingId, pollToken, signature}
        S-->>N: 202 pending
    end
    O->>S: POST /pairing/lookup {code}
    S-->>O: who is asking (name, browser, IP, time) + passkey options (UV required)
    O->>O: user checks the code, confirms with PIN or biometrics
    O->>S: POST /pairing/approve {code, assertion}
    S->>S: device created with N's public key (bound_via=approval)
    N->>S: POST /pairing/claim (signed with N's device key)
    S-->>N: 200 device + bound token (once)
```

- The code is 8 characters (Crockford base32, about 40 bits), stored only as an
  HMAC, single use, valid for 5 minutes. Lookups are rate limited per user
  (10/minute) and per IP (30/10 minutes).
- Only a bound device of the **same account** can look up and approve, and it
  must re-verify with a user-verifying passkey (or with the password if the
  account has no passkeys). The approver sees the requesting browser's details
  before approving, and can deny.
- Claiming needs the secret poll token **and** a signature from the key that was
  approved, so seeing the code is not enough to get the session.
- By default the new browser must be signed in with the password first
  (`PAIRING_ALLOW_ANONYMOUS=false`).

### Recovery codes

- 10 one-time codes (`XXXXX-XXXXX`), generated from a bound device, shown once,
  stored as BCrypt hashes. Regenerating invalidates the old set.
- Password sign-in plus one code binds a new device (`bound_via=recovery`).
- Rate limited: 5 attempts per user and 10 per IP every 15 minutes.

## Safety rails

- The last passkey can only be removed while unused recovery codes exist.
- The last device can only be removed while recovery codes exist or password
  enrollment is allowed.
- `ALLOW_PASSWORD_ENROLLMENT` (default `true`, the old behaviour) lets a
  password-only session add a passkey. With `false`, a password alone can no
  longer add credentials to an account that already has some; new devices then
  come through an existing passkey, pairing or a recovery code.
- Security events (sign-ins, passkeys and devices added, renamed or removed,
  approvals, recovery) go to `audit_event_tb` and are shown under
  **Security → Recent activity**.
- In-memory rate limits (per instance): password login 20/5 min per IP and
  10/5 min per username; registration 10/hour per IP; passkey login 30/5 min per
  IP; pairing creation 10/10 min per IP; device challenges 120/min per user.
- CORS allows only `WEBAUTHN_ORIGINS`. The H2 console is off and H2 is not in
  the production jar. Startup fails without `JWT_SECRET` outside the `dev` profile.

## Existing data

Flyway owns the schema. `V1` is the schema Hibernate created in the old
version. Existing databases are baselined at V1 on first start
(`baseline-on-migrate`):

| Migration | Change |
|---|---|
| `V2__multiple_credentials_per_device` (Java) | Finds the unique index on `passkey_credential_tb.device_id` through the catalog (its name was generated by Hibernate) and drops it; makes `device_id` nullable; widens `attested_credential_data` from TINYBLOB (255 bytes, too small for RS256 keys such as Windows Hello) to BLOB. |
| `V3__device_keys_pairing_recovery_audit` | Adds passkey metadata columns; device `public_key`, `key_alg`, `bound_via` (existing rows: `legacy`), `created_at` (backfilled), `revoked_at`; new tables `pairing_request_tb`, `recovery_code_tb`, `audit_event_tb`. |

Nothing is dropped except that one unique index. Old passkeys keep working.
Old devices have no device key (`bound_via=legacy`). The first time their owner
signs in with a passkey on that browser, the browser sends the device id the old
version stored (`gd.deviceId` in localStorage). If that passkey was registered
on that device and the device has no key yet, the server attaches the new key to
the **same device id**, so transfer history stays linked.
`LEGACY_DEVICE_UPGRADE=false` turns this off.

Tested: the H2 and MySQL 8.4 test suites seed a database exactly as the old
version left it, migrate it, and sign in with the old passkeys. The deployment
rehearsal did the same with a dump of a database written by the old code, and
the old code still runs on the migrated schema (rollback).

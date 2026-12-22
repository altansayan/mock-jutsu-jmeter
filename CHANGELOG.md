# Changelog

All notable changes to Mock Jutsu JMeter Plugin are documented here.

## [1.2.0] - 2026-12-22

Spec audit (2026-12) — parity with mock-jutsu (Python) 1.2.0 and mock-jutsu-java 1.1.0.
Every fix is covered by `SpecOracleTest`, whose expected values come from the published
standard rather than from Python's output (the old parity tests had locked bugs into both engines).

### Second audit (2026-12-11) — rule-by-rule against each standard
Same fixes as mock-jutsu-api / mock-jutsu-java: canonical IBAN with national check digits, SEPA QR RF line,
NACHA control totals, camt.053 layout, SEPA creditor id, Fedwire party tags, ISO 8583 DE90 + secondary bitmap,
EMV MPM mandatory fields, PIN block Format 3 fill A–F, German RVNR (12 chars, correct weights), embossable
cardholder names, DE passport, UK licence, postcodes, phone ranges, plates, century encoding in national IDs,
ISIN/NSIN, MIC/RIC, T+1/T+2, option expiry, ISBN ranges, IMEI RBI, EAN-8, VIN WMI, MQTT °F, bcrypt, X.509
validity, pcap checksums, user agent, IPv6, block hash, OHLCV volatility.
- **`apdu`, `ir_nec`, `ir_rc5`, `ir_raw`, `ndef_text`, `ndef_uri`, `nfc_tag`, `rfid_tag`, `vehicle` return JSON**
  (they returned Python-repr strings with single quotes / True / None that no JSON extractor could parse).
- `taxid` is locale-aware (returned a Turkish VKN for every locale); MRZ `lines` is a JSON array and
  Cyrillic/Turkish names are transliterated (RU names used to be stripped to an empty field).
- Tests: PIN Format 3 / RVN / bitmap / MRZ tests asserted the old behaviour and are rewritten from the standards.
  New CI job `spec-check` dumps the plugin's output and checks it with mock-jutsu-api's spec-rule catalogue.

### Changed and fixed — outside-in audit, second part (2026-12-22)
- `signature:secret..payload`: secret and payload are separated by two dots; `|` separates JMeter options.
- `reverse_regex`: `|` and `,` inside brackets belong to the pattern; backreferences and lookarounds work;
  a pattern that cannot be matched returns `MOCKJUTSU_INVALID` instead of a non-matching string.
- `ubl_invoice` passes the UBL-TR 1.2.1 XSD and the GİB schematron.
- Private key, WIF and keypair of wallets, policy and claim numbers are masked.
- E-mail and host names use only reserved `example.*` domains; `x509_cert` pairs algorithm, key size and a fictional CA.
- `username`, `email`, `policy_number`, `claim_number` rarely repeat; `public_ip` never from 100.64.0.0/10.
- Build: Jackson 2.21.10 (2.17.0 had published vulnerabilities; the plugin JAR never contained it).

### Fixed — outside-in audit (2026-12-22)
Masking (**values that used to stay readable are now masked**):
- `camt053`, `mt940`, `pain001`, `sepa_mandate`, `sepa_qr`, `transaction`: every IBAN and ACC account number inside the document.
- `fhir_patient`: list-valued `given` names and `birthDate`; `mrz_*`: every run of 4+ characters; `birthdate` in `14.05.1990` layout.
- **Fails closed:** a value the rule does not recognise is masked generically, a crashing rule returns only `*`,
  an unknown type name raises `UnknownDataTypeError` (all three returned the clear value).
- 27 types were not masked although mock-jutsu (Python) masks them: `jwt`, `bearertoken`, `api_key`, `iso8583_*`, `swift_mt103`,
  `nationalid`, `routing_number`, `address_*`, `insurance_id`, `emv_*`, `dicom_uid`, `ipv6`, `vehicle`, …

Parameters:
- One-sided ranges keep the given side: `balance` (min only / max only), `age`, `date_between`. `NaN` / infinity rejected.
- `pain001`, `sepa_mandate`: debtor account and BIC follow the locale (DE, FR, UK); a BIC's country always matches its IBAN.
- `patronymic`: returned an empty string for every locale but RU; now a Russian patronymic everywhere, like other national types.
- `tracking_number` (UPS): 19 characters and a random check digit; (FedEx) check digit now mod 11, no random 15-digit form.
- `tckn` prefix must be digits.

Other:
- `eth_wallet`, `btc_wallet`, `sol_wallet`: public key and address are derived from the private key (they were unrelated random
  values). A precomputed secp256k1 table and the JDK's Ed25519 keep the functions fast enough for load tests.
- Output no longer depends on the JVM's default locale: about 100 types contained Arabic or Persian digits on such machines.
- `__mockjutsuMasker` returns the `MOCKJUTSU_INVALID` marker for an unknown type.
- Docs named functions that do not exist (`__mockjutsu_bank_statement`, `_event_sourcing`, `_intl_ids`, `_pentest`, `_web`);
  a test now checks every function name in the README.
- CI `spec-check` puts slf4j on the class path (the wallet types were silently skipped), checks every qualifier and the masking.

### Breaking
- **Invalid input returns a marker instead of producing data.** Unknown type, unsupported locale, a
  qualifier on a type that takes none, or an invalid qualifier value returns
  `MOCKJUTSU_INVALID: <reason>` and is logged at WARN once per test run. The thread keeps running.
  Previously an `ERROR: ...` string or a silent default (a Visa number for `cardnum:mastercard`) was
  sent as test data. Add a Response Assertion on `MOCKJUTSU_INVALID` to fail such samples (see README).
  Direct Java calls (`MockJutsuRegistry.generate`, e.g. from Groovy) throw `MockJutsuException`.
- **Two capital letters that are not a supported locale are a wrong locale**, not a variable name:
  `iban|ES` returned a Turkish IBAN and stored it in `${ES}`. For a two-letter variable name give the
  locale too (`iban|TR|ES`). `iban|GB` now means UK (it also returned a Turkish IBAN).
- **Ranges are written `from..to`** in the functions: `balance:100..5000`, `date_between:2026-01-01..2026-06-30`,
  `ai_sparse_vector:1000..50`. The `|` form never worked there, because `|` separates options; it now returns a
  marker that shows the correct spelling. `MockJutsuRegistry.generate` still accepts `|` as well.
- `cardnetwork` returns `MASTERCARD` instead of `MC`; adds `DINERS` and `RUPAY`.

### Fixed
- `cardnum`: ISO/IEC 7812 IIN ranges — Mastercard 2221–2720, JCB 3528–3589 (≈40% invalid
  before), Discover 644–649, Mir 2200–2204, full Maestro list; Diners and RuPay; aliases
  (`mastercard`, `american express`, …).
- `figi` (no BM/BS), `npi` (first digit 1/2), `isbn13` (real registration groups, never 979-0),
  `tracking_number:usps` (USPS Pub 199 MOD 10), `emv_qr_*` (ASCII, EMVCo lengths),
  `age` (`30-30` → 30), `forex_rate` (EURUSD, inverse pairs; unsupported pairs fail).
- All silent `catch (... ignored)` qualifier parsers now report a clear message.

## [1.1.1] - 2026-07-29

### Performance
- **`ThreadLocal<SecureRandom>`** — `Randoms.SECURE` shared instance replaced with
  `ThreadLocal`; eliminates all lock contention under concurrent thread load.
- **`DateTimeFormatter` static constants** — all `DateTimeFormatter.ofPattern()` calls
  in 15 generator files promoted to `private static final` fields; eliminates
  per-invocation pattern parsing overhead.
- **`ThreadLocal<Mac>`** — per-call `Mac.getInstance("HmacSHA256")` replaced with
  `ThreadLocal` in `FinancialMarketsGen` and `MetaGen`; `mac.init()` resets the key
  each call so thread safety is preserved.
- **`ThreadLocal<MessageDigest>`** — per-call `MessageDigest.getInstance()` replaced
  with `ThreadLocal` in `CryptoFuzzGen` (SHA-256) and `EcCrypto` (SHA-256, SHA-512);
  `digest()` auto-resets state, no manual reset needed.

### CI
- **JMeter smoke test** — 426-sampler all-types `.jmx` plan runs on every PR via
  GitHub Actions; blocks merge on any sampler failure.
- **GitHub Step Summary** — JUnit results (pass/fail table per Java version) and
  JMeter results (pass/fail headline + top-10 slowest) rendered directly in the
  Actions UI.
- **Branch protection** — `build (17)`, `build (21)`, `build (25)`, `jmeter-smoke`
  required status checks enforced on `main`.

## [1.1.0] - 2026-07-26

### Added
- **SLF4J logging infrastructure** — all 39 generator classes now carry a
  `private static final Logger log` (no new dependency; JMeter ships SLF4J
  via `ApacheJMeter_core`). All 14 previously inconsistent `catch` blocks
  are standardised: `log.warn(message, e)` + `return "ERROR: ..."` so the
  stack trace lands in `jmeter.log` and the sample remains visible as failed
  rather than silently producing corrupt data. The `FinancialMarketsGen`
  silent swallow (zero-byte signature with no error signal) is the highest-
  priority fix in this change.
- **12 missing `_masked` types** added to registry and generators:
  `account_number_masked`, `micr_line_masked`, `transaction_description_masked`,
  `check_number_masked`, `payment_reference_masked`, `portfolio_id_masked`,
  `liquidity_pool_id_masked`, `policy_number_masked`, `claim_number_masked`,
  `sar_number_masked`, `ubo_ownership_percentage_masked`, `consent_id_masked`.
- **JMH benchmark module** — microbenchmark suite for hot-path generators;
  run with `mvn verify -pl benchmarks`.
- **CI hot-path logging lint guard** — build fails if `log.debug` or
  `log.info` is found inside `generators/`; only `log.warn` on exception
  paths is permitted, preventing accidental 10–50× throughput degradation.
- **`PerfMeasurement` — 423-case performance regression guard** covering all
  type+qualifier combinations through the real JMeter function interface:
  - *Fast* (397 types): 1 000 iterations each, ≤ 1.5 ms/call threshold —
    mirrors Python `test_performance.py` exactly.
  - *Heavy* (26 types — `oidc_token_set`, `jwks`, `eth/btc/sol_wallet`,
    `x509_cert`, `mnemonic`, `webauthn_credential`, `fido2_assertion`,
    `mt940`, `camt053`, `ubl_invoice`, `swift_mt103`, `pain001`,
    `fhir_patient`, `hl7_message`, `jwt_attack`, `asn1_fuzz`,
    `ai_embedding`, `ai_vector`, `oidc_token`): 10 iterations each with
    per-type calibrated thresholds (10–200 ms/call). Previously these types
    had zero test coverage.
  - All 423 tests run in ≈ 7.5 s on Java 17/21/25.

### Fixed
- **`CryptoFuzzGen`** — raw NUL byte (`\x00`) in source file caused the file
  to be detected as binary by Git and some IDEs; replaced with ` `
  Unicode escape.
- **JSON control-character escaping** — `\n`, `\r`, `\t`, and U+0000–001F
  control characters were not escaped in JSON string output across all
  generators; now correctly serialised per RFC 8259.
- `follower_count` upper-bound off-by-one in flaky unit test corrected.

### Performance
- **EC cryptography** (`eth_wallet`, `btc_wallet`, `sol_wallet`,
  `webauthn_credential`, `fido2_assertion`) — `BigInteger`-based scalar
  multiplication replaced with JDK-native `KeyPairGenerator` / `ECPoint`
  APIs. Measured improvement: 8–22 ms/call → < 0.15 ms/call.
- **`SecureRandom` consolidation** — per-call `new SecureRandom()` instances
  eliminated across all generators; replaced with a single
  `Randoms.SECURE` shared instance (thread-safe by JDK spec). Reduces
  lock contention under high thread counts.
- **`Pattern` constants** — all regex patterns in `MaskerUtil` and generators
  promoted to `static final` fields; eliminates per-call recompilation.
  Affected hot paths: JWT generation (double `SecureRandom` also fixed),
  IBAN masking, email masking.

### Refactored
- **O(1) type dispatch** — replaced 45 sequential `Set.contains()` checks in
  the function dispatcher with a single `Map<String, Supplier<String>>`
  lookup. Dispatch overhead drops from O(n) to O(1) regardless of type count.

### Changed
- Type count corrected from 340 to the accurate figure in docs and README.
- `varName` behaviour documented correctly: populated only when the parameter
  is non-empty and non-blank; previously docs implied it was always set.

## [1.0.1] - 2026-07-22

**Not backward compatible with 1.0.0.** The previous release's algorithms were
silently wrong for the majority of types — this release corrects them to match
the Python (`mockjutsu`) ground truth exactly. Any value previously generated
by 1.0.0 for an affected type (checksum, format, or structure) will differ
under 1.0.1. 1.0.0 is deprecated and should not be used.

### Fixed
- **273 mismatches** found and corrected across all 39 generator files, via a
  full audit comparing every shared type against the Python engine's real
  output (not just structural/exception checks).
- `ean13Check()` (shared by EAN-13, EAN-8, UPC-A, GS1-128) — checksum weight
  assignment was only coincidentally correct for even-length payloads
  (EAN-13); odd-length payloads (EAN-8, UPC-A, GS1-128) produced invalid
  check digits. Verified against official GS1 test vectors.
- `EcommerceGen.dhlTracking()` — Luhn checksum was computed over the "JD"
  prefix letters instead of the numeric body only.
- Turkish-locale JVM default `String.toUpperCase()`/`toLowerCase()` producing
  dotted/dotless İ instead of ASCII I in card-network and IBAN generation.
- `OidcGen` — real P-256 ECDSA (ES256) signing implemented from scratch
  (previously not cryptographically valid), verified against independent
  signature verification.
- `Fido2Gen` — real CBOR-encoded WebAuthn/FIDO2 attestation objects
  (previously placeholder structure).
- Numerous `str(dict)`-vs-`json.dumps()` output format mismatches (IoT and
  commerce types returning Python repr syntax instead of JSON).
- Wallet/crypto address derivation, BIP-39 mnemonics, and ~30 additional
  algorithm-level bugs from the original audit pass (see project memory for
  full list).
- Turkish-locale JVM default `String.format("%f"...)` (no explicit `Locale`)
  producing comma instead of period as the decimal separator — found in
  `TleGen` (epoch day), `EcommerceGen` (rating), `FinancialGen` (balance),
  and `LocationGen` (latitude/longitude). Caught by running the full existing
  JUnit suite (4183 tests) against the fix, which the original 273-mismatch
  audit had not exercised.
- Removed `sanctions_hit_masked` — a dead type registered in the JMeter
  dispatcher with no backing implementation and no Python counterpart.

### Changed
- `TelecomGen.imei()` and `BarcodeGen.ean13()` signatures adjusted as part of
  the correctness fixes; internal unit tests updated to match.
- Updated ~35 pre-existing unit test assertions that encoded the old (Java-only,
  pre-1.0.1) output format/casing/values instead of the real Python-parity
  behavior — verified each individually against Python ground truth before
  changing (casing of card type/status/category, IoT `str(dict)` vs JSON
  quoting, UK NIN/PAYE/German RVN/HRB spacing, `tx_hash`/`signature`/
  `timestamp_iso`/`swift_mt103` format assumptions, and others).

## [1.0.0] - 2026-06-01

### Initial Release
- 340 format-valid mock data types via JMeter custom functions
- Syntax: `${__mockjutsu_*(type|locale|varName|mask)}`
- 6 locales: TR, UK, US, DE, FR, RU
- Pipe-separated options: `${__mockjutsu_financial(cardnum:visa|TR|myVar|mask)}`
- Mask support: PCI DSS, GDPR, KVKK
- Zero external dependencies (fat JAR)
- 5955 tests passed
- Categories: financial, identity, healthcare, crypto, IoT, network and more

# Bidik experimental shot plans

This isolated Cargo workspace keeps server dependencies out of the APK. Run from `service`. The camera defaults to offline. Only explicit consent with a trusted HTTPS origin and 32-hex session token enables upload. Offline resets consent and the session is memory only. The app encodes one visible preview JPEG at quality 88, longest side ≤1024. It never sends a captured original, track history, or EXIF. The server decodes once, re-encodes all options including original at 512 px and sends one structured Responses request. The Android client rejects debug replays. On cancellation or changes outside a small luma tolerance, the result is discarded. This conservative check does not compensate for panning, independently moving subjects or featureless scenes.

## Debug without credentials

```sh
cargo test --locked
BIDIK_SESSIONS="$(openssl rand -hex 16)" BIDIK_PROVIDER=replay BIDIK_MAX_CALLS=3 cargo run --locked
# second terminal
curl -i http://127.0.0.1:8080/health
```

The HTTP test starts a loopback server, encodes a generated JPEG and checks authentication, malformed images, KEEP with X-Bidik-Replay, duplicate and rate-limit handling. No real image or external inference is used. See openapi.yaml. Session tokens are individually provisioned per installation by the operator, comma-separated, valid 15 minutes from service start. Never place them in git, logs, a screenshot or the APK.

## Authorized live pilot only

Use a private host behind a trusted TLS proxy with request, body and authorization logging disabled. Bind only to loopback or an isolated container network. Inject OPENAI_API_KEY and fresh BIDIK_SESSIONS from a server secret manager and transmit the corresponding session token privately. Only after approving a cost ceiling and configuring provider spending limits, run one process with one allowed inference.

```sh
BIDIK_PROVIDER=openai BIDIK_MAX_CALLS=1 BIDIK_TIMEOUT=6 cargo run --release --locked
```

Enter the HTTPS origin and short-lived session token in the app's online settings. Consent, then tap sparkle on a licensed scene. A valid response contains the original IDs and one SELECT, KEEP or NONE. All network failures leave manual operation available. No automatic retries. Disconnects may still incur charges after submission. The in-process UTC daily attempt cap defaults to zero, per-install cap is 20, concurrency two, and three upstream errors open a one-minute circuit. Attempts are reserved before upstream access. Restart loses the quota and duplicate cache. This is an operator-controlled pilot, not a durable billing limit or public deployment. Verify proxy timeouts, TLS, token rotation, provider access and actual retention before use.

The server pins [GPT-5.4 mini](https://developers.openai.com/api/docs/models/gpt-5.4-mini) snapshot 2026-03-17. Published standard input/output rates at review were USD 0.75/4.50 per million tokens. Image tokens count toward input and quota varies by account. See [image inputs](https://developers.openai.com/api/docs/guides/images-vision), [structured outputs](https://developers.openai.com/api/docs/guides/structured-outputs) and [data controls](https://developers.openai.com/api/docs/guides/your-data). The request uses store=false. This does not guarantee zero retention. No live latency, cost, access or quality claim.

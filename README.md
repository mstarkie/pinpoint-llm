# Pinpoint LLM service

Java 21 / Gradle / Spring Boot service for reviewing Pinpoint observations. It runs separately from `pinpoint-vtt`, on port **8081** by default.

## Run

Install Java 21 and start Ollama with the local model installed:

```powershell
ollama pull qwen3:4b
.\gradlew.bat test bootJar
.\gradlew.bat bootRun
```

Gradle uses `JAVA_HOME` to select its own JVM. If it still points to an older JDK on this workstation, set it for the current PowerShell session before running Gradle:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Zulu\zulu-21'
```

The project's Java toolchain is explicitly set to 21 regardless of Gradle's JVM.

Alternatively, run the built application:

```powershell
java -jar .\build\libs\pinpoint-llm-0.0.1-SNAPSHOT.jar
```

Health: `GET http://localhost:8081/actuator/health`. This reports application health, not model readiness. Ollama failures are reported when a review is requested.

In Spring Tools for Eclipse: **File > Import > Gradle > Existing Gradle Project**, select this directory, use the wrapper and Java 21, then run `PinpointLlmApplication` as a Spring Boot application.

## Public API

`POST /api/v1/observation-reviews`, `Content-Type: application/json`:

```json
{
  "markerId": "a0fc8229-67eb-4bcf-b333-11b236b60000",
  "title": "Loose mounting bracket",
  "severity": "Medium",
  "status": "Open",
  "notes": "The bracket moves slightly when touched. One fastener appears loose."
}
```

All fields are required. `markerId` is a UUID. Title must contain text and be at most 200 characters; notes must contain text and be at most 20,000 characters. Severity: `Low`, `Medium`, `High`, `Critical`. Status: `Open`, `InProgress`, `Blocked`, `Closed`. Values are case-sensitive.

Example response (timestamp varies):

```json
{
  "markerId": "a0fc8229-67eb-4bcf-b333-11b236b60000",
  "feedback": "Record the amount of movement and identify which fastener appears loose.",
  "reviewedAt": "2026-12-15T15:00:00Z"
}
```

The service returns feedback only; it does not save or modify observations. The headset can append a clearly labeled `AI feedback` section to Notes and mark the form as edited. Headset integration is not included in this project. Review is advisory and has no access to organizational standards or object images.

Errors use `application/problem+json`: 400 for invalid input, 502 for rejected/invalid provider responses, 503 for an unreachable provider, and 504 for a provider timeout. Provider error bodies are not returned to clients. Retrying a request generates a new review; there is no persistence or deduplication.

## Test with PowerShell or Postman

```powershell
$body = @{
    markerId = 'a0fc8229-67eb-4bcf-b333-11b236b60000'
    title = 'Loose mounting bracket'
    severity = 'Medium'
    status = 'Open'
    notes = 'One fastener appears loose. No measurements were taken.'
} | ConvertTo-Json

$result = Invoke-RestMethod -Uri 'http://localhost:8081/api/v1/observation-reviews' `
    -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 360
$result.feedback
```

Postman: choose POST, enter the URL above, select **Body > raw > JSON**, paste the request example and send. Allow enough time for the initial model load.

## Configuration

Set environment variables before starting the service, or edit `src/main/resources/application.properties`.

| Variable | Default | Purpose |
|---|---|---|
| `LLM_BIND_ADDRESS` | `0.0.0.0` | Service network interface; use `127.0.0.1` for workstation-only testing |
| `LLM_PORT` | `8081` | Service port |
| `LLM_PROVIDER` | `ollama` | Provider selection |
| `OLLAMA_BASE_URL` | `http://127.0.0.1:11434` | Ollama address as reached from the server |
| `OLLAMA_MODEL` | `qwen3:4b` | Installed model name |
| `OLLAMA_CONNECT_TIMEOUT` | `5s` | Provider connection timeout |
| `OLLAMA_READ_TIMEOUT` | `300s` | Provider response timeout |
| `OLLAMA_THINK` | `true` | Enable structured thinking for the installed Qwen3 template; only final answer content is returned |
| `OLLAMA_CONTEXT_TOKENS` | `4096` | Model context size |
| `OLLAMA_MAX_OUTPUT_TOKENS` | `2400` | Maximum generated tokens, including internal reasoning |

The notes character limit is independent of the model's token budget. Longer observations require a larger context and sufficient memory. The default is intended for short marker notes.

Ollama stays bound to localhost when it shares a workstation with this service. The headset calls the workstation's LAN IP on port 8081, with an appropriate Windows Firewall rule. This prototype has no authentication or TLS; use it on your trusted home test network.

## Replacing the LLM implementation

`ObservationReviewController` depends only on `ObservationReviewProvider`, whose method accepts an observation and returns feedback. `OllamaObservationReviewProvider` owns all Ollama request/response types, prompting, and error translation. Implement the interface in a new Spring bean with a matching `@ConditionalOnProperty`, configure its connection separately, and select it with `LLM_PROVIDER`. Keep the public request/response records unchanged. Unknown provider names fail at startup rather than silently selecting another provider.

The Ollama adapter uses `POST /api/chat` and non-streaming output. Structured thinking is enabled by default because the installed Qwen3 template opens a thinking section even when `think=false` is requested. With thinking enabled, Ollama separates reasoning from the final answer; the service returns only final answer content. When using a different model/template, `OLLAMA_THINK` can be changed without modifying the public API. Responses stopped by the token limit are rejected rather than returned as partial feedback. Increase `OLLAMA_MAX_OUTPUT_TOKENS` and, if necessary, `OLLAMA_READ_TIMEOUT` if the configured model cannot finish within the limits.

The server owns the review instructions and sends the observation in a separate user message. The model is asked to identify missing information without inventing facts or changing severity/status; this is a prompt, not a guarantee of correctness.

Automated tests exercise the public API and provider adapter against a local HTTP stub, including input validation, successful responses, provider errors, malformed responses, and timeouts. They do not require a model download.

Commit the Gradle wrapper (`gradle/`, `gradlew`, `gradlew.bat`); `.gradle/` and `build/` are generated and excluded.

## Voice operation proposals

`POST /api/v1/operation-proposals` prepares one operation for a selected marker. It never calls enterprise services. Example:

```json
{
  "operation": "createInspectionReport",
  "marker": {
    "markerId": "a0fc8229-67eb-4bcf-b333-11b236b60000",
    "title": "Loose bracket",
    "severity": "Medium",
    "status": "Open",
    "notes": "One fastener appears loose."
  }
}
```

Operations are `createInspectionReport`, `uploadInspectionReport`, and `emailInspectionReport`. Upload/email require the `reportId` returned by a previously confirmed create operation. Email can also include an `uploadId` to propose a link; otherwise it proposes an attachment. Identifiers and the marker snapshot are bound by the server from the request and are never generated by the model.

The model uses a JSON schema to draft operation-specific arguments. The server rejects a different operation, incomplete arguments, invented destinations/templates, and recipients outside the configured exact set. Successful responses include `proposalId`, `operation`, `marker`, optional report/upload IDs, `arguments`, `createdAt`, and `expiresAt`. Only the relevant fields of `arguments` will be executed. The model's separate thinking output is not returned.

`GET /api/v1/operation-proposals/{id}` returns the stored proposal without running the model again. `DELETE` at that URL cancels an unconfirmed proposal. Proposals expire after 10 minutes by default; storage is process-local and limited to 100 active proposals. Restarting the LLM service loses unconfirmed proposals. Expired/canceled proposals cannot start an execution.

| Environment variable | Default | Purpose |
|---|---|---|
| `OPERATION_TEMPLATE_ID` | `inspection-standard` | Allowed document template |
| `OPERATION_DESTINATION_ID` | `inspection-reports` | Allowed upload destination |
| `OPERATION_EMAIL_RECIPIENTS` | `reviewer@example.com` | Comma-separated recipient addresses; default is for stub testing |
| `OPERATION_PROPOSAL_TTL` | `10m` | Time allowed for confirmation after planning finishes |
| `OPERATION_THINK` | `false` | Thinking for operation planning; independent of observation review |

The proposal provider reuses the existing Ollama connection, model, context, token-budget, and timeout settings. It uses operation-specific JSON schemas and defaults to thinking disabled; the installed Qwen3 template works with this constrained JSON path even though observation review still requires thinking enabled. Planning only asks for the arguments needed by the requested operation. Increasing `OPERATION_THINK` to true can greatly increase latency and exhaust the output budget. Review and operation-proposal APIs remain independent. The headset presents the proposal and sends explicit confirmation to `pinpoint-services`; this service only prepares and retains proposals.

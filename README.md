# InquiroAI

InquiroAI is a grounded document question-answering (RAG) web application built with **Java 21**, **Spring Boot**, **HTML/CSS/JS**, local **All-MiniLM-L6-v2** ONNX embeddings, and the **Groq API**.

## Features

- Upload `.pdf`, `.docx`, and `.pptx` files in a pure HTML, CSS, and vanilla JavaScript web interface (single or multi-file drag-and-drop).
- Extract selectable PDF page text (Apache PDFBox), Word paragraphs and tables (Apache POI), and PowerPoint slide text and tables (Apache POI).
- Compute local 384-dimensional `all-MiniLM-L6-v2` embeddings in-process using Microsoft ONNX Runtime and a pure-Java BERT WordPiece tokenizer (`BertWordPieceTokenizer`), and index them in an isolated per-session in-memory cosine vector store.
- Generate grounded answers from retrieved document context using the Groq Chat Completions API (`openai/gpt-oss-120b` by default).
- Display deduplicated source citations (`file · page/slide/paragraph`) and inspectable retrieved chunks with cosine similarity match percentages.
- Instruct the model to reply with `"I could not find this in the documents."` when the uploaded documents do not contain the answer.

## How It Works

1. The HTML/CSS/JS frontend uploads documents to the Spring Boot backend (`POST /api/upload`).
2. `DocumentExtractorService` extracts text while retaining each unit's filename and location (`page N`, `paragraph N`, `table M, row R`, or `slide N`).
3. `DocumentChunker` splits text into overlapping 700-character chunks (100-character overlap) without crossing page, slide, paragraph, or table-row boundaries.
4. `MiniLmEmbeddingService` generates L2-normalized local embeddings in Java, and `InMemoryVectorStore` indexes them for the active session.
5. When a question is submitted (`POST /api/ask`), `QaEngineService` embeds the question, retrieves the top 4 closest chunks by cosine distance, and sends the grounded prompt to Groq (`GroqClientService`).
6. The answer, source citations, and expandable retrieved chunks are displayed in the chat UI.

## Prerequisites

- **Java 21** (JDK 21+)
- **Apache Maven 3.9+**
- A valid **Groq API key** (`GROQ_API_KEY`)

## Run Locally

From the repository root in PowerShell:

```powershell
Copy-Item .env.example .env
```

Edit `.env` and add your Groq API key and model ID:

```text
GROQ_API_KEY=your-groq-api-key
GROQ_MODEL_ID=openai/gpt-oss-120b
```

Start the Spring Boot application (serves both the REST API and the static HTML/CSS/JS frontend):

```powershell
mvn spring-boot:run
```

Or build an executable JAR and run it directly:

```powershell
mvn clean package
java -jar target/inquiroai-1.0.0.jar
```

Open `http://localhost:8080` in your browser and upload PDF, DOCX, or PPTX documents from the sidebar.

> **Note:** On Windows with Application Control / Smart App Control enabled, `InquiroAI` avoids unsigned third-party native tokenizer DLLs by running WordPiece tokenization in pure Java alongside Microsoft-signed ONNX Runtime (`com.microsoft.onnxruntime:onnxruntime`).

## Run Tests

Run the unit and Spring Boot integration test suite:

```powershell
mvn clean test
```

## Configuration

Settings in `src/main/resources/application.properties` can be overridden via `.env`, OS environment variables, or JVM/Spring CLI arguments:

| Property / Env Var | Default | Purpose |
| --- | --- | --- |
| `GROQ_API_KEY` | *(empty)* | Required Groq API bearer token |
| `GROQ_MODEL_ID` | `openai/gpt-oss-120b` | Groq chat completion model |
| `GROQ_BASE_URL` | `https://api.groq.com/openai/v1` | OpenAI-compatible Groq base URL |
| `PORT` / `server.port` | `8080` | HTTP server port |
| `inquiro.groq.timeout-seconds` | `45` | Groq API request timeout |
| `inquiro.groq.temperature` | `0.2` | Sampling temperature |
| `inquiro.rag.chunk-size` | `700` | Maximum characters per chunk |
| `inquiro.rag.chunk-overlap` | `100` | Overlap between adjacent chunks |
| `inquiro.rag.top-k` | `4` | Number of retrieved chunks per question |

## API Endpoints

- `GET /api/health` — Returns service health, active Groq model ID, and whether `GROQ_API_KEY` is configured.
- `POST /api/upload` — Multipart upload (`files`, optional `session_id`) returning `session_id`, `upload_signature`, `files`, `file_count`, `unit_count`, `chunk_count`, and `message`.
- `POST /api/ask` — JSON request (`{"session_id": "...", "question": "..."}`) returning `answer`, `sources`, and `chunks`.
- `DELETE /api/session/{sessionId}` — Clears an indexed document session from memory.

## Privacy and Limitations

- Document extraction, embeddings, and vector search run locally in memory for the active session (up to 100 in-memory sessions with LRU eviction).
- Only the top retrieved excerpts and your question are sent to Groq to generate an answer. Do not upload sensitive documents unless you are comfortable sending excerpts to the Groq API.
- Answer generation uses the Groq Chat Completions API with a 45-second timeout and requires internet access plus a valid `GROQ_API_KEY`.
- Scanned PDFs without selectable text are not OCR-processed.
- Default upload limits are 50 MB per file and 200 MB per request.
- Always verify cited answers against the original documents (`page`, `slide`, `paragraph`, or `table, row`).

## Project Files

| File / Directory | Purpose |
| --- | --- |
| `pom.xml` | Maven build configuration (Spring Boot 3.4.4, Java 21, PDFBox, Apache POI, ONNX Runtime, All-MiniLM-L6-v2 model) |
| `.env.example` | Sample environment file for `GROQ_API_KEY` and `GROQ_MODEL_ID` |
| `src/main/resources/application.properties` | Server, multipart upload, Groq, and RAG configuration |
| `src/main/java/com/inquiroai/InquiroAiApplication.java` | Spring Boot application entry point |
| `src/main/java/com/inquiroai/config/` | `InquiroProperties` and `DotenvEnvironmentPostProcessor` (`.env` loader) |
| `src/main/java/com/inquiroai/controller/` | `QaController` REST endpoints and `ApiExceptionHandler` JSON error mapping |
| `src/main/java/com/inquiroai/dto/` | Request and response records |
| `src/main/java/com/inquiroai/service/` | PDF/DOCX/PPTX extraction, boundary-preserving chunking, pure-Java WordPiece tokenizer, ONNX MiniLM embeddings, cosine vector store, Groq HTTP client, and session/Q&A orchestration |
| `src/main/resources/static/` | Pure HTML (`index.html`), CSS (`css/styles.css`), and vanilla JS (`js/api.js`, `js/app.js`) frontend |
| `src/test/java/com/inquiroai/` | JUnit 5 unit tests and Spring Boot `MockMvc` integration tests |

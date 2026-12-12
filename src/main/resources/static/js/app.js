import { askQuestion, clearSession, fetchHealth, uploadDocuments } from "./api.js";

const REFUSAL_SENTENCE = "I could not find this in the documents.";

const STARTER_PROMPTS = [
  "Give me a concise summary of the main topics covered.",
  "What are the key takeaways or conclusions?",
  "List any important definitions, frameworks, or metrics mentioned.",
];

const COPY_ICON_SVG = `
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <rect x="9" y="9" width="13" height="13" rx="2" ry="2" />
    <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
  </svg>
`;

const CHECK_ICON_SVG = `
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <polyline points="20 6 9 17 4 12" />
  </svg>
`;

const SPARK_ICON_SVG = `
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M12 3l1.9 5.8L20 11l-6.1 2.2L12 19l-1.9-5.8L4 11l6.1-2.2L12 3z" />
  </svg>
`;

const state = {
  selectedFiles: [],
  sessionId: null,
  indexStats: null,
  isReady: false,
  isIndexing: false,
  isAsking: false,
  conversation: [],
};

const el = {
  dropzone: document.getElementById("dropzone"),
  dropzoneTitle: document.getElementById("dropzone-title"),
  fileInput: document.getElementById("file-input"),
  fileBlock: document.getElementById("file-block"),
  fileCount: document.getElementById("file-count"),
  fileList: document.getElementById("file-list"),
  clearDocsBtn: document.getElementById("clear-docs-btn"),
  statsGrid: document.getElementById("stats-grid"),
  unitCount: document.getElementById("unit-count"),
  chunkCount: document.getElementById("chunk-count"),
  techPill: document.getElementById("tech-pill"),
  statusPill: document.getElementById("status-pill"),
  statusText: document.getElementById("status-text"),
  clearChatBtn: document.getElementById("clear-chat-btn"),
  configBanner: document.getElementById("config-banner"),
  indexingBanner: document.getElementById("indexing-banner"),
  indexNotice: document.getElementById("index-notice"),
  emptyState: document.getElementById("empty-state"),
  starterBox: document.getElementById("starter-box"),
  starterChips: document.getElementById("starter-chips"),
  chatThread: document.getElementById("chat-thread"),
  thinkingRow: document.getElementById("thinking-row"),
  chatEnd: document.getElementById("chat-end"),
  askWarning: document.getElementById("ask-warning"),
  askError: document.getElementById("ask-error"),
  composerForm: document.getElementById("composer-form"),
  questionInput: document.getElementById("question-input"),
  sendButton: document.getElementById("send-button"),
  sendLabel: document.getElementById("send-label"),
};

function formatFileSize(bytes) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

function getFileTypeMeta(filename) {
  const ext = filename.split(".").pop()?.toLowerCase() || "";
  if (ext === "pdf") return { label: "PDF", className: "badge-pdf" };
  if (ext === "docx") return { label: "DOCX", className: "badge-docx" };
  if (ext === "pptx") return { label: "PPTX", className: "badge-pptx" };
  return { label: "DOC", className: "badge-default" };
}

function formatSimilarity(distance) {
  if (typeof distance !== "number" || Number.isNaN(distance)) return null;
  const similarity = Math.max(0, Math.min(1, 1 - distance));
  return `${Math.round(similarity * 100)}% match`;
}

function setBanner(node, type, text) {
  if (!text) {
    node.hidden = true;
    node.textContent = "";
    node.className = "banner";
    return;
  }
  node.className = `banner banner-${type}`;
  node.textContent = text;
  node.hidden = false;
}

function renderStatus() {
  el.indexingBanner.hidden = !state.isIndexing;
  el.dropzoneTitle.textContent = state.isIndexing
    ? "Indexing documents..."
    : "Drop files or click to browse";
  el.dropzone.classList.toggle("dropzone-disabled", state.isIndexing);

  el.statusPill.classList.remove("status-idle", "status-indexing", "status-ready");
  if (state.isIndexing) {
    el.statusPill.classList.add("status-indexing");
    el.statusText.textContent = "Indexing...";
  } else if (state.isReady) {
    el.statusPill.classList.add("status-ready");
    el.statusText.textContent = `Ready • ${state.indexStats?.chunkCount || 0} chunks`;
  } else {
    el.statusPill.classList.add("status-idle");
    el.statusText.textContent = "No documents indexed";
  }

  const inputDisabled = !state.isReady || state.isAsking || state.isIndexing;
  el.questionInput.disabled = inputDisabled;
  el.sendButton.disabled = inputDisabled;
  el.sendLabel.textContent = state.isAsking ? "Asking" : "Ask";
  el.questionInput.placeholder = state.isReady
    ? "Ask anything about your uploaded documents..."
    : "Upload PDF, DOCX, or PPTX files in the sidebar to start...";

  el.clearDocsBtn.disabled = state.isIndexing || state.isAsking;
  el.clearChatBtn.hidden = state.conversation.length === 0;
  el.clearChatBtn.disabled = state.isAsking;

  el.emptyState.hidden = state.isReady || state.isIndexing;
  el.starterBox.hidden = !(state.isReady && state.conversation.length === 0 && !state.isAsking);
  el.thinkingRow.hidden = !state.isAsking;
}

function renderSidebarFiles() {
  if (state.selectedFiles.length === 0) {
    el.fileBlock.hidden = true;
    el.fileList.replaceChildren();
    el.statsGrid.hidden = true;
    return;
  }

  el.fileBlock.hidden = false;
  const count = state.selectedFiles.length;
  el.fileCount.textContent = `${count} file${count > 1 ? "s" : ""} loaded`;

  const fragment = document.createDocumentFragment();
  for (const file of state.selectedFiles) {
    const meta = getFileTypeMeta(file.name);
    const li = document.createElement("li");
    li.className = "file-item";

    const badge = document.createElement("span");
    badge.className = `file-badge ${meta.className}`;
    badge.textContent = meta.label;

    const info = document.createElement("div");
    info.className = "file-meta";

    const nameSpan = document.createElement("span");
    nameSpan.className = "file-name";
    nameSpan.title = file.name;
    nameSpan.textContent = file.name;

    const sizeSpan = document.createElement("span");
    sizeSpan.className = "file-size";
    sizeSpan.textContent = formatFileSize(file.size);

    info.append(nameSpan, sizeSpan);
    li.append(badge, info);
    fragment.appendChild(li);
  }
  el.fileList.replaceChildren(fragment);

  if (state.indexStats) {
    el.unitCount.textContent = String(state.indexStats.unitCount);
    el.chunkCount.textContent = String(state.indexStats.chunkCount);
    el.statsGrid.hidden = false;
  } else {
    el.statsGrid.hidden = true;
  }
}

function createCopyButton(answerText) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = "copy-button";

  const resetLabel = () => {
    button.innerHTML = `${COPY_ICON_SVG}<span>Copy</span>`;
  };
  resetLabel();

  let timerId = null;
  button.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(answerText);
      button.innerHTML = `${CHECK_ICON_SVG}<span>Copied</span>`;
      if (timerId) clearTimeout(timerId);
      timerId = setTimeout(resetLabel, 1800);
    } catch {
      // Clipboard access may be unavailable in restricted contexts.
    }
  });
  return button;
}

function createTurnElement(turn) {
  const article = document.createElement("article");
  article.className = "turn-block";

  // User question bubble
  const userRow = document.createElement("div");
  userRow.className = "message-row message-user";
  const userBubble = document.createElement("div");
  userBubble.className = "msg-bubble user-bubble";
  userBubble.textContent = turn.question;
  userRow.appendChild(userBubble);

  // Assistant answer card
  const assistantRow = document.createElement("div");
  assistantRow.className = "message-row message-assistant";

  const avatar = document.createElement("div");
  avatar.className = "assistant-avatar";
  avatar.setAttribute("aria-hidden", "true");
  avatar.innerHTML = SPARK_ICON_SVG;

  const card = document.createElement("div");
  card.className = "assistant-card";

  const header = document.createElement("div");
  header.className = "assistant-card-header";
  const label = document.createElement("span");
  label.className = "assistant-label";
  label.textContent = "InquiroAI";
  header.append(label, createCopyButton(turn.result.answer || ""));

  const answerText = (turn.result.answer || "").trim();
  const isRefusal = answerText === REFUSAL_SENTENCE;

  const answerDiv = document.createElement("div");
  answerDiv.className = `assistant-answer${isRefusal ? " answer-refusal" : ""}`;
  answerDiv.textContent = turn.result.answer || "";

  card.append(header, answerDiv);

  if (!isRefusal && Array.isArray(turn.result.sources) && turn.result.sources.length > 0) {
    const citationsBlock = document.createElement("div");
    citationsBlock.className = "citations-block";

    const citationsLabel = document.createElement("span");
    citationsLabel.className = "citations-label";
    citationsLabel.textContent = "Sources";

    const citationsList = document.createElement("div");
    citationsList.className = "citations-list";

    for (const item of turn.result.sources) {
      const pill = document.createElement("span");
      pill.className = "citation-pill";
      pill.textContent = `${item.file} · ${item.source}`;
      citationsList.appendChild(pill);
    }

    citationsBlock.append(citationsLabel, citationsList);
    card.appendChild(citationsBlock);
  }

  if (Array.isArray(turn.result.chunks) && turn.result.chunks.length > 0) {
    const evidenceWrapper = document.createElement("div");
    evidenceWrapper.className = "evidence-wrapper";

    let expanded = false;
    const toggleBtn = document.createElement("button");
    toggleBtn.type = "button";
    toggleBtn.className = "evidence-toggle";
    toggleBtn.textContent = `Inspect retrieved chunks (${turn.result.chunks.length})`;

    const evidenceList = document.createElement("div");
    evidenceList.className = "evidence-list";
    evidenceList.hidden = true;

    for (const chunk of turn.result.chunks) {
      const item = document.createElement("div");
      item.className = "evidence-item";

      const meta = document.createElement("div");
      meta.className = "evidence-meta";

      const location = document.createElement("span");
      location.textContent = `${chunk.file} • ${chunk.source}`;
      meta.appendChild(location);

      const matchLabel = formatSimilarity(chunk.distance);
      if (matchLabel) {
        const badge = document.createElement("span");
        badge.className = "match-badge";
        badge.textContent = matchLabel;
        meta.appendChild(badge);
      }

      const textP = document.createElement("p");
      textP.className = "evidence-text";
      textP.textContent = chunk.text;

      item.append(meta, textP);
      evidenceList.appendChild(item);
    }

    toggleBtn.addEventListener("click", () => {
      expanded = !expanded;
      evidenceList.hidden = !expanded;
      toggleBtn.textContent = `${expanded ? "Hide" : "Inspect"} retrieved chunks (${turn.result.chunks.length})`;
    });

    evidenceWrapper.append(toggleBtn, evidenceList);
    card.appendChild(evidenceWrapper);
  }

  assistantRow.append(avatar, card);
  article.append(userRow, assistantRow);
  return article;
}

function renderConversation() {
  const fragment = document.createDocumentFragment();
  for (const turn of state.conversation) {
    fragment.appendChild(createTurnElement(turn));
  }
  el.chatThread.replaceChildren(fragment);
  scrollToBottom();
}

function scrollToBottom() {
  el.chatEnd.scrollIntoView({ behavior: "smooth" });
}

function renderStarterPrompts() {
  const fragment = document.createDocumentFragment();
  for (const prompt of STARTER_PROMPTS) {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "starter-chip";
    btn.textContent = prompt;
    btn.addEventListener("click", () => submitQuestion(prompt));
    fragment.appendChild(btn);
  }
  el.starterChips.replaceChildren(fragment);
}

async function processFiles(fileList) {
  const incoming = Array.from(fileList || []);
  if (incoming.length === 0 || state.isIndexing) return;

  state.selectedFiles = incoming;
  state.isReady = false;
  state.indexStats = null;
  state.isIndexing = true;
  state.conversation = [];

  setBanner(el.indexNotice, null, "");
  setBanner(el.askWarning, null, "");
  setBanner(el.askError, null, "");
  renderSidebarFiles();
  renderConversation();
  renderStatus();

  try {
    const data = await uploadDocuments(incoming, state.sessionId);
    state.sessionId = data.session_id;
    state.indexStats = {
      fileCount: data.file_count,
      unitCount: data.unit_count,
      chunkCount: data.chunk_count,
    };
    state.isReady = true;
    setBanner(
      el.indexNotice,
      "success",
      data.message || "Documents are ready. Ask a question below."
    );
  } catch (error) {
    state.isReady = false;
    setBanner(
      el.indexNotice,
      "error",
      error.message || "No readable text was found in the uploaded documents."
    );
  } finally {
    state.isIndexing = false;
    renderSidebarFiles();
    renderStatus();
    if (state.isReady) {
      el.questionInput.focus();
    }
  }
}

async function handleClearDocuments() {
  const activeId = state.sessionId;
  state.selectedFiles = [];
  state.sessionId = null;
  state.indexStats = null;
  state.isReady = false;
  state.conversation = [];
  el.questionInput.value = "";

  setBanner(el.indexNotice, null, "");
  setBanner(el.askWarning, null, "");
  setBanner(el.askError, null, "");
  renderSidebarFiles();
  renderConversation();
  renderStatus();

  try {
    await clearSession(activeId);
  } catch {
    // Ignore cleanup failures during local UI reset.
  }
}

async function submitQuestion(rawText) {
  if (!state.isReady || state.isAsking || state.isIndexing) return;

  setBanner(el.askWarning, null, "");
  setBanner(el.askError, null, "");

  const trimmed = rawText.trim();
  if (!trimmed) {
    setBanner(el.askWarning, "warning", "Enter a question before asking.");
    return;
  }

  el.questionInput.value = "";
  state.isAsking = true;
  renderStatus();
  scrollToBottom();

  try {
    const result = await askQuestion(state.sessionId, trimmed);
    state.conversation.push({ question: trimmed, result });
    renderConversation();
  } catch (error) {
    el.questionInput.value = trimmed;
    setBanner(el.askError, "error", error.message || "Failed to generate an answer.");
  } finally {
    state.isAsking = false;
    renderStatus();
    scrollToBottom();
    el.questionInput.focus();
  }
}

async function initHealthStatus() {
  try {
    const health = await fetchHealth();
    if (health?.model) {
      el.techPill.textContent = `AllMiniLM-L6-v2 • Cosine RAG • Groq (${health.model})`;
    }
    if (health && health.api_key_configured === false) {
      setBanner(
        el.configBanner,
        "warning",
        "GROQ_API_KEY is not configured yet. Add it to .env or environment variables before asking questions."
      );
    }
  } catch {
    // Keep UI functional if initial health check fails transiently.
  }
}

function bindEvents() {
  el.dropzone.addEventListener("click", () => {
    if (!state.isIndexing) el.fileInput.click();
  });

  el.dropzone.addEventListener("keydown", (event) => {
    if ((event.key === "Enter" || event.key === " ") && !state.isIndexing) {
      event.preventDefault();
      el.fileInput.click();
    }
  });

  el.dropzone.addEventListener("dragover", (event) => {
    event.preventDefault();
    if (!state.isIndexing) {
      el.dropzone.classList.add("dropzone-active");
    }
  });

  el.dropzone.addEventListener("dragleave", () => {
    el.dropzone.classList.remove("dropzone-active");
  });

  el.dropzone.addEventListener("drop", (event) => {
    event.preventDefault();
    el.dropzone.classList.remove("dropzone-active");
    if (!state.isIndexing) {
      processFiles(event.dataTransfer?.files);
    }
  });

  el.fileInput.addEventListener("change", (event) => {
    processFiles(event.target.files);
    event.target.value = "";
  });

  el.clearDocsBtn.addEventListener("click", handleClearDocuments);

  el.clearChatBtn.addEventListener("click", () => {
    if (state.isAsking) return;
    state.conversation = [];
    setBanner(el.askWarning, null, "");
    setBanner(el.askError, null, "");
    renderConversation();
    renderStatus();
  });

  el.composerForm.addEventListener("submit", (event) => {
    event.preventDefault();
    submitQuestion(el.questionInput.value);
  });
}

renderStarterPrompts();
bindEvents();
renderStatus();
initHealthStatus();

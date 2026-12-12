async function requestJson(url, options) {
  let response;
  try {
    response = await fetch(url, options);
  } catch {
    throw new Error(
      "Cannot reach the InquiroAI server. Make sure Spring Boot is running and refresh the page."
    );
  }

  let data = null;
  try {
    data = await response.json();
  } catch {
    data = null;
  }

  if (!response.ok) {
    const message =
      data?.detail || data?.message || `Request failed with status ${response.status}.`;
    throw new Error(message);
  }
  return data;
}

export async function fetchHealth() {
  return requestJson("/api/health");
}

export async function uploadDocuments(files, sessionId) {
  const formData = new FormData();
  for (const file of files) {
    formData.append("files", file);
  }
  if (sessionId) {
    formData.append("session_id", sessionId);
  }

  return requestJson("/api/upload", {
    method: "POST",
    body: formData,
  });
}

export async function askQuestion(sessionId, question) {
  return requestJson("/api/ask", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ session_id: sessionId, question }),
  });
}

export async function clearSession(sessionId) {
  if (!sessionId) return;
  await fetch(`/api/session/${encodeURIComponent(sessionId)}`, {
    method: "DELETE",
  });
}

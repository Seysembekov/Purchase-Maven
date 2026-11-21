let accessToken = null;
let selectedPurchaseId = null;

const byId = (id) => document.getElementById(id);
const resultBox = byId("result");

function showResult(status, payload) {
    const lines = [`HTTP ${status}`];
    if (payload && typeof payload === "object") {
        if (payload.code) lines.push(`code: ${payload.code}`);
        if (payload.message) lines.push(`message: ${payload.message}`);
        if (payload.correlationId) lines.push(`correlationId: ${payload.correlationId}`);
        if (payload.status) lines.push(`purchase status: ${payload.status}`);
        if (payload.id) lines.push(`purchase id: ${payload.id}`);
        if (payload.businessKey) lines.push(`business key: ${payload.businessKey}`);
        if (!payload.code && !payload.status) lines.push(JSON.stringify(payload, null, 2));
    } else if (payload) {
        lines.push(String(payload));
    }
    resultBox.textContent = lines.join("\n");
}

async function apiRequest(path, options = {}) {
    const headers = new Headers(options.headers || {});
    headers.set("X-Correlation-Id", crypto.randomUUID());
    if (options.body) headers.set("Content-Type", "application/json");
    if (accessToken) headers.set("Authorization", `Bearer ${accessToken}`);
    const response = await fetch(path, { ...options, headers });
    let payload = null;
    try { payload = await response.json(); } catch (_) { payload = { message: "Response body was empty or not JSON" }; }
    showResult(response.status, payload);
    return { response, payload };
}

async function refreshIdentity(expiresIn) {
    const { response, payload } = await apiRequest("/api/me");
    if (!response.ok) throw new Error("Unable to load authenticated identity");
    byId("identity-name").textContent = payload.username;
    byId("identity-roles").textContent = (payload.authorities || []).join(", ");
    byId("identity-expiry").textContent = `${Math.floor(expiresIn / 60)} minutes`;
    byId("login-panel").classList.add("hidden");
    byId("session-panel").classList.remove("hidden");
    byId("workflow-panel").classList.remove("hidden");
}

byId("login-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    accessToken = null;
    const username = byId("username").value;
    const password = byId("password").value;
    const { response, payload } = await apiRequest("/api/v1/auth/login", {
        method: "POST",
        body: JSON.stringify({ username, password })
    });
    if (!response.ok) return;
    accessToken = payload.accessToken;
    byId("password").value = "";
    try {
        await refreshIdentity(payload.expiresIn);
    } catch (_) {
        accessToken = null;
    }
});

byId("create-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const { response, payload } = await apiRequest("/api/v1/purchases", {
        method: "POST",
        body: JSON.stringify({
            businessKey: byId("business-key").value,
            title: byId("product-title").value
        })
    });
    if (response.ok) {
        selectedPurchaseId = payload.id;
        byId("purchase-id").textContent = selectedPurchaseId;
    }
});

byId("read-button").addEventListener("click", async () => {
    if (!selectedPurchaseId) {
        resultBox.textContent = "Select a purchase first by creating one.";
        return;
    }
    await apiRequest(`/api/v1/purchases/${selectedPurchaseId}`);
});

byId("submit-button").addEventListener("click", async () => {
    if (!selectedPurchaseId) {
        resultBox.textContent = "Create or select a purchase first.";
        return;
    }
    await apiRequest(`/api/v1/purchases/${selectedPurchaseId}/submit`, { method: "POST" });
});

byId("approve-button").addEventListener("click", async () => {
    if (!selectedPurchaseId) {
        resultBox.textContent = "Create or select a purchase first.";
        return;
    }
    const { response } = await apiRequest(`/api/v1/purchases/${selectedPurchaseId}/approve`, { method: "POST" });
    if (response.status === 403) {
        resultBox.textContent += "\nThe purchase row was not changed. Sign in as MANAGER to approve it.";
    }
});

byId("logout-button").addEventListener("click", () => {
    accessToken = null;
    byId("identity-name").textContent = "—";
    byId("identity-roles").textContent = "—";
    byId("session-panel").classList.add("hidden");
    byId("workflow-panel").classList.remove("hidden");
    byId("login-panel").classList.remove("hidden");
    resultBox.textContent = "Logged out. Use Read purchase to confirm that the next protected API call returns 401.";
});
